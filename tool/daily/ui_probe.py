"""Read-only scene inventory for game screenshots. Does not dispatch gestures."""
import argparse
import io
import json
from pathlib import Path

from menu_probe import visible_menu, grouping_state
from vision import Image, PACK, normalize, recognize, score

MODEL = json.loads(Path(__file__).with_name("ui_map.json").read_text(encoding="utf8"))
RULES = json.loads(PACK.with_name("basic.json").read_text())["rules"]


def layers(image):
    """Match the Android reference viewport without stretching the game."""
    scale = image.height / 864
    delta = image.width / scale - 1920
    def layer(origin):
        return image.convert("RGB").transform(
            (960, 432), Image.Transform.AFFINE,
            (scale*2, 0, scale*origin, 0, scale*2, 0), Image.Resampling.BILINEAR)
    center = layer(delta/2)
    edge = center.copy()
    edge.paste(layer(0).crop((0, 0, 320, 432)), (0, 0))
    edge.paste(layer(delta).crop((820, 0, 960, 432)), (820, 0))
    return center, edge


def locate(screen, index):
    boxes = [{"checks": [r["checks"][index]]} for r in RULES if r["id"] == "hud"]
    hits = [dx for dx in range(-72, 73, 2)
            if any(score(screen, box, (dx, 0)) <= 1 for box in boxes)]
    if (not hits or hits[-1] - hits[0] > (36 if index == 0 else 18)
            or any(b-a > 2 for a, b in zip(hits, hits[1:]))):
        if index == 0:
            bars = [screen[y,887:905].mean() for y in (14, 22, 30)]
            gaps = [screen[y,887:905].mean() for y in (19, 27)]
            if min(bars) >= 230 and max(gaps) < 200:
                return 0
        return None
    return hits[len(hits)//2]


def menu_offset(image):
    # Menu panel slides in from the right edge, independently of the modal layer.
    rule = next(r for r in json.loads(PACK.read_text())["rules"] if r["id"] == "menu")
    width = round(image.width * 432 / image.height)
    scaled = image.resize((width, 432))
    right = normalize(scaled.crop((width-960, 0, width, 432)))
    hits = [dx for dx in range(-72, 73, 2) if score(right, rule, (dx, 0)) <= 1]
    if not hits or hits[-1]-hits[0] > 16 or any(b-a > 2 for a,b in zip(hits,hits[1:])):
        return None
    return hits[len(hits)//2]


def panel_scene(center):
    import base64
    import numpy as np
    gray = np.asarray(center.convert("L"), dtype=int)
    def match(box):
        x, y, w, h = box["rect"]
        patch = gray[y:y+h, x:x+w]
        values = [int(patch[j*h//8:(j+1)*h//8, i*w//16:(i+1)*w//16].mean())
                  for j in range(8) for i in range(16)]
        ref = np.frombuffer(base64.b64decode(box["sample"]), dtype=np.uint8)
        return np.abs(np.array(values)-ref).mean() <= box["limit"]
    panels = json.loads(PACK.with_name("basic.json").read_text())["panels"]
    hits = [key for key, boxes in panels.items() if all(map(match, boxes))]
    return hits[0] if len(hits) == 1 else None


def inspect(image):
    legacy = recognize(image)
    if image.height < 720 or not 1.76 <= image.width/image.height <= 2.42:
        return dict(size=image.size, legacy=legacy, page="unsupported",
                    label=MODEL["pages"]["unsupported"], candidates=[], signals=[], note="需要全屏横屏")
    center, edge = layers(image)
    page = recognize(center)
    if page in {"home", "unknown", "commission", "menu"}:
        page = panel_scene(center) or page
    offsets = dict(left=0, right=0, center=0)
    if page in {"home", "unknown", "menu"}:
        menu = visible_menu(image)
        if menu:
            dx, hits = menu
            scale = image.height/864
            visible = []
            for b in MODEL["controls"]:
                if b["id"] not in hits:
                    continue
                x, y = hits[b["id"]]
                visible.append(dict(id=b["id"], label=b["menu"]["label"], sample_section=b["menu"]["sample_section"],
                                    scrollable=b["menu"]["scrollable"],
                                    center=[round(image.width+(x-1920)*scale), round(y*scale)]))
            candidates = [dict(v, remote=False, title=next(b["title"] for b in MODEL["controls"] if b["id"]==v["id"]))
                          for v in visible if v["id"]=="settings.open"]
            options = "menu.options.group" in hits
            page = "menu_options" if options else "menu"
            return dict(size=image.size, legacy=legacy, page=page, label=MODEL["pages"][page],
                        menu_grouping=grouping_state(image,dx) if options else "unknown",
                        offsets=dict(offsets,right=dx), note="仅供观察", signals=[], candidates=candidates,
                        visible_controls=sorted(visible, key=lambda v:v["center"][::-1]))
        dx = menu_offset(image)
        if dx is not None:
            page = "menu"
            offsets["right"] = dx
        elif page == "menu":
            page = "unknown"
    if page in {"home", "unknown"}:
        screen = normalize(edge)
        left, right = locate(screen, 1), locate(screen, 0)
        if left is None or right is None:
            return dict(size=image.size, legacy=legacy, page="unknown",
                        label=MODEL["pages"]["unknown"], candidates=[], signals=[],
                        note="握手或菜单锚点缺失或不唯一")
        offsets.update(left=left, right=right)
    else:
        screen = normalize(center)
    leave_y = None
    signals = set()
    note = ""
    if page in {"unknown", "home", "start_single", "start_multi"}:
        signals = {r["id"] for r in RULES if r["id"]!="hud" and score(screen, r, (offsets["left"],0)) <= 1}
        if page.startswith("start_"):
            if "confirm" not in signals:
                page, note = "unknown", "启动正文已匹配，标题或双按钮未通过复核"
        if not page.startswith("start_") and not note:
            signals.add("hud")
        if "hud" in signals and "team" in signals:
            rule = next(r for r in RULES if r["id"] == "leave")
            hits = [y for y in range(290, 612, 2)
                    if score(screen, rule, (offsets["left"], y - 470)) <= 1]
            if hits and hits[-1] - hits[0] <= 10 and "solo" not in signals:
                page, leave_y = "grouped", hits[len(hits)//2]
            elif not hits and {"solo", "assistant"} <= signals:
                page = "solo"
            else:
                page, note = "team", "队伍状态不明确，等待复核"
        elif "hud" in signals and "execute" in signals:
            page = "shortcut"
        elif "hud" in signals:
            page, note = "home", "左栏没有匹配日常执行条，不能直接确认启动"

    controls = []
    for button in MODEL["controls"]:
        if page == "menu" and button.get("menu", {}).get("scrollable"):
            continue
        if page in button["from"] and button.get("evidence") != "visible_only":
            x, y = button["point"]
            if y == "leave_y":
                y = leave_y
            w, h = MODEL["reference"]
            anchor = button["anchor"]
            scale = image.height/h
            origin = (image.width - w*scale) * {"left": 0, "center": .5, "right": 1}[anchor]
            controls.append(dict(id=button["id"], title=button["title"],
                                 center=[round(origin+(x+offsets[anchor])*scale), round(y*image.height/h)],
                                 guard=button["guard"], expected=button["to"],
                                 evidence=button.get("evidence","legacy"), remote=button["remote"]))
    return dict(size=image.size, legacy=legacy, page=page,
                label=MODEL["pages"][page], offsets=offsets, note=note, signals=sorted(signals),
                candidates=controls)


if __name__ == "__main__":
    import sys
    sys.stdout.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser()
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--image")
    source.add_argument("--serial")
    args = parser.parse_args()
    if args.image:
        frame = Image.open(args.image)
    else:
        from control import Phone
        phone = Phone(args.serial)
        if phone.foreground() != "game":
            raise SystemExit("游戏不在前台")
        frame = Image.open(io.BytesIO(phone.adb("exec-out", "screencap", "-p")))
        if phone.foreground() != "game":
            raise SystemExit("窗口变化，已丢弃")
    print(json.dumps(inspect(frame), ensure_ascii=False, indent=2))
