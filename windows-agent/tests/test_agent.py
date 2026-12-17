import copy
import datetime as dt
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from lifeos_win.core import validate, accept, decision, Engine
from lifeos_win.platform import atomic, read, ColdTurkeyAdapter, SingleInstance
from lifeos_win.google import protect, SheetsSource, parse_values, OAuth, SCOPE, configure_proxy

NOW = 1800000000

def stamp(value):
    return dt.datetime.fromtimestamp(value, dt.timezone.utc).isoformat()

def fixture(duration=3600, mode='focus'):
    return dict(schema_version=1, revision=1, state='published', generated_at=stamp(NOW-60),
                valid_until=stamp(NOW+86400), timezone='Asia/Singapore', tasks=[dict(
                    task_id='demo', title='模拟任务', start_at=stamp(NOW), end_at=stamp(NOW+duration), focus_mode=mode)])


class ProtocolTests(unittest.TestCase):
    def test_start_end_expiry_boundaries(self):
        p=fixture()
        self.assertEqual('free',decision(p,NOW-1,{'focus':True},{'focus'})['desired'])
        self.assertEqual('focus',decision(p,NOW,{'focus':True},{'focus'})['desired'])
        self.assertEqual('free',decision(p,NOW+3600,{'focus':True},{'focus'})['desired'])
        self.assertEqual('invalid',decision(p,NOW+86400,{'focus':True},{'focus'})['desired'])

    def test_unknown_unmapped_free_and_no_snapshot(self):
        for p, expected in [(None,'invalid'),(fixture(mode='free'),'free'),(fixture(mode='unknown'),'invalid'),(fixture(),'invalid')]:
            self.assertEqual(expected,decision(p,NOW,{}, {'focus','free'})['desired'])

    def test_accept_rejects_old_conflicting_revision(self):
        p=fixture();self.assertEqual(p,accept(p,p))
        q=copy.deepcopy(p);q['tasks']=[]
        with self.assertRaises(ValueError):accept(p,q)
        q['revision']=2;self.assertEqual(q,accept(p,q))
        with self.assertRaises(ValueError):accept(q,p)

    def test_overlap_boolean_revision_and_overlong_task_rejected(self):
        for change in ('overlap','boolean','long','unknown_sleep'):
            p=fixture()
            if change=='overlap':p['tasks'].append(dict(p['tasks'][0],task_id='other'))
            if change=='boolean':p['revision']=True
            if change=='long':p['tasks'][0]['end_at']=stamp(NOW+86401);p['valid_until']=stamp(NOW+90000)
            if change=='unknown_sleep':p['sleep_supervision']={'version':2}
            with self.assertRaises(ValueError):validate(p)

    def test_holiday_cuts_lease_and_overnight_does_not_cancel_tasks(self):
        p=fixture();p['sleep_supervision']={'version':1,'holidays':[{'start_at':stamp(NOW+120),'end_at':stamp(NOW+600)}]}
        self.assertEqual(NOW+120,decision(p,NOW,{'focus':True},{'focus'})['end'])
        self.assertEqual('free',decision(p,NOW+120,{'focus':True},{'focus'})['desired'])
        p['sleep_supervision']={'version':1,'overnight_exemptions':[{'start_at':stamp(NOW),'end_at':stamp(NOW+600)}]}
        self.assertEqual('focus',decision(p,NOW,{'focus':True},{'focus'})['desired'])

    def test_midnight_uses_absolute_offsets(self):
        p=fixture();p['tasks'][0].update(start_at='2026-12-07T23:59:00+08:00',end_at='2026-12-08T00:02:00+08:00')
        from lifeos_win.core import instant
        p.update(generated_at='2026-12-07T12:00:00+08:00',valid_until='2026-12-08T12:00:00+08:00')
        validate(p)
        self.assertEqual('focus',decision(p,instant('2026-12-08T00:00:00+08:00'),{'focus':True},{'focus'})['desired'])


