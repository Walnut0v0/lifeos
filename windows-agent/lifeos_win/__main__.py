import argparse
import json
import os
from pathlib import Path
import time
import sys
from .core import accept, validate, decision, Engine, instant
from .platform import atomic, read, doctor, ColdTurkeyAdapter, SingleInstance
from .google import AuthorizationRequired, OAuth, SheetsSource, configure_proxy
from .startup import boot_signature, recover_boot


def execution_enabled(cfg, requested):
    # User acceptance after a real short test is separate from full matrix verification.
    return (requested and cfg.get('execution_approved') is True and
            (cfg.get('short_test_passed') is True or cfg.get('short_test_accepted') is True))


def main():
    parser = argparse.ArgumentParser(description='LifeOS Windows：默认只诊断/模拟，不自动启用锁定。')
    parser.add_argument('action', choices=['doctor', 'dry-run', 'login', 'sync', 'run'])
    parser.add_argument('--home', type=Path, default=Path(os.environ.get('LOCALAPPDATA', '.'))/'LifeOSWindows')
    parser.add_argument('--plan', type=Path)
    parser.add_argument('--execute', action='store_true')
    parser.add_argument('--url', action='store_true', help='仅 login：打印链接，手动选择浏览器')
    parser.add_argument('--at', help='仅dry-run：带时区的模拟时刻，不改变系统时钟')
    args = parser.parse_args()
    home = args.home
    cfg = read(home/'config.json', {})
    supervise_sleep = cfg.get('sleep_supervision_enabled') is True
    configure_proxy(cfg.get('proxy_url'))
    exe = cfg.get('exe', r'C:\Program Files\Cold Turkey\Cold Turkey Blocker.exe')
    if args.action == 'doctor':
        print(json.dumps(doctor(exe), ensure_ascii=False))
        return
    if args.action == 'dry-run':
        plan = validate(read(args.plan or home/'cache.json')['plan'] if not args.plan else read(args.plan))
        print(json.dumps(dict(decision(plan, instant(args.at) if args.at else time.time(), cfg.get('mapping', {}), {'focus', 'free'} | set(cfg.get('known_modes', [])), sleep_supervision=supervise_sleep),
                              revision=plan['revision'], max_lock_minutes=30, observed='unknown'), ensure_ascii=False))
        return
    if args.action == 'login':
        print('授权可读取账号有权访问的所有Sheets；代码只读取指定表的Schedule/Focus Modes A2。不是文件级权限。')
        if input('已审阅并同意此只读范围？输入 READONLY：') != 'READONLY':
            return
        show = (lambda url: print(url, flush=True)) if args.url else None
        OAuth(home/'desktop-client.json', home/'oauth.dpapi.json').login(open_url=show)
        print('已保存到当前Windows用户DPAPI。')
        return
    if args.action == 'run' and not execution_enabled(cfg, args.execute):
        print('正式执行仍关闭：先完成短测、计划预览及用户审核。')
        return
    source = SheetsSource(cfg['spreadsheet_id'], OAuth(home/'desktop-client.json', home/'oauth.dpapi.json'))
    with SingleInstance():
        cached = read(home/'cache.json', {})
        plan = cached.get('plan')
        if plan:
            validate(plan)
        known = set(cached.get('known_modes', [])) | {'focus', 'free'}
        if args.action == 'sync':
            new, modes = source.fetch()
            plan = accept(plan, new)
            atomic(home/'cache.json', {'plan': plan, 'known_modes': sorted(modes)})
            print(json.dumps({'revision': plan['revision'], 'tasks': len(plan['tasks']), 'writes_to_google': False}))
            return
        if not execution_enabled(cfg, args.execute):
            raise ValueError('执行未启用：先完成短测与预览，明确审核私有配置。')
        if not cfg.get('mapping') or any(type(v) is not bool for v in cfg['mapping'].values()) or cfg['mapping'].get('free'):
            raise ValueError('MAPPING_REQUIRES_REVIEW')
        native = ColdTurkeyAdapter(exe)
        state = read(home/'state.json', {})
        signature=boot_signature()
        previous=read(home/'boot.json',{}).get('signature')
        state=recover_boot(state,previous,signature,time.time(),time.monotonic())
        if signature is not None:
            atomic(home/'state.json',state)
            atomic(home/'boot.json',{'signature':signature})
        engine = Engine(state, lambda s: atomic(home/'state.json', s), native, cfg['mapping'], known,
                        sleep_supervision=supervise_sleep)
        poll, failures, displayed = 0, 0, None
        last_credential_stamp = None
        try:
            while True:
                mono = time.monotonic()
                try:
                    credential_stamp = source.oauth.path.stat().st_mtime_ns
                except OSError:
                    credential_stamp = None
                if credential_stamp != last_credential_stamp:
                    # A new consent must take effect even during a sync backoff.
                    last_credential_stamp = credential_stamp
                    source.oauth.cached_access = None
                    poll, failures = 0, 0
                server_time = None
                if mono >= poll:
                    try:
                        new, modes = source.fetch()
                        accepted = accept(plan, new)
                        atomic(home/'cache.json', {'plan': accepted, 'known_modes': sorted(modes)})
                        plan = accepted
                        engine.known = modes
                        failures = 0
                        state['sync_status'] = 'ok'
                        # Only this tick's validated, accepted, durably cached response.
                        server_time = source.server_time
                    except AuthorizationRequired:
                        failures = min(failures+1, 8)
                        state['sync_status'] = 'authorization_required'
                    except Exception:
                        failures = min(failures+1, 8)
                        state['sync_status'] = 'sync_unavailable'
                    poll = time.monotonic()+min(900, 30*2**failures)
                # Recompute AFTER network waits. Never dispatch with stale pre-request time.
                engine.tick(plan, time.time(), time.monotonic(), server_time=server_time)
                view = {key: state.get(key) for key in ('desired', 'observed', 'reason', 'command_status', 'sync_status', 'lock_until_estimated')}
                if view != displayed:
                    print(json.dumps(view, ensure_ascii=False), flush=True)
                    displayed = view
                time.sleep(1)
        except KeyboardInterrupt:
            print('代理已停止，不再续锁；原生timer可能仍有效，不能承诺即时解除。')


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    try:
        main()
    except Exception:
        # No server response, URL, token, title or configuration in console errors.
        print('操作未完成；请核对私有配置、授权、缓存或是否已有代理运行。未自动启用新的执行许可。')
        raise SystemExit(1)
