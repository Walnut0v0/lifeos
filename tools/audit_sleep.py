"""Audit both flavors, sleep-only components, notification metadata access and deliverable identity."""
from pathlib import Path
import argparse,subprocess,sys,xml.etree.ElementTree as ET,re,hashlib,json,os
parser=argparse.ArgumentParser();parser.add_argument('--sdk',required=True);parser.add_argument('--output',required=True)
args=parser.parse_args();root=Path(__file__).resolve().parents[1];sdk=Path(args.sdk);output=Path(args.output)
aapt=sdk/'build-tools/35.0.0/aapt.exe';signer=sdk/'build-tools/35.0.0/apksigner.bat';ns='{http://schemas.android.com/apk/res/android}'
def run(command):
 p=subprocess.run([str(x) for x in command],cwd=root,capture_output=True,text=True,encoding='utf8',errors='replace')
 if p.returncode:raise RuntimeError((p.stdout+p.stderr)[-2000:])
 return p.stdout
listener=(root/'android/app/src/online/java/io/lifeos/focuslab/SleepNotificationListener.kt').read_text(encoding='utf8')
assert not re.search(r'\.(extras|tickerText|contentView|bigContentView|largeIcon|actions)|getActiveNotifications|onNotificationRankingUpdate',listener)
assert set(re.findall(r'sbn\.(\w+)',listener)) <= {'packageName','notification','key','postTime','user'}
summary={'version':'0.4.27-alpha','code':58,'tests':{},'lint':{},'artifacts':{},'privacy':'PASS'}
for flavor,cap in [('lab','Lab'),('online','Online')]:
 for mode in ['Debug','Release']:
  manifest=next((root/'android/app/build/intermediates').glob(f'merged_manifest*/{flavor}{mode}/**/AndroidManifest.xml'))
  run([sys.executable,'tools/audit.py',*(['--online'] if flavor=='online' else []),manifest])
  tree=ET.parse(manifest).getroot()
  services=[x for x in tree.findall('application/service') if 'SleepNotificationListener' in x.attrib.get(ns+'name','')]
  backup=[x for x in tree.findall('application/service') if 'BackupFocusService' in x.attrib.get(ns+'name','')]
  assert len(backup)==int(flavor=='online')
  if backup:
   assert backup[0].attrib.get(ns+'exported')=='false'
   assert backup[0].attrib.get(ns+'foregroundServiceType')=='specialUse'
  actions=[x for x in tree.findall('application/receiver') if 'SleepActionReceiver' in x.attrib.get(ns+'name','')]
  local=[x for x in tree.findall('application/activity') if 'LocalPlanActivity' in x.attrib.get(ns+'name','')]
  assert (len(local)==1)==(flavor=='online')
  if local:assert local[0].attrib.get(ns+'exported')=='false'
  assert (len(services)==1)==(flavor=='online') and (len(actions)==1)==(flavor=='online')
  if services:
   assert services[0].attrib.get(ns+'permission')=='android.permission.BIND_NOTIFICATION_LISTENER_SERVICE'
   assert services[0].attrib.get(ns+'exported')=='true'
   assert actions[0].attrib.get(ns+'exported')=='false'
  if mode=='Release':assert not any('DebugReceiver' in str(x.attrib) for x in tree.iter())
 apk=root/f'android/app/build/outputs/apk/{flavor}/debug/app-{flavor}-debug.apk'
 badging=run([aapt,'dump','badging',apk]);assert "versionCode='58'" in badging and "versionName='0.4.27-alpha'" in badging
 run([sys.executable,'tools/audit.py',*(['--online'] if flavor=='online' else []),apk,aapt])
 run([signer,'verify','--verbose',apk])
 counts={k:0 for k in ('tests','failures','errors')}
 for path in (root/f'android/app/build/test-results/test{cap}DebugUnitTest').glob('TEST-*.xml'):
  node=ET.parse(path).getroot()
  for key in counts:counts[key]+=int(node.get(key,0))
 assert counts['tests']>0 and counts['failures']==counts['errors']==0
 summary['tests'][flavor]=counts
 issues=ET.parse(root/f'android/app/build/reports/lint-results-{flavor}Debug.xml').getroot()
 summary['lint'][flavor]={s:sum(i.get('severity')==s for i in issues) for s in ('Error','Warning')}
 assert summary['lint'][flavor]['Error']==0
 data=apk.read_bytes();digest=hashlib.sha256(data).hexdigest()
 target=output/f'lifeos-{flavor}-v0.4.27.apk';output.mkdir(exist_ok=True)
 if target.exists() and target.read_bytes()!=data:
  backup=output/f'lifeos-{flavor}-v0.4.27-{hashlib.sha256(target.read_bytes()).hexdigest()[:12]}.apk'
  if not backup.exists():backup.write_bytes(target.read_bytes())
 target.write_bytes(data);summary['artifacts'][target.name]=digest
(output/'SHA256SUMS-v0.4.27.txt').write_text(''.join(v+'  '+k+'\n' for k,v in summary['artifacts'].items()),encoding='utf8')
print(json.dumps(summary,ensure_ascii=False))
