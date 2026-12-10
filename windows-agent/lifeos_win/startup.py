"""Current-user logon entry only; no service, elevated task or vendor settings."""
import os
from pathlib import Path
import sys
import subprocess
import xml.etree.ElementTree as ET
from .platform import atomic, read, no_console

ENTRY_NAME = 'LifeOS Windows Focus.cmd'


def startup_folder():
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER,
            r'Software\Microsoft\Windows\CurrentVersion\Explorer\User Shell Folders') as key:
            value, _ = winreg.QueryValueEx(key, 'Startup')
        return Path(os.path.expandvars(value))
    except OSError:
        return Path(os.environ['APPDATA'])/'Microsoft/Windows/Start Menu/Programs/Startup'


def render_entry(python, project):
    def quote(value):
        value = str(Path(value).resolve())
        if any(c in value for c in '\r\n"'):
            raise ValueError('UNSAFE_PATH')
        return '"'+value.replace('%', '%%')+'"'
    return ('@echo off\r\nrem LifeOS current-user logon entry\r\n'
            'setlocal DisableDelayedExpansion\r\ncd /d '+quote(project)+' || exit /b 1\r\n'+
            quote(python)+' -m lifeos_win run --execute\r\n')


def boot_signature():
    """Only one kernel boot event's record/time metadata; no application logs or content."""
    query="*[System[Provider[@Name='Microsoft-Windows-Kernel-General'] and (EventID=12)]]"
    try:
        raw = subprocess.check_output(['wevtutil.exe','qe','System','/q:'+query,'/rd:true','/c:1','/f:xml'],
                                      stderr=subprocess.DEVNULL, timeout=5, **no_console())
        if len(raw)>64000:
            return None
        root = ET.fromstring(raw)
        ns={'e':'http://schemas.microsoft.com/win/2004/08/events/event'}
        system=root.find('.//e:System',ns)
        if system is None:
            return None
        record=system.find('e:EventRecordID',ns)
        created=system.find('e:TimeCreated',ns)
        if record is None or created is None:
            return None
        return record.text+':'+created.attrib['SystemTime']
    except (OSError, subprocess.SubprocessError, ET.ParseError, KeyError, TypeError):
        return None


def recover_boot(state, previous, current, now, mono):
    result=dict(state)
    if previous is None or current is None or previous==current:
        return result
    result.update(wall=now,mono=mono,clock_hold=False)
    result.pop('retry_after',None)
    if result.get('pending'):
        until=result.get('lock_until_estimated')
        if not isinstance(until,(int,float)) or not -1e12 < until-now <= 1810:
            result['clock_hold']=True
        else:
            # Keep an existing native lease; never reissue start on reboot.
            result['lease_mono']=mono+max(0,until-now)
    return result


def install(home, project, python=sys.executable):
    home, project=Path(home),Path(project).resolve()
    cfg=read(home/'config.json',{})
    if cfg.get('execution_approved') is not True:
        raise ValueError('EXECUTION_NOT_APPROVED')
    target=startup_folder()/ENTRY_NAME
    text=render_entry(python,project)
    target.parent.mkdir(parents=True,exist_ok=True)
    if target.exists() and target.read_text(encoding='utf8').replace('\r\n','\n') != text.replace('\r\n','\n'):
        raise ValueError('EXISTING_ENTRY_NOT_OVERWRITTEN')
    if not target.exists():
        with target.open('x',encoding='utf8',newline='') as stream:
            stream.write(text)
    baseline=home/'boot.json'
    if not baseline.exists():
        signature=boot_signature()
        if signature is not None:
            atomic(baseline,{'signature':signature})
    return target


if __name__ == '__main__':
    import argparse
    import json
    parser=argparse.ArgumentParser(description='LifeOS current-user login startup entry')
    parser.add_argument('action',choices=['install','status','remove'])
    args=parser.parse_args()
    project=Path(__file__).resolve().parents[1]
    home=Path(os.environ['LOCALAPPDATA'])/'LifeOSWindows'
    target=startup_folder()/ENTRY_NAME
    from .task_startup import install as install_task,query as query_task,remove as remove_task
    if args.action=='install':
        install_task(project)
    elif args.action=='remove' and target.exists():
        expected=render_entry(sys.executable,project).replace('\r\n','\n')
        if target.read_text(encoding='utf8').replace('\r\n','\n')!=expected:
            raise ValueError('DIFFERENT_ENTRY_NOT_REMOVED')
        target.unlink()
    if args.action=='remove':remove_task(project)
    print(json.dumps({'legacy_startup_entry_exists':target.is_file(),'scheduled_task_registered':query_task() is not None,'current_user_only':True}))