class SchedulerTests(unittest.TestCase):
    def setUp(self):
        self.calls=[];self.saved=[];self.s={}
        self.engine=Engine(self.s,lambda s:self.saved.append(copy.deepcopy(s)),self.native,{'focus':True},{'focus','free'})
    def native(self,command,minutes):
        self.assertEqual('intent_saved',self.saved[-1]['command_status'])
        self.calls.append((command,minutes));return True
    def test_floor_cap_no_duplicate_and_segment_renewal(self):
        p=fixture(duration=7200)
        self.engine.tick(p,NOW,100)
        self.assertEqual([('start',30)],self.calls)
        for t in range(1,1800):self.engine.tick(p,NOW+t,100+t)
        self.assertEqual(1,len(self.calls))
        self.engine.tick(p,NOW+1810,1910)
        self.assertEqual(('stop',0),self.calls[-1])
        self.engine.tick(p,NOW+1811,1911)
        self.assertEqual(('start',30),self.calls[-1])

    def test_tail_gap_no_rounding_up(self):
        self.engine.tick(fixture(69),NOW,10)
        self.assertEqual([],self.calls)
        self.assertEqual('TAIL_GAP_UNDER_ONE_MINUTE',self.s['reason'])
        self.engine.tick(fixture(70),NOW,10)
        self.assertEqual([('start',1)],self.calls)

    def test_cancel_received_waits_old_timer_without_extension(self):
        p=fixture(190);self.engine.tick(p,NOW,10)
        p['revision']=2;p['tasks']=[]
        self.engine.tick(p,NOW+20,30)
        self.assertEqual('free',self.s['desired'])
        self.assertEqual('CHANGE_RECEIVED_OLD_TIMER_REMAINS',self.s['reason'])
        self.assertEqual(1,len(self.calls))
        self.engine.tick(p,NOW+190,200)
        self.assertEqual(('stop',0),self.calls[-1])

    def test_clock_change_stops_new_commands(self):
        self.engine.tick(fixture(),NOW,10)
        self.engine.tick(fixture(),NOW+2000,11)
        self.assertTrue(self.s['clock_hold']);self.assertEqual(1,len(self.calls))

    def test_backward_correction_waits_for_both_deadlines_and_one_cleanup(self):
        p=fixture(7200)
        self.engine.tick(p,NOW,100)
        self.engine.tick(p,NOW+8,120,server_time=NOW+8)
        self.assertTrue(self.s['clock_hold'])
        self.engine.tick(p,NOW+38,150,server_time=NOW+37)
        self.assertFalse(self.s['clock_hold'])
        self.engine.tick(p,NOW+1798,1910)
        self.assertEqual([('start',30)],self.calls)
        self.engine.tick(p,NOW+1810,1922)
        self.engine.tick(p,NOW+1811,1923)
        self.assertEqual([('start',30),('stop',0),('start',30)],self.calls)

    def test_forward_jump_never_cuts_monotonic_deadline_or_replays_finished_task(self):
        p=fixture()
        self.engine.tick(p,NOW,100)
        self.engine.tick(p,NOW+4000,101)
        self.engine.tick(p,NOW+4030,131,server_time=NOW+4030)
        self.assertEqual('free',self.s['desired'])
        self.assertEqual([('start',30)],self.calls)
        self.engine.tick(p,NOW+5809,1910)
        self.assertEqual([('start',30),('stop',0)],self.calls)

    def test_legacy_hold_needs_new_confirmed_time_and_valid_schedule(self):
        self.s.update(clock_hold=True,pending=True,lease_mono=80,lock_until_estimated=NOW-20)
        for t,server,plan in [(0,NOW,fixture()),(8,NOW+8,fixture()),(11,None,fixture()),
                              (20,NOW+14,fixture()),(30,NOW+30,None),(40,None,fixture())]:
            self.engine.tick(plan,NOW+t,100+t,server_time=server)
            self.assertTrue(self.s['clock_hold'])
            self.assertEqual([],self.calls)
        self.engine.tick(fixture(240),NOW+50,150,server_time=NOW+50)
        self.engine.tick(fixture(240),NOW+51,151)
        self.assertEqual([('stop',0),('start',2)],self.calls)

    def test_second_adjustment_resets_stability_check(self):
        self.s.update(clock_hold=True)
        self.engine.tick(fixture(),NOW,10)
        self.engine.tick(fixture(),NOW+30,30,server_time=NOW+30)
        self.assertTrue(self.s['clock_hold'])
        self.assertEqual([],self.calls)

    def test_unconfirmed_uptime_reset_bounds_old_lease(self):
        self.s.update(wall=NOW-1,mono=99999,pending=True,lease_mono=100000,lock_until_estimated=NOW+10)
        self.engine.tick(fixture(),NOW,5)
        self.engine.tick(fixture(),NOW+30,35,server_time=NOW+30)
        self.assertEqual(1815,self.s['lease_mono'])
        self.assertEqual([],self.calls)

    def test_restart_reuses_pending_intent_and_does_not_replay(self):
        p=fixture();self.engine.tick(p,NOW,10)
        restarted=Engine(copy.deepcopy(self.s),lambda _:None,self.native,{'focus':True},{'focus'})
        restarted.tick(p,NOW+10,20);self.assertEqual(1,len(self.calls))
        self.engine.tick(p,NOW+4000,4010)
        self.assertEqual(('stop',0),self.calls[-1])
        self.engine.tick(p,NOW+4001,4011);self.assertEqual(2,len(self.calls))

    def test_native_failure_does_not_retry_uncertain_start(self):
        self.engine.adapter=lambda *_:False
        self.engine.tick(fixture(),NOW,10)
        self.assertEqual('outcome_unknown',self.s['command_status'])
        self.engine.adapter=self.native
        self.engine.tick(fixture(),NOW+60,70);self.assertEqual([],self.calls)

    def test_disk_failure_prevents_native_dispatch(self):
        self.engine.persist=lambda _:(_ for _ in ()).throw(OSError())
        with self.assertRaises(OSError):self.engine.tick(fixture(),NOW,10)
        self.assertEqual([],self.calls)

    def test_expired_cache_and_sleep_past_free_boundary(self):
        p=fixture(70);self.engine.tick(p,NOW,100)
        self.engine.tick(p,NOW+1000,1100)
        self.assertEqual([('start',1),('stop',0)],self.calls)
        self.engine.tick(p,NOW+90000,90100);self.assertEqual(2,len(self.calls))

    def test_never_claims_verified_from_cli_success(self):
        self.engine.tick(fixture(),NOW,10)
        self.assertEqual('unknown',self.s['observed'])


