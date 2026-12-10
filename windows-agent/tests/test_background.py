import sys
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
import tempfile
import subprocess
from unittest.mock import patch
from lifeos_win.background import run
from lifeos_win.task_startup import render_task,NS
from lifeos_win.platform import no_console, ui_running


class BackgroundTests(unittest.TestCase):
    def test_actual_console_child_has_no_console_window(self):
        with tempfile.TemporaryDirectory() as folder:
            script=Path(folder)/'probe.py';result=Path(folder)/'result.json'
            script.write_text('import ctypes,json,sys\nfrom pathlib import Path\nPath(sys.argv[1]).write_text(json.dumps({"has_console":bool(ctypes.windll.kernel32.GetConsoleWindow())}))\n')
            p=subprocess.run([sys.executable,str(script),str(result)],capture_output=True,timeout=10,**no_console())
            self.assertEqual(0,p.returncode)
            import json
            self.assertFalse(json.loads(result.read_text())['has_console'])

    def test_process_check_disables_child_console(self):
        with patch('lifeos_win.platform.subprocess.run') as call:
            call.return_value.returncode=0;call.return_value.stdout=b''
            self.assertFalse(ui_running())
            self.assertEqual(subprocess.CREATE_NO_WINDOW,call.call_args.kwargs['creationflags'])
    def test_console_is_not_required_and_restored(self):
        events=[];previous=sys.stdout
        def agent():print('status');self.assertEqual('run',sys.argv[1])
        self.assertEqual(0,run(agent,events.append,['demo','run','--execute']))
        self.assertIs(previous,sys.stdout)
        self.assertEqual(['STARTING','STOPPED'],[x['phase'] for x in events])

    def test_fault_diagnostic_excludes_exception_content(self):
        events=[]
        def agent():raise ValueError('private response body must not be recorded')
        self.assertEqual(1,run(agent,events.append,['demo']))
        self.assertEqual('FAULT',events[-1]['phase'])
        self.assertNotIn('private response',str(events))

    def test_duplicate_is_not_an_execution_fault(self):
        events=[]
        def agent():raise RuntimeError('ALREADY_RUNNING')
        self.assertEqual(0,run(agent,events.append,['demo']))
        self.assertEqual('DUPLICATE_EXIT',events[-1]['phase'])

    def test_task_is_current_user_visible_without_elevation_or_repetition(self):
        root=ET.fromstring(render_task('S-1-5-21-123',r'C:\Python\pythonw.exe',r'C:\LifeOS'))
        ns={'t':NS}
        self.assertEqual('LeastPrivilege',root.find('.//t:RunLevel',ns).text)
        self.assertEqual('InteractiveToken',root.find('.//t:LogonType',ns).text)
        self.assertEqual('false',root.find('.//t:Hidden',ns).text)
        self.assertEqual('IgnoreNew',root.find('.//t:MultipleInstancesPolicy',ns).text)
        self.assertEqual('SessionUnlock',root.find('.//t:StateChange',ns).text)
        self.assertIsNone(root.find('.//t:Repetition',ns))
        self.assertIsNone(root.find('.//t:RestartOnFailure',ns))
        self.assertEqual('-m lifeos_win.background',root.find('.//t:Arguments',ns).text)
