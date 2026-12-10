"""Render a current-user, least-privilege Task Scheduler configuration."""
from pathlib import Path
import xml.etree.ElementTree as ET
import subprocess
import sys
import os
import csv
from .platform import no_console

TASK_NAME='LifeOS Windows Focus Agent'
NS='http://schemas.microsoft.com/windows/2004/02/mit/task'


def render_task(user_sid, pythonw, project):
    if not user_sid.startswith('S-1-') or any(c not in 'S0123456789-' for c in user_sid):
        raise ValueError('SID')
    root=ET.Element('Task',version='1.4',xmlns=NS)
    def add(parent,name,text=None,**attributes):
        e=ET.SubElement(parent,name,attributes)
        if text is not None:e.text=text
        return e
    info=add(root,'RegistrationInfo')
    add(info,'Description','LifeOS current-user focus scheduling; disable this task to stop automatic startup.')
    triggers=add(root,'Triggers')
    logon=add(triggers,'LogonTrigger');add(logon,'Enabled','true');add(logon,'UserId',user_sid)
    unlock=add(triggers,'SessionStateChangeTrigger');add(unlock,'Enabled','true');add(unlock,'StateChange','SessionUnlock');add(unlock,'UserId',user_sid)
    resume=add(triggers,'EventTrigger');add(resume,'Enabled','true')
    add(resume,'Subscription',"<QueryList><Query Id='0' Path='System'><Select Path='System'>*[System[Provider[@Name='Microsoft-Windows-Power-Troubleshooter'] and EventID=1]]</Select></Query></QueryList>")
    principals=add(root,'Principals');principal=add(principals,'Principal',id='User')
    add(principal,'UserId',user_sid);add(principal,'LogonType','InteractiveToken');add(principal,'RunLevel','LeastPrivilege')
    settings=add(root,'Settings')
    for key,value in [('MultipleInstancesPolicy','IgnoreNew'),('DisallowStartIfOnBatteries','false'),('StopIfGoingOnBatteries','false'),
                      ('AllowHardTerminate','true'),('StartWhenAvailable','true'),('RunOnlyIfNetworkAvailable','false'),
                      ('AllowStartOnDemand','true'),('Enabled','true'),('Hidden','false'),('ExecutionTimeLimit','PT0S')]:add(settings,key,value)
    actions=add(root,'Actions',Context='User');action=add(actions,'Exec')
    add(action,'Command',str(Path(pythonw).resolve()));add(action,'Arguments','-m lifeos_win.background')
    add(action,'WorkingDirectory',str(Path(project).resolve()))
    return ET.tostring(root,encoding='unicode')


def _parse(data):
    return ET.fromstring(data.decode('utf16') if data.startswith((b'\xff\xfe',b'\xfe\xff')) else data.decode('utf8'))


def query():
    result=subprocess.run(['schtasks.exe','/query','/tn',TASK_NAME,'/xml'],capture_output=True,timeout=10,**no_console())
    return _parse(result.stdout) if result.returncode==0 else None


def verify_owned(root,project):
    ns={'t':NS}
    if root is None:return
    if root.find('.//t:Arguments',ns).text!='-m lifeos_win.background' or Path(root.find('.//t:WorkingDirectory',ns).text)!=Path(project).resolve():
        raise ValueError('UNRELATED_TASK_NOT_MODIFIED')


def install(project):
    from .platform import read
    from .startup import startup_folder,ENTRY_NAME,render_entry
    home=Path(os.environ['LOCALAPPDATA'])/'LifeOSWindows'
    if read(home/'config.json',{}).get('execution_approved') is not True:raise ValueError('EXECUTION_NOT_APPROVED')
    project=Path(project).resolve();verify_owned(query(),project)
    sid=list(csv.reader(subprocess.check_output(['whoami','/user','/fo','csv','/nh'],text=True,timeout=10,**no_console()).splitlines()))[0][1]
    pythonw=Path(sys.executable).with_name('pythonw.exe')
    if not pythonw.is_file():raise ValueError('PYTHONW_NOT_FOUND')
    spec=home/'task-startup.xml';spec.write_text(render_task(sid,pythonw,project),encoding='utf16')
    result=subprocess.run(['schtasks.exe','/create','/tn',TASK_NAME,'/xml',str(spec),'/f'],capture_output=True,timeout=15,**no_console())
    if result.returncode:raise RuntimeError('TASK_REGISTRATION_FAILED')
    current=query()
    if current is None:raise RuntimeError('TASK_NOT_READ_BACK')
    verify_owned(current,project)
    old=startup_folder()/ENTRY_NAME
    if old.exists() and old.read_text(encoding='utf8').replace('\r\n','\n')==render_entry(sys.executable,project).replace('\r\n','\n'):
        old.unlink()


def remove(project):
    verify_owned(query(),project)
    result=subprocess.run(['schtasks.exe','/delete','/tn',TASK_NAME,'/f'],capture_output=True,timeout=10,**no_console())
    if result.returncode and query() is not None:raise RuntimeError('TASK_REMOVAL_NOT_CONFIRMED')


if __name__=='__main__':
    import argparse,json
    parser=argparse.ArgumentParser();parser.add_argument('action',choices=['install','status','remove'])
    args=parser.parse_args();project=Path(__file__).resolve().parents[1]
    if args.action=='install':install(project)
    elif args.action=='remove':
        remove(project)
    print(json.dumps({'scheduled_task_registered':query() is not None,'current_user_only':True}))
