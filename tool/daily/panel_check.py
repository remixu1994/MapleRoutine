"""Validate world-model routes and optionally replay local, masked Redmi captures.

Run python tool/daily/panel_check.py [sample-dir]. Frames stay outside git.
"""
import json
import sys
from pathlib import Path
from ui_probe import MODEL, PACK, Image, inspect

expected = {
    'party1':'solo','party2':'solo','solo3':'solo','hud_end':'solo','check1':'solo',
    'home1':'home','daily2':'shortcut','leader':'grouped','left1':'team_exit',
    'create1':'team_create','dlgcreate':'team_review','guild1':'guild',
    'guildtask':'guild_tasks','guildach':'guild_achievements','guildbuild':'guild_build',
    'guildskill':'guild_skills','guildboard':'guild_board','play4':'daily_play',
    'commission1':'commission_board','union':'union_settlement','union2':'union',
    'bag1':'bag_expired','bag2':'bag','backskill_retry':'bag_warning',
    'skill_final':'bag_warning','skills1':'menu','skills2':'skills','skills3':'skills',
    **{x:x for x in ('growth','book','rank','matrix','pets','smith','gems')},
    **{x:'menu' for x in ('menu3','menu4','menu5','menu_end','bagclose','backbook',
       'backcommission1','backgems','backgrowth','backmatrix','backpets','backrank',
       'backskills1','backsmith','backsmith2','backunion')}
}

assert MODEL == json.loads(PACK.with_name("ui_map.json").read_text(encoding="utf8"))
panels = json.loads(PACK.with_name("basic.json").read_text())["panels"]
assert set(expected.values()) <= MODEL["pages"].keys()
assert {name for name in panels if not name.startswith("panel_")} <= set(expected.values())
buttons = {b['id']: b for b in MODEL['controls']}
assert len(buttons) == len(MODEL['controls'])
for b in buttons.values():
    assert set(b['from'] + b['to']) <= MODEL['pages'].keys()
    if b.get('evidence') == 'visible_only':
        assert not b['remote']
assert 'team_exit' in buttons['team.leave']['to']
assert buttons['team.confirm_leave']['from'] == ['team_exit']
assert buttons['team.confirm_leave']['to'] == ['solo']
assert not any(buttons[k]['remote'] for k in ('team.create_confirm','menu.union','bag.dismiss'))
for mode in ['L', 'RGB']:
    for size in [(1280,720),(2712,1220)]:
        assert inspect(Image.new(mode,size))['page'] == 'unknown'
print(len(panels), 'panel rules, graph and negative checks passed')
if len(sys.argv)>1:
    for label,page in expected.items():
        with Image.open(Path(sys.argv[1])/(label+'.jpg')) as im:
            actual=inspect(im.resize((2712,1220)))['page']
            assert actual==page,(label,page,actual)
    print(len(expected), 'frames passed')

# Additional menu pages use masked, local samples. Keep old fixtures usable by themselves.
entries = {k for keys in MODEL['menu_policy']['sample_groups'].values() for k in keys}
assert len(entries) == 45
for key in entries:
    b = buttons[key]
    assert b['guide']['verified'] == (b.get('evidence') == 'device')
    assert b['remote'] is False
for name in sorted(panels):
    if not name.startswith('panel_'):
        continue
    entry, = [buttons[k] for k in entries if name in buttons[k]['to']]
    assert name in entry['to'] and name in MODEL['pages']
    if len(sys.argv)>2:
        with Image.open(Path(sys.argv[2])/('visit_'+name[6:]+'.jpg')) as im:
            for size in [(2712,1220),(1920,864)]:
                actual = inspect(im.resize(size))['page']
                assert actual in entry['to'], (name, actual, size)
print('Menu guide and routes passed')
