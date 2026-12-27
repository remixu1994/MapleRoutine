"""Build local button descriptors. Inputs: grouped, solo, daily confirmation, home."""
from vision import Image, normalize, features, ROOT
import base64
import json
import sys


def train(group, solo, confirm, home):
    rules = []
    def add(name, frame, *boxes):
        checks = []
        for x, y, w, h, limit, color in boxes:
            rect = [x, y, w, h]
            sample = features(frame, rect).astype("uint8").tobytes()
            checks.append(dict(rect=rect, limit=limit, color=color,
                               sample=base64.b64encode(sample).decode()))
        rules.append(dict(id=name, scope="game", checks=checks))

    for frame in [group, home]:
        add("hud", frame, (1768, 24, 48, 44, 38, 53), (96, 310, 44, 28, 40, 60))
    add("team", group, (90, 296, 54, 54, 32, 35))
    add("leave", group, (176, 456, 28, 28, 34, 44), (166, 486, 50, 16, 37, 50))
    add("solo", solo, *((188, y, 136, 44, 24, 28) for y in (254, 336, 416)))
    add("assistant", solo, (98, 374, 38, 36, 36, 52))
    add("execute", home, (90, 364, 54, 54, 38, 55),
        (228, 244, 146, 46, 36, 54), (494, 242, 38, 36, 39, 55))
    add("confirm", confirm, (888, 194, 144, 40, 18, 22),
        (632, 606, 256, 60, 22, 26), (1000, 606, 256, 60, 22, 26))
    return dict(rules=rules)


if __name__ == "__main__":
    payload = train(*(normalize(Image.open(path)) for path in sys.argv[1:]))
    existing = ROOT/"assets/daily/basic.json"
    if existing.exists():
        payload["panels"] = json.loads(existing.read_text(encoding="utf8"))["panels"]
    else:
        raise ValueError("Restore the bundled panel descriptors before retraining the HUD")
    existing.write_text(json.dumps(payload), encoding="utf8")
