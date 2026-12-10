from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from lifeos_win.startup import render_entry,recover_boot,boot_signature,install,ENTRY_NAME
from lifeos_win.platform import atomic


class StartupTests(unittest.TestCase):
    def test_script_quotes_paths_and_is_current_user_run_only(self):
        text=render_entry(Path('C:/example path/python.exe'),Path('C:/example path/project'))
        self.assertIn('DisableDelayedExpansion',text)
        self.assertIn('-m lifeos_win run --execute',text)
        self.assertNotIn('runas',text)
        self.assertNotIn('taskkill',text)
        with self.assertRaises(ValueError):render_entry('C:/bad\npath/python.exe','C:/project')

    def test_reboot_preserves_pending_lease_without_restarting(self):
        original={'pending':True,'lock_until_estimated':1200,'lease_mono':999999,'wall':900,'mono':999900}
        recovered=recover_boot(original,'old','new',1000,10)
        self.assertEqual(210,recovered['lease_mono'])
        self.assertTrue(recovered['pending'])
        self.assertFalse(recovered['clock_hold'])
        self.assertEqual(999999,original['lease_mono'])

    def test_expired_lease_allows_cleanup_but_same_boot_clock_hold_remains(self):
        s={'pending':True,'lock_until_estimated':900,'clock_hold':True}
        self.assertEqual(10,recover_boot(s,'old','new',1000,10)['lease_mono'])
        self.assertTrue(recover_boot(s,'same','same',1000,10)['clock_hold'])
        self.assertEqual(s,recover_boot(s,None,None,1000,10))
        self.assertTrue(recover_boot(s,'old','new',-10000,10)['clock_hold'])

    def test_reads_only_boot_event_metadata(self):
        xml=b'<Events><Event xmlns="http://schemas.microsoft.com/win/2004/08/events/event"><System><EventRecordID>12</EventRecordID><TimeCreated SystemTime="demo"/></System></Event></Events>'
        with patch('lifeos_win.startup.subprocess.check_output',return_value=xml) as call:
            self.assertEqual('12:demo',boot_signature())
            args=call.call_args.args[0]
            self.assertIn('/c:1',args)
            self.assertIn('System',args)
            self.assertNotIn('Application',args)
            import subprocess
            self.assertEqual(subprocess.CREATE_NO_WINDOW,call.call_args.kwargs['creationflags'])

    def test_install_is_idempotent_and_preserves_existing_entry(self):
        with tempfile.TemporaryDirectory() as folder:
            base=Path(folder);home=base/'private';start=base/'startup'
            atomic(home/'config.json',{'execution_approved':True})
            with patch('lifeos_win.startup.startup_folder',return_value=start),patch('lifeos_win.startup.boot_signature',return_value='fake'):
                target=install(home,base)
                self.assertEqual(ENTRY_NAME,target.name)
                self.assertEqual(target,install(home,base))
                target.write_text('something else')
                with self.assertRaises(ValueError):install(home,base)
