"""Publish one graph to the Android asset and portable agent reference."""
import json
from pathlib import Path

root = Path(__file__).resolve().parents[2]
source = Path(__file__).with_name("ui_map.json")
raw = source.read_bytes()
model = json.loads(raw)
pages = model["pages"]
ids = set()
lines = [f"# 场景与动作 · v{model['version']}", "",
         "手机端仍会根据当前状态、前序操作和控制权限过滤动作。", "",
         "|标识|功能|来源|预期|条件|远程支持|证据|", "|---|---|---|---|---|---|---|"]
for b in model["controls"]:
    assert b["id"] not in ids and set(b["from"] + b["to"]) <= pages.keys()
    ids.add(b["id"])
    lines.append("|" + "|".join([b["id"], b["title"], ", ".join(b["from"]),
                                  ", ".join(b["to"]), b["guard"],
                                  "可申请" if b["remote"] else "仅登记", b.get("evidence", "legacy")]) + "|")
menu = {b["id"]: b for b in model["controls"] if "menu" in b}
order = model["menu_policy"]["order"]
assert len(order) == len(menu) and set(order) == menu.keys()
assert menu.keys() == json.loads((root/"assets/daily/menu.json").read_text()).keys()
lines += ["", "## 右侧菜单", "", model["menu_policy"]["note"], "",
          "|编组|数量|本次账号显示的入口|", "|---|---|---|"]
groups = model["menu_policy"]["sample_groups"]
assert [k for keys in groups.values() for k in keys] == [k for k in order if menu[k]["menu"]["scrollable"]]
for name, keys in groups.items():
    assert all(menu[k]["menu"]["sample_section"] == name for k in keys)
    labels = "、".join(menu[k]["menu"]["label"] for k in keys)
    lines.append(f"|{name}|{len(keys)}|{labels}|")
lines += ["", "|样本分区|图标或名称|标识|位置|", "|---|---|---|---|"]
for key in order:
    meta = menu[key]["menu"]
    lines.append("|" + "|".join([meta["sample_section"], meta["label"], key,
                                "随列表滚动" if meta["scrollable"] else "固定"]) + "|")
guide = ["# 全部菜单 · 页面速查", "",
         "从主界面末位三横线进入。切换账号、滚动或返回后重新观察。以下按采样账号分组，菜单可以编辑。",
         "查找时优先用按钮 ID。页内文字只说明画面上看到了什么，不代表已点击或有权限执行。示例不包含账号、聊天或原图。",
         "遇到确认、传送、消费、领取、修改、发布、授权时暂停。页面打开可能自动结算或变为已读。每次只返回一层，再核对当前场景。", ""]
for group, keys in groups.items():
    guide += [f"## {group}", "", "|入口与 ID|落地页面|用途|画面线索与子入口|注意事项|返回方式|",
              "|---|---|---|---|---|---|"]
    for key in keys:
        b = menu[key]
        name = b["menu"]["label"]
        info = b["guide"]
        assert not b["remote"] and info["purpose"] and info["caution"]
        if info["verified"]:
            assert b["evidence"] == "device" and "unknown" not in b["to"]
        else:
            assert b["to"] == ["unknown"] and not info["landmarks"]
        guide.append("|" + "|".join([f"{name} `{key}`", info["page"], info["purpose"],
            "、".join(info["landmarks"]) or "待采集", info["caution"], info["back"]]) + "|")
    guide.append("")
(root/"skills/maple-world/references/menu-guide.md").write_text(
    "\n".join(guide).rstrip()+"\n", encoding="utf8")

for goal in model["goals"].values():
    assert set(goal.get("actions", [])) <= ids
lines += ["", "## 页面", ""] + [f"- {key} · {value}" for key, value in pages.items()]
(root/"assets/daily/ui_map.json").write_bytes(raw)
(root/"skills/maple-world/references/world.md").write_text(
    "\n".join(lines)+"\n", encoding="utf8")
print(len(pages), "pages,", len(ids), "buttons")
