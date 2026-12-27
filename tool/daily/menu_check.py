"""Validate inventory and replay optional local menu crops without committing frames."""
import base64
from pathlib import Path
import sys
import numpy as np
from menu_probe import grouping_state, OPTIONS, Image, SAMPLES, visible_menu
from ui_probe import MODEL, inspect

items = {b["id"]:b for b in MODEL["controls"] if "menu" in b}
assert items.keys() == SAMPLES.keys() | OPTIONS.keys() and len(items) == 63
assert all(not b["remote"] for b in items.values())
assert all(b["menu"]["scrollable"] != (SAMPLES | OPTIONS)[k]["fixed"] for k,b in items.items())


def draw(a, key, x=None, y=None):
    b = SAMPLES[key]
    x, y = x or b["x"], y or b["y"]
    w, h = (11,11) if b["fixed"] else (16,22)
    pattern = np.frombuffer(base64.b64decode(b["pattern"]),dtype=np.uint8).reshape(h,w)
    a[y-h:y+h,x-w:x+w] = pattern.repeat(2,0).repeat(2,1)


# Synthetic thumb positions exercise both states without changing the phone.
switch = OPTIONS["menu.options.group"]
for shift, state in [(None,"unknown"),(-11,"off"),(12,"on")]:
    mask = np.zeros((432,960), dtype=np.uint8)
    if shift is not None:
        x, y = switch["x"]+shift, switch["y"]
        mask[y-5:y+5,x-5:x+5] = 255
    assert grouping_state(Image.fromarray(mask),0)==state

frame = np.zeros((432,960), dtype=np.uint8)
for name in ("menu.close", "settings.open"):
    draw(frame, name)
draw(frame, "menu.bag", SAMPLES["menu.gift"]["x"])
draw(frame, "menu.guild", SAMPLES["menu.growth"]["x"], 278)
hits = visible_menu(Image.fromarray(frame))[1]
assert hits["menu.guild"] == (2*SAMPLES["menu.growth"]["x"],556)
assert hits["menu.bag"][0] == 2*SAMPLES["menu.gift"]["x"]
assert len(hits)==4
draw(frame,"menu.guild",y=155)
assert "menu.guild" not in visible_menu(Image.fromarray(frame))[1]
assert not visible_menu(Image.fromarray(frame//3))
print("Menu inventory, changed slots, duplicate and dimmed menu passed")

if len(sys.argv)>1:
    for width,height,pad in [(2712,1220,0),(1280,720,20)]:
        seen = set()
        for name in ("options","top","p1","p2","bottom","under","home","actual","pre"):
            crop = Image.open(Path(sys.argv[1])/f"scroll_{name}.png")
            image = Image.new("RGB",(width,height))
            image.paste(crop.resize((round(840*height/1220),height)),(width-round(944*height/1220)-pad,0))
            report = inspect(image)
            ids = {b["id"] for b in report.get("visible_controls",[])}
            if name in ("home","actual","pre"):
                assert not ids
                continue
            if name=="options":
                assert report["page"]=="menu_options" and ids==OPTIONS.keys(), report
                assert report["menu_grouping"]=="on" and not report["candidates"], report
                seen.update(ids)
                continue
            assert report["page"]=="menu" and {"menu.close","settings.open"}<=ids
            assert not any(items[k]["menu"]["sample"]==name and k not in ids for k in items), (name,ids)
            if name=="bottom":
                assert "menu.ranking" in ids and "menu.daily_play" not in ids and "menu.gems" not in ids
            seen.update(ids)
        assert seen==items.keys(), items.keys()-seen
        print(width, height, len(seen), "menu controls passed")
