"""Generate numeric UI descriptors from local reference frames. Never sample account data."""
from vision import *
import sys

FRAMES = ROOT/'build/daily'
pack = dict(schema=1,version=1,profile="redmi-20:9",rules=[])
def rule(frame,name,tap,*boxes):
    src=FRAMES/(f'10-36-{frame}.png' if isinstance(frame,int) else frame+'.png')
    a=normalize(Image.open(src))
    checks=[]
    for x,y,w,h,limit,color in boxes:
        ref=features(a,[x,y,w,h])
        checks.append(dict(rect=[x,y,w,h],limit=limit,color=color,
                         sample=base64.b64encode(bytes(ref.astype('uint8'))).decode()))
    pack['rules'].append(dict(id=name,scope='qq' if name.startswith('qq_') else 'game',
                              tap=tap,checks=checks))

# Coordinates are in the reference video, NOT the displayed size of the video player.
rule(6,'completed',[960,672],(746,386,430,46,11,16),(818,612,284,78,18,22))
rule(9,'exit_confirm',[1136,672],(884,398,158,66,14,18),(908,180,112,54,24,25),(1024,634,238,72,16,24))
rule(10,'privacy',None,(640,294,644,120,23,30),(1000,632,224,70,18,22))
rule(3,'start_multi',[1138,636],(710,308,504,80,13,17),(1010,602,274,68,18,23))
rule('11-26-13','start_single',[1138,636],(834,442,252,38,17,20),(710,364,500,44,14,18),(1010,602,274,68,18,23))
rule(1,'daily',[590,776],(806,34,300,66,22,26),(482,746,216,54,17,26))
rule(8,'settings',[864,512],(734,488,250,48,14,18),(722,356,276,44,17,18),(214,28,182,46,21,22))
rule(7,'menu',[1788,796],(1764,772,48,48,33,33),(1294,120,128,102,28,38))
rule(20,'calendar',[1654,73],(858,34,204,48,22,25),(1626,40,54,60,26,30))
rule(21,'battle_report',[1134,772],(840,48,242,56,21,26),(994,736,308,66,17,20))
rule('11-26-15','offer',[1554,44],(808,10,298,72,22,26),(1520,12,62,60,26,32))
rule('11-26-17','progress',None,(292,144,224,54,23,24),(248,364,182,174,24,26))
rule('11-26-14','commission',None,(770,142,366,52,28,32),(988,640,286,84,20,25))
rule(11,'login',[1060,682],(978,662,166,42,22,27),(786,662,150,42,23,30))
rule(18,'server',[952,562],(1516,24,190,56,23,24),(692,658,84,70,24,31))
for i in [0,22]:
    rule(i,'home',[117,392],(1764,22,58,52,37,54),(86,362,62,62,36,54),(86,226,62,62,40,54))
# QQ: templates use only static labels and buttons. Floating window offsets are learned on device.
rule(14,'qq_list',None,(90,486,184,34,18,16),(462,486,98,34,18,18))
rule(13,'qq_card',[324,664],(276,646,100,36,18,22),(224,582,204,46,18,25))
rule(16,'qq_grant',None,(104,264,446,46,16,18),(222,558,204,48,20,25))
PACK.write_text(json.dumps(pack,separators=(',',':')),encoding='utf-8')
