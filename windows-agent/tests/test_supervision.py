import datetime as dt
import unittest

from lifeos_win.core import Engine, decision, instant, validate


def time_at(day, hour):
    return instant(f'2026-12-{day:02d}T{hour}:00+08:00')


def task(name, day, start, end, mode):
    return dict(task_id=name, title='', start_at=f'2026-12-{day:02d}T{start}:00+08:00',
                end_at=f'2026-12-{day:02d}T{end}:00+08:00', focus_mode=mode)


def plan(*tasks, exceptions=None):
    return validate(dict(schema_version=1, revision=1, state='published',
                         generated_at='2026-12-13T00:00:00+08:00',
                         valid_until='2026-12-20T00:00:00+08:00',
                         timezone='Asia/Manila', tasks=list(tasks),
                         sleep_supervision=exceptions or {'version': 1}))


def decide(snapshot, at):
    return decision(snapshot, at, {'focus': True}, {'focus', 'free'}, sleep_supervision=True)


class SupervisionTests(unittest.TestCase):
    def test_night_starts_at_the_correct_evening_and_ends_at_six(self):
        for day in (14, 16):
            self.assertEqual('free', decide(plan(), time_at(day, '23:14'))['desired'])
            self.assertEqual('SLEEP', decide(plan(), time_at(day, '23:15'))['reason'])
        for day in (13, 15, 17, 18, 19):
            self.assertEqual('free', decide(plan(), time_at(day, '23:59'))['desired'])
        self.assertEqual(time_at(15, '06:00'), decide(plan(), time_at(15, '02:00'))['end'])
        self.assertEqual('MORNING', decide(plan(), time_at(15, '06:00'))['reason'])

    def test_free_is_a_morning_schedule_and_later_gaps_stay_free(self):
        p = plan(task('free', 14, '07:00', '08:00', 'free'), task('focus', 14, '09:00', '10:00', 'focus'))
        self.assertEqual(time_at(14, '07:00'), decide(p, time_at(14, '06:30'))['end'])
        self.assertEqual('free', decide(p, time_at(14, '07:00'))['desired'])
        self.assertEqual('free', decide(p, time_at(14, '08:00'))['desired'])
        self.assertEqual('TASK', decide(p, time_at(14, '09:00'))['reason'])

    def test_cross_six_free_does_not_waive_the_night(self):
        p = plan(task('free', 15, '05:30', '06:30', 'free'))
        self.assertEqual('SLEEP', decide(p, time_at(15, '05:59'))['reason'])
        self.assertEqual('free', decide(p, time_at(15, '06:00'))['desired'])
        self.assertEqual('free', decide(p, time_at(15, '06:45'))['desired'])

    def test_no_plan_and_expired_cache_use_only_default_windows(self):
        p = plan(task('old', 14, '08:00', '09:00', 'focus'))
        p['valid_until'] = '2026-12-15T00:00:00+08:00'
        for candidate in (None, p):
            result = decide(candidate, time_at(15, '11:00'))
            self.assertEqual(time_at(15, '12:00'), result['end'])
            self.assertEqual('free', decide(candidate, time_at(15, '12:00'))['desired'])
            self.assertEqual('SLEEP', decide(candidate, time_at(15, '00:00'))['reason'])
        self.assertEqual('invalid', decision(p, time_at(15, '11:00'), {'focus':True}, {'focus'})['desired'])

    def test_afternoon_first_task_and_plan_expiry_boundaries(self):
        p = plan(task('first', 14, '15:00', '16:00', 'free'))
        self.assertEqual(time_at(14, '15:00'), decide(p, time_at(14, '12:01'))['end'])
        p['valid_until'] = '2026-12-14T23:30:00+08:00'
        self.assertEqual(time_at(14, '23:30'), decide(p, time_at(14, '23:15'))['end'])

    def test_valid_holiday_and_overnight_cut_pending_decisions(self):
        span = dict(start_at='2026-12-14T23:30:00+08:00', end_at='2026-12-15T01:30:00+08:00')
        p = plan(task('focus', 15, '00:30', '01:00', 'focus'),
                 exceptions={'version':1, 'overnight_exemptions':[span]})
        self.assertEqual(time_at(14, '23:30'), decide(p, time_at(14, '23:15'))['end'])
        self.assertEqual('OVERNIGHT_EXEMPT', decide(p, time_at(15, '00:15'))['reason'])
        self.assertEqual('TASK', decide(p, time_at(15, '00:30'))['reason'])
        p['sleep_supervision']['holidays'] = [span]
        self.assertEqual('HOLIDAY', decide(p, time_at(15, '00:30'))['reason'])

    def test_unknown_task_keeps_protection_against_unmapped_commands(self):
        p = plan(task('unknown', 15, '04:00', '05:00', 'unknown'))
        self.assertEqual(time_at(15, '04:00'), decide(p, time_at(15, '03:00'))['end'])
        self.assertEqual('invalid', decide(p, time_at(15, '04:00'))['desired'])
        self.assertEqual('SLEEP', decide(p, time_at(15, '05:00'))['reason'])

    def test_native_lease_is_bounded_and_never_renews_after_morning_end(self):
        now = time_at(15, '11:51')
        calls = []
        s = {}
        engine = Engine(s, lambda _: None, lambda cmd, minutes: not calls.append((cmd, minutes)),
                        {'focus':True}, {'focus'}, sleep_supervision=True)
        engine.tick(None, now, 100)
        self.assertEqual([('start', 8)], calls)
        engine.tick(None, now+490, 590)
        self.assertEqual(('stop',0), calls[-1])
        engine.tick(None, time_at(15, '12:00'), 640)
        self.assertEqual(2, len(calls))
        self.assertEqual('free', s['desired'])


if __name__ == '__main__':
    unittest.main()
