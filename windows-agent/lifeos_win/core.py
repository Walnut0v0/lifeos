"""Pure protocol and bounded-command state machine; clocks and adapter are injected."""
import copy
import datetime as dt
import math
import re


def instant(text):
    if not isinstance(text, str):
        raise ValueError('TIMESTAMP')
    value = dt.datetime.fromisoformat(text.replace('Z', '+00:00'))
    if value.tzinfo is None:
        raise ValueError('OFFSET_REQUIRED')
    return value.timestamp()


def validate(plan):
    if type(plan.get('revision')) is not int or not 1 <= plan['revision'] <= 2**63-1:
        raise ValueError('REVISION')
    if type(plan.get('schema_version')) is not int or plan['schema_version'] != 1 or plan.get('state') != 'published':
        raise ValueError('SCHEMA')
    start, end = instant(plan['generated_at']), instant(plan['valid_until'])
    if start <= 0 or not 0 < end-start <= 8*86400 or plan['timezone'] not in ('Asia/Singapore', 'Asia/Manila', 'Asia/Shanghai'):
        raise ValueError('VALIDITY_OR_TIMEZONE')
    tasks = plan['tasks']
    if not isinstance(tasks, list) or len(tasks) > 512:
        raise ValueError('TASKS')
    previous, ids = -math.inf, set()
    for task in sorted(tasks, key=lambda t: instant(t['start_at'])):
        a, b = instant(task['start_at']), instant(task['end_at'])
        if not re.fullmatch(r'[A-Za-z0-9_.-]{1,80}', task['task_id']) or task['task_id'] in ids:
            raise ValueError('ID')
        if not isinstance(task.get('title', ''), str) or len(task.get('title', '')) > 120 or not isinstance(task['focus_mode'], str) or not 1 <= len(task['focus_mode']) <= 40:
            raise ValueError('TASK_FIELDS')
        if not 0 < b-a <= 86400 or a < previous or a < start-8*86400 or b > end:
            raise ValueError('INTERVAL')
        previous = b
        ids.add(task['task_id'])
    sleep = plan.get('sleep_supervision', {'version': 1})
    if not isinstance(sleep, dict) or type(sleep.get('version')) is not int or sleep['version'] != 1:
        raise ValueError('SLEEP_SCHEMA')
    for key in ('holidays', 'overnight_exemptions'):
        rows = sleep.get(key, [])
        if not isinstance(rows, list) or len(rows) > 64:
            raise ValueError('EXCEPTIONS')
        for row in rows:
            a, b = instant(row['start_at']), instant(row['end_at'])
            if not start-8*86400 <= a < b <= end:
                raise ValueError('EXCEPTION_INTERVAL')
    return plan


def accept(old, new):
    validate(new)
    if old and (new['revision'] < old['revision'] or (new['revision'] == old['revision'] and new != old)):
        raise ValueError('REVISION_CONFLICT')
    return copy.deepcopy(new)


def default_supervision(now, tasks):
    """Match the phone's local night and morning boundaries in the supported UTC+8 zones."""
    zone = dt.timezone(dt.timedelta(hours=8))
    today = dt.datetime.fromtimestamp(now, zone).date()
    def at(day, hour, minute=0):
        return dt.datetime.combine(day, dt.time(hour, minute), zone).timestamp()
    tomorrow = today + dt.timedelta(days=1)
    morning = at(today, 6)
    # Every night starts no later than midnight; Monday/Wednesday start before midnight.
    if now < morning:
        return {'desired': 'focus', 'end': morning, 'reason': 'SLEEP'}
    if today.weekday() in (0, 2) and now >= at(today, 23, 15):
        return {'desired': 'focus', 'end': at(tomorrow, 6), 'reason': 'SLEEP'}
    first = min((max(morning, instant(t['start_at'])) for t in tasks
                 if t['focus_mode'] in ('focus', 'free') and
                 instant(t['end_at']) > morning and instant(t['start_at']) < at(tomorrow, 0)),
                default=at(today, 12))
    if now < first:
        return {'desired': 'focus', 'end': first, 'reason': 'MORNING'}
    return {'desired': 'free', 'reason': 'GAP'}