class WindowsAndSourceTests(unittest.TestCase):
    def test_missing_or_expired_refresh_grant_is_actionable(self):
        import io
        from urllib.error import HTTPError
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)
            atomic(path/'client.json', {'installed': {'client_id': 'test', 'client_secret': 'test'}})
            auth = OAuth(path/'client.json', path/'token.json')
            from lifeos_win.google import AuthorizationRequired
            with self.assertRaises(AuthorizationRequired):
                auth.access_token()
            auth.save({'refresh_token': 'fake'})
            for status, body, expected in [
                (400, b'{"error":"invalid_grant"}', AuthorizationRequired),
                (400, b'invalid error body', HTTPError),
                (503, b'{"error":"invalid_grant"}', HTTPError),
            ]:
                with patch('lifeos_win.google.request', side_effect=HTTPError(
                        'https://oauth2.googleapis.com/token', status, '', {}, io.BytesIO(body))):
                    with self.assertRaises(expected):
                        auth.access_token()

    def test_https_response_date_is_optional_and_never_reused(self):
        from lifeos_win.google import trusted_date
        from email.utils import formatdate
        self.assertEqual(NOW,trusted_date(formatdate(NOW,usegmt=True)))
        for invalid in (None,'','invalid','12 Jan 2027 08:00:00'):
            self.assertIsNone(trusted_date(invalid))
        class Auth:
            def access_token(self):return 'fake'
        source=SheetsSource('EXAMPLE_PRIVATE_TEST_ID',Auth())
        with patch('lifeos_win.google.build_opener') as opener:
            res=opener.return_value.open.return_value.__enter__.return_value
            res.read.return_value=json.dumps({'valueRanges':[{'values':[[json.dumps(fixture())]]},
                {'values':[[json.dumps({'schema_version':1,'modes':[]})]]}]}).encode()
            res.headers={'Date':formatdate(NOW,usegmt=True)}
            source.fetch()
            self.assertEqual(NOW,source.server_time)
            res.headers={}
            source.fetch()
            self.assertIsNone(source.server_time)
    def test_explicit_execution_acceptance_does_not_claim_full_verification(self):
        from lifeos_win.__main__ import execution_enabled
        cfg={'execution_approved':True,'short_test_passed':False,'short_test_accepted':True}
        self.assertTrue(execution_enabled(cfg,True))
        self.assertFalse(cfg['short_test_passed'])
        self.assertFalse(execution_enabled(cfg,False))
        self.assertFalse(execution_enabled(dict(cfg,execution_approved=False),True))
        self.assertFalse(execution_enabled(dict(cfg,short_test_accepted=False),True))
    def tearDown(self):
        configure_proxy(None)

    def test_explicit_local_proxy_retains_https_and_rejects_remote_or_credential_urls(self):
        import lifeos_win.google as google
        configure_proxy('http://127.0.0.1:7890')
        with patch('lifeos_win.google.build_opener') as opener:
            opener.return_value.open.return_value.__enter__.return_value.read.return_value=b'{}'
            self.assertEqual({},google.request('https://sheets.googleapis.com/v4/example',token='fake-token'))
            req=opener.return_value.open.call_args.args[0]
            self.assertEqual('127.0.0.1:7890',req.host)
            self.assertEqual('https',req.type)
            self.assertEqual('sheets.googleapis.com',req.get_header('Host'))
            self.assertEqual('sheets.googleapis.com',req._tunnel_host)
        for value in ('http://example.com:80','http://user:secret@127.0.0.1:7890','http://127.0.0.1:7890/path'):
            with self.assertRaises(ValueError):configure_proxy(value)

    def test_desktop_pkce_loopback_and_encrypted_refresh_without_google_network(self):
        import threading
        from urllib.parse import urlparse, parse_qs, urlencode
        from urllib.request import urlopen
        with tempfile.TemporaryDirectory() as folder:
            path=Path(folder)
            atomic(path/'client.json',{'installed':{'client_id':'fake-client','client_secret':'fake-secret'}})
            auth=OAuth(path/'client.json',path/'token.json')
            callback=[]
            def browser(url):
                query=parse_qs(urlparse(url).query)
                self.assertEqual(['S256'],query['code_challenge_method'])
                self.assertEqual([SCOPE],query['scope'])
                def respond():
                    target=query['redirect_uri'][0]+'?'+urlencode({'state':query['state'][0],'code':'fake-code'})
                    with urlopen(target,timeout=5) as r:callback.append(r.status)
                threading.Thread(target=respond,daemon=True).start()
                return True
            def exchange(url,data=None,token=None):
                self.assertEqual('https://oauth2.googleapis.com/token',url)
                if data['grant_type']=='authorization_code':
                    self.assertGreater(len(data['code_verifier']),42)
                    return {'refresh_token':'fake-refresh','scope':SCOPE}
                return {'access_token':'fake-access','scope':SCOPE}
            with patch('lifeos_win.google.webbrowser.open',browser),patch('lifeos_win.google.request',exchange):
                auth.login();self.assertEqual('fake-access',auth.access_token())
            self.assertNotIn('fake-refresh',(path/'token.json').read_text())
            self.assertEqual([200],callback)

    def test_atomic_cache_roundtrip(self):
        with tempfile.TemporaryDirectory() as folder:
            p=Path(folder)/'cache.json';atomic(p,fixture());self.assertEqual(fixture(),read(p))

    def test_dpapi_roundtrip(self):
        self.assertEqual(b'fake-test-credential',protect(protect(b'fake-test-credential'),True))

    def test_single_instance_enforced(self):
        import uuid
        name='Local\\LifeOSAgentTest-'+uuid.uuid4().hex
        with SingleInstance(name):
            with self.assertRaises(RuntimeError):
                with SingleInstance(name):pass

    def test_adapter_uses_only_own_group_and_does_not_kill_timeout(self):
        with tempfile.NamedTemporaryFile() as f:
            adapter=ColdTurkeyAdapter(f.name)
            import subprocess
            with patch('lifeos_win.platform.ui_running',return_value=False), patch('lifeos_win.platform.subprocess.Popen') as p:
                p.return_value.wait.side_effect=subprocess.TimeoutExpired('fake',10)
                self.assertFalse(adapter('start',1))
                self.assertEqual(['-start','LifeOS','-lock','1'],p.call_args.args[0][1:])
                self.assertEqual(subprocess.CREATE_NO_WINDOW,p.call_args.kwargs['creationflags'])
                p.return_value.kill.assert_not_called()
                with self.assertRaises(ValueError):adapter('toggle',0)

    def test_gui_or_tray_running_prevents_cli_dispatch(self):
        with tempfile.NamedTemporaryFile() as f:
            adapter=ColdTurkeyAdapter(f.name)
            with patch('lifeos_win.platform.ui_running',return_value=True), patch('lifeos_win.platform.subprocess.Popen') as p:
                self.assertFalse(adapter('start',1));p.assert_not_called()

    def test_readonly_source_is_two_fixed_ranges_and_no_android_data(self):
        class Auth:
            def access_token(self):return 'fake-token'
        calls=[]
        payload={'valueRanges':[{'values':[[json.dumps(fixture())]]},{'values':[[json.dumps({'schema_version':1,'modes':[{'mode_id':'focus'}]})]]}]}
        def transport(url,**kwargs):calls.append((url,kwargs));return payload
        source=SheetsSource('EXAMPLE_PRIVATE_TEST_ID',Auth(),transport)
        plan,modes=source.fetch()
        self.assertEqual(fixture(),plan);self.assertIn('focus',modes)
        self.assertIn('values:batchGet',calls[0][0]);self.assertNotIn('Sync+State',calls[0][0])
        self.assertEqual({'token':'fake-token'},calls[0][1])
        with self.assertRaises(ValueError):SheetsSource('../escape',Auth())


if __name__=='__main__':unittest.main()
