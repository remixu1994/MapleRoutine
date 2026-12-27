"""Run with four local frames in order: grouped, solo, start_multi, shortcut."""
import sys
from ui_probe import MODEL, inspect, Image

buttons = MODEL["controls"]
assert len({b["id"] for b in buttons}) == len(buttons)
for b in buttons:
    assert set(b["from"] + b["to"]) <= MODEL["pages"].keys()
    assert b["guard"]
assert len(sys.argv) == 5
for path, page, target in zip(sys.argv[1:], ["grouped", "solo", "start_multi", "shortcut"],
                              ["team.leave", "daily.open", "daily.confirm", "daily.execute"]):
    frame = Image.open(path)
    for size in [frame.size, (1920, 864)]:
        result = inspect(frame.resize(size))
        assert result["page"] == page, result
        ids = {b["id"] for b in result["candidates"]}
        assert target in ids and ("team.leave" in ids) == (page == "grouped")
    print(page, target, "OK")
for size in [(1920, 864), (1280, 720)]:
    assert not inspect(Image.new("RGB", size))["candidates"]
