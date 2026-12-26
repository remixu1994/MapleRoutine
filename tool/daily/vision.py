"""Reference reader for the offline pack, also used by the ADB probe."""
import base64
import json
from pathlib import Path
from PIL import Image
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "assets/daily/daily.json"

def normalize(image):
    return np.asarray(image.convert("RGB").resize((960,432), Image.Resampling.BILINEAR), dtype=np.int32)

def features(a, box):
    x,y,w,h = [n//2 for n in box]
    patch = a[y:y+h, x:x+w]
    # Cell averages, at most 40 x 12. Include RGB means to reject dimmed backgrounds.
    rows,cols = min(12,h), min(40,w)
    yy = np.arange(rows+1)*h//rows
    xx = np.arange(cols+1)*w//cols
    v = patch.mean(axis=2,dtype=float).astype(int)
    sums = np.add.reduceat(np.add.reduceat(v,yy[:-1],axis=0),xx[:-1],axis=1)
    return np.r_[patch.mean(axis=(0,1)).astype(int), (sums//np.outer(np.diff(yy),np.diff(xx))).ravel()]

def score(a, rule, offset=(0,0)):
    worst=0
    for p in rule['checks']:
        x,y,w,h=p['rect']
        x,y=x+offset[0],y+offset[1]
        if x<0 or y<0 or x+w>1920 or y+h>864: return 999
        v=features(a,[x,y,w,h])
        d=np.abs(v-np.frombuffer(base64.b64decode(p['sample']),dtype=np.uint8))
        worst=max(worst,d[:3].max()/p['color'],d[3:].mean()/p['limit'])
        if worst>1: break
    return worst

def recognize(image, package='game', pack=None):
    if image.width < 800 or abs(image.width/image.height-1920/864)>.04:
        return 'unsupported'
    a=normalize(image)
    for rule in (pack or json.loads(PACK.read_text(encoding='utf-8')))['rules']:
        if rule['scope']!=package: continue
        if score(a,rule)<=1: return rule['id']
    return 'unknown'
