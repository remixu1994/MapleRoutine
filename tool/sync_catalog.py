"""Sync only the generated tool catalogue. Run from the Flutter project root."""
import base64
import json
from pathlib import Path
import subprocess
import sys

schema = json.loads(Path('build/maple-tools.json').read_text(encoding='utf-8-sig'))
assert len(schema) == 15 and any(t['name'] == 'get_execution_history' for t in schema)
data = base64.b64encode(json.dumps(schema, ensure_ascii=False).encode()).decode()
remote = r'''
import base64, json, time, os, shutil, tempfile, runpy, subprocess
from pathlib import Path
home=Path.home()
folder=home/'.hermes'/'maple-link'
dest=folder/'maple-tools.json'
assert dest.is_file() and not dest.is_symlink()
old=dest.read_bytes()
new=base64.b64decode(data)
def tools(body):
    return {t["name"]:t for t in json.loads(body.decode('utf-8-sig'))}
a,b=tools(old),tools(new)
# Permit only the explicitly reviewed additive button ID change.
if "click_button" in a:
    ids=a["click_button"]["inputSchema"]["properties"]["button_id"]["enum"]
    if "team.confirm_leave" not in ids:
        ids.insert(ids.index("team.leave")+1,"team.confirm_leave")
assert a.keys() <= b.keys() and all(a[k]==b[k] for k in a)
def replace(body):
    fd,name=tempfile.mkstemp(dir=folder)
    with os.fdopen(fd,'wb') as f:
        f.write(body)
    os.replace(name,dest)
if tools(old)!=b:
    shutil.copy2(dest,folder/('maple-tools.json.bak-'+str(time.time_ns())))
    replace(new)
try:
    module=runpy.run_path(str(folder/'maple_link.py'))
    link=module['Link']()
    names=[t['name'] for t in link.listing()]
    assert 'get_execution_history' in names and len(names)==17 and "click_button" in names
    print('Catalog verified:',len(names),'including get_execution_history')
    cli=home/'.local/bin/hermes'
    p=subprocess.run([str(cli),'mcp','test','maple'],cwd=home,timeout=45,
                     stdin=subprocess.DEVNULL,capture_output=True)
    output=(p.stdout+p.stderr).decode(errors='replace').lower()
    assert p.returncode==0 and ('17 tool' in output or 'get_execution_history' in output) and 'failed' not in output
    print('Hermes maple registration verified')
except BaseException:
    if tools(old)!=b and dest.read_bytes()==new:
        replace(old)
        print('Restored previous catalog')
    raise
'''
ssh=['ssh.exe','-T','-o','UserKnownHostsFile='+str(Path.home()/'.ssh'/'known_hosts'),
     '-o','StrictHostKeyChecking=yes','-o','ForwardAgent=no','-o','ClearAllForwardings=yes',
     '-o','NumberOfPasswordPrompts=1','-o','ConnectTimeout=8','xymhao@192.168.31.97','python3 -u -']
sys.exit(subprocess.run(ssh,input=('data='+repr(data)+'\n'+remote).encode()).returncode)
