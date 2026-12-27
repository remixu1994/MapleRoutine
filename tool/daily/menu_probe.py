"""Read-only inventory. Find the fixed frame before searching the scrolling area."""
import base64
import json
import numpy as np
from vision import PACK, Image

SAMPLES = json.loads(PACK.with_name("menu.json").read_text())
OPTIONS = {k:b for k,b in SAMPLES.items() if k.startswith("menu.options.")}
SAMPLES = {k:b for k,b in SAMPLES.items() if k not in OPTIONS}
ANCHORS = ("menu.close", "settings.open")


def grouping_state(image, offset):
    width = round(image.width * 432 / image.height)
    gray = np.asarray(image.convert("RGB").resize((width,432), Image.Resampling.BILINEAR), int).mean(2)
    switch = OPTIONS["menu.options.group"]
    x, y = width-960+switch["x"]+offset//2, switch["y"]
    left, right = [int((gray[y-7:y+8,c-7:c+8] > 215).sum()) for c in (x-11,x+12)]
    if right >= 55 and left < 15:
        return "on"
    if left >= 55 and right < 15:
        return "off"
    return "unknown"


def visible_menu(image):
    width = round(image.width * 432 / image.height)
    frame = image.convert("RGB").resize((width, 432), Image.Resampling.BILINEAR)
    gray = np.asarray(frame, dtype=np.int32).mean(axis=2).astype(int)
    bins = (gray[:-1, :-1] + gray[:-1, 1:] + gray[1:, :-1] + gray[1:, 1:]) // 4

    def errors(key, dx, ys):
        b = OPTIONS[key] if key in OPTIONS else SAMPLES[key]
        w, h = (11, 11) if b['fixed'] else (16, 22)
        x = width - 960 + b['x'] + dx
        ref = np.frombuffer(base64.b64decode(b['pattern']), dtype=np.uint8).reshape(h,w)
        tiles = np.lib.stride_tricks.sliding_window_view(bins[:, x-w:x+w-1:2], 2*h-1, axis=0)
        return np.abs(tiles[ys-h, :, ::2].transpose(0,2,1)-ref).mean(axis=(1,2))

    def fixed(key, dx):
        return errors(key, dx, np.array([SAMPLES[key]['y']]))[0]

    matches = [(sum(fixed(k, dx) for k in ANCHORS), dx) for dx in range(-36,37)
               if all(fixed(k, dx) <= 34 for k in ANCHORS)]
    if not matches or max(x for _,x in matches)-min(x for _,x in matches)>4:
        return None
    dx = min(matches)[1]
    # Match the three text buttons independently of the toggle position.
    if all(errors(k,dx,np.array([b["y"]]))[0] <= 29 for k,b in OPTIONS.items() if k!="menu.options.group"):
        return dx*2, {k:(2*(b["x"]+dx),2*b["y"]) for k,b in OPTIONS.items()}
    hits = {}
    confidence = {}
    slots = sorted({b["x"] for b in SAMPLES.values() if b["fixed"] and b["x"] < 890})
    columns = sorted({b["x"] for b in SAMPLES.values() if not b["fixed"]})
    for key, b in SAMPLES.items():
        if key in ANCHORS:
            x, y = b["x"], b["y"]
        elif b["fixed"]:
            ranked = sorted((fixed(key, dx+x-b["x"]), x) for x in slots)
            if ranked[0][0] > 36 or ranked[1][0] < ranked[0][0]+5:
                continue
            x, y = ranked[0][1], b["y"]
        else:
            ys = np.arange(67, 352)
            scores = np.array([errors(key, dx+x-b["x"], ys) for x in columns])
            col, i = np.unravel_index(scores.argmin(), scores.shape)
            best = scores[col, i]
            scores[col, np.abs(ys-ys[i]) <= 4] = 255
            if best > 23 or scores.min() < best+5:
                continue
            x, y = columns[col], int(ys[i])
        confidence[key] = fixed(key, dx+x-b["x"]) if b["fixed"] else best
        hits[key] = (2*(x+dx), 2*y)
    return dx*2, {k:v for k,v in hits.items() if not any(
        other != k and confidence[other] < confidence[k]+5 and abs(u-v[0]) < 32 and abs(t-v[1]) < 32 for other,(u,t) in hits.items())}