def decision(plan, now, mapping, known_modes, *, sleep_supervision=False):
    if not plan:
        return default_supervision(now, ()) if sleep_supervision else {'desired': 'invalid', 'reason': 'NO_PLAN'}
    if now < instant(plan['generated_at'])-300:
        return {'desired': 'invalid', 'reason': 'EXPIRED_OR_CLOCK'}
    if now >= instant(plan['valid_until']):
        return default_supervision(now, ()) if sleep_supervision else {'desired': 'invalid', 'reason': 'EXPIRED_OR_CLOCK'}
    exceptions = plan.get('sleep_supervision', {})
    holidays = exceptions.get('holidays', [])
    if any(instant(x['start_at']) <= now < instant(x['end_at']) for x in holidays):
        return {'desired': 'free', 'reason': 'HOLIDAY'}
    for task in plan['tasks']:
        if instant(task['start_at']) <= now < instant(task['end_at']):
            mode = task['focus_mode']
            if mode == 'free':
                if not sleep_supervision:
                    return {'desired': 'free', 'reason': 'FREE'}
                # An explicit free task ends morning supervision, not the night's sleep rule.
                break
            if mode not in known_modes or mapping.get(mode) is not True:
                return {'desired': 'invalid', 'reason': 'UNMAPPED_OR_UNKNOWN_MODE'}
            end = min(instant(task['end_at']), instant(plan['valid_until']))
            end = min([end] + [instant(x['start_at']) for x in holidays if instant(x['start_at']) > now])
            return {'desired': 'focus', 'end': end, 'reason': 'TASK'}
    if sleep_supervision:
        overnight = exceptions.get('overnight_exemptions', [])
        if any(instant(x['start_at']) <= now < instant(x['end_at']) for x in overnight):
            return {'desired': 'free', 'reason': 'OVERNIGHT_EXEMPT'}
        fallback = default_supervision(now, plan['tasks'])
        if fallback['desired'] == 'focus':
            # Re-evaluate on explicit focus/unknown tasks, exceptions, and snapshot expiry.
            boundaries = [instant(plan['valid_until']), fallback['end']]
            boundaries.extend(instant(x['start_at']) for x in holidays + overnight + plan['tasks']
                              if instant(x['start_at']) > now)
            fallback['end'] = min(boundaries)
        elif any(t['focus_mode'] == 'free' and instant(t['start_at']) <= now < instant(t['end_at'])
                 for t in plan['tasks']):
            fallback['reason'] = 'FREE'
        return fallback
    return {'desired': 'free', 'reason': 'GAP'}


class Engine:
    """Persist the intent before native dispatch. Never treat exit code as verification."""
    def __init__(self, state, persist, adapter, mapping, known_modes, *, sleep_supervision=False):
        self.state, self.persist, self.adapter = state, persist, adapter
        self.mapping, self.known = mapping, known_modes
        self.sleep_supervision = sleep_supervision

    def tick(self, plan, now, mono, *, server_time=None):
        s = self.state
        s.setdefault('last_verified_at', None)
        d = decision(plan, now, self.mapping, self.known, sleep_supervision=self.sleep_supervision)
        s.update(desired=d['desired'], reason=d['reason'], revision=plan['revision'] if plan else 0,
                 supervision_reason=d['reason'])
        if 'wall' in s and (mono < s['mono'] or abs((now-s['wall'])-(mono-s['mono'])) > 5):
            if mono < s['mono']:
                # Unconfirmed reboot. Never carry an old uptime deadline into a new boot.
                if s.get('pending'):
                    s['lease_mono'] = mono + 1810
                s.pop('retry_after', None)
            s['clock_hold'] = True
            s['stable_since_mono'] = mono
        s.update(wall=now, mono=mono)
        if s.get('clock_hold'):
            # Older versions persisted a hold without a start time. Wait for a
            # stable interval and a NEW accepted Sheets response, even after restart.
            stable = mono - s.setdefault('stable_since_mono', mono) >= 10
            confirmed = server_time is not None and abs(now-server_time) <= 5
            if not (stable and confirmed and d['desired'] != 'invalid'):
                s.update(observed='degraded', reason='CLOCK_WAITING_FOR_SYNC')
                self.persist(s)
                return s
            s['clock_hold'] = False
            s.pop('stable_since_mono', None)
            if s.get('pending'):
                # A correction in either direction must never shorten an existing lease.
                s['lease_mono'] = max(s['lease_mono'], mono + max(0, s['lock_until_estimated']-now))
            s['clock_recovered_at'] = now
        if s.get('pending') and mono < s['lease_mono']:
            s['observed'] = 'degraded' if s.get('command_status') == 'outcome_unknown' else 'unknown'
            if d['desired'] != 'focus' or d.get('end', math.inf) < s['lock_until_estimated']:
                s['reason'] = 'CHANGE_RECEIVED_OLD_TIMER_REMAINS'
            self.persist(s)
            return s
        if mono < s.get('retry_after', 0):
            self.persist(s)
            return s
        # Always clear our previous group before starting the next bounded lease.
        if s.get('pending'):
            self._dispatch('stop', 0, now, mono)
            return s
        if d['desired'] == 'focus':
            # Reserve 10s for bounded native dispatch; never round up through a free boundary.
            minutes = min(30, int((d['end']-now-10)//60))
            if minutes >= 1:
                s.update(pending=True, lease_mono=mono+minutes*60+10,
                         lock_until_estimated=now+minutes*60+10)
                self._dispatch('start', minutes, now, mono)
            else:
                s.update(observed='unknown', reason='TAIL_GAP_UNDER_ONE_MINUTE')
                self.persist(s)
        else:
            s['observed'] = 'unknown'
            self.persist(s)
        return s

    def _dispatch(self, command, minutes, now, mono):
        s = self.state
        s.update(last_command=command, command_status='intent_saved', observed='unknown')
        s['events'] = (s.get('events', []) + [{'command': command, 'at': now, 'minutes': minutes}])[-128:]
        self.persist(s)  # If disk fails, no native command is issued.
        try:
            result = self.adapter(command, minutes)
        except Exception:
            result = False
        s['command_status'] = 'command_accepted' if result else 'outcome_unknown'
        if result:
            s['errors'] = 0
            if command == 'stop':
                s['pending'] = False
        else:
            s['errors'] = min(8, s.get('errors', 0)+1)
            s['retry_after'] = mono+min(300, 2**s['errors'])
            s['observed'] = 'degraded'
            # A start timeout may have applied. Do not retry/extend before its lease expires.
        self.persist(s)
