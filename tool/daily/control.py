"""USB workbench. Reads only diagnostics exported by the helper. No arbitrary tap commands."""
import argparse
import io
import os
import re
import subprocess
import time
from pathlib import Path
from vision import Image, PACK, ROOT, json, recognize

GAME = "com.tencent.tmgp.maplem"
QQ = "com.tencent.mobileqq"
BASE = "cn.maple.maple_event_helper"
APP = BASE+".lab"
SAFE = {"home","daily","menu","calendar","battle_report","offer","completed"}
COMMANDS = ("start","pause","resume","stop","status")
OUT = ROOT/"build"/"daily-export"

def run(*cmd):
    p=subprocess.run(cmd,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=18,
                     creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
    if p.returncode:
        msg=p.stderr.decode(errors="replace")
        if "INJECT_EVENTS" in msg or "SecurityException" in msg:
            raise RuntimeError("系统拒绝 ADB 手势，请检查 USB 调试（安全设置），或在助手内开启无障碍服务")
        raise RuntimeError("ADB 命令失败 "+str(cmd[3:5])+" · "+msg.splitlines()[0][:100] if msg else "设备无响应")
    return p.stdout

class Phone:
    def __init__(self,serial=None):
        raw=run("adb","devices").decode()
        online=re.findall(r"^(\S+)\s+device\r?$",raw,re.M)
        if not serial:
            if len(online)!=1: raise ValueError("请连接一台已授权手机，或用 --serial 指定")
            serial=online[0]
        if serial not in online: raise ValueError("指定的设备未授权或未连接")
        self.serial=serial

    def adb(self,*args):
        return run("adb","-s",self.serial,*args)

    def shell(self,*args):
        return self.adb("shell",*args).decode(errors="replace").strip()

    def foreground(self):
        state=self.shell("dumpsys","window","windows")
        focus=re.search(r"mCurrentFocus=Window\{[^\n]*?\bu\d+ ([\w.]+)/",state)
        if not focus:
            state=self.shell("dumpsys","window")
            focus=re.search(r"mCurrentFocus=Window\{[^\n]*?\bu\d+ ([\w.]+)/",state)
        return {GAME:"game",QQ:"qq"}.get(focus.group(1) if focus else "", "other")

    def frame(self):
        scope=self.foreground()
        if scope=="other": return "outside",0,0
        b=self.adb("exec-out","screencap","-p")
        if self.foreground()!=scope: return "changed",0,0
        with Image.open(io.BytesIO(b)) as im:
            scene=recognize(im,scope)
            # Never act on generic QQ pages or the game login behind a floating window.
            if scene=="login" and recognize(im,"qq")!="unknown": scene="obscured"
            return scene,im.width,im.height

    def relay(self,cmd):
        if cmd not in COMMANDS: raise ValueError("未知控制命令")
        s=self.shell("am","broadcast","-n",APP+"/"+BASE+".daily.ControlReceiver","--es","cmd",cmd)
        found=re.search(r'result=(-?\d+), data="(.*?)"',s)
        if not found or found[1]!="1":
            raise RuntimeError(found[2] if found else "请先安装新版助手并启用联调")
        return found[2]

    def perform(self,cmd,expect=None):
        if cmd=="probe":
            return f"前台 {self.foreground()} · {self.shell('wm','size')} · API {self.shell('getprop','ro.build.version.sdk')}"
        if cmd=="launch":
            entry=self.shell("cmd","package","resolve-activity","--brief","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-p",GAME).splitlines()[-1]
            if not re.fullmatch(re.escape(GAME)+r"/[\w.]+",entry):
                raise ValueError("未找到游戏入口")
            self.shell("am","start","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-n",entry)
            time.sleep(2)
            return "已请求打开游戏 · "+self.foreground()
        if cmd=="observe":
            name,w,h=self.frame()
            return f"{name} · {w} × {h}" if w else "目标未在前台，未截屏"
        if cmd=="step":
            if expect not in SAFE: raise ValueError("此场景不允许单步点按")
            if APP in self.shell("pm","list","packages",APP):
                if self.relay("status").split("|")[0]!="idle": raise ValueError("先停止调度器再单步调试")
            a=self.frame()
            if a[0]!=expect or self.frame()!=a or self.foreground()!="game":
                raise ValueError("与预期画面不一致，已取消")
            rule=next(r for r in json.loads(PACK.read_text())["rules"] if r["id"]==expect)
            x,y=rule["tap"]
            result=self.shell("input","tap",str(round(x*a[1]/1920)),str(round(y*a[2]/864)))
            if "Exception" in result: raise RuntimeError("系统拒绝点按")
            time.sleep(1)
            after=self.frame()[0]
            return f"{expect} → {after} · "+("未变化，未重试" if after==expect else "请核对结果")
        if cmd=="export":
            import zipfile
            data=self.adb("exec-out","content","read","--uri","content://"+APP+".daily/report")
            if not zipfile.is_zipfile(io.BytesIO(data)): raise RuntimeError("诊断不可用，请开启 USB 联调")
            OUT.mkdir(parents=True,exist_ok=True)
            dest=OUT/time.strftime("%Y%m%d-%H%M%S.zip")
            dest.write_bytes(data)
            return str(dest)
        return self.relay(cmd)

def gui(phone):
    import tkinter as tk
    from tkinter import ttk
    from concurrent.futures import ThreadPoolExecutor
    window=tk.Tk()
    window.title("枫岛助手   /   USB 联调")
    window.configure(bg="#171832")
    row=ttk.Frame(window,padding=18)
    row.grid()
    ttk.Label(row,text="三账号日常",font=("Microsoft YaHei UI",17,"bold")).grid(columnspan=4,sticky="w")
    out=tk.StringVar(value="已连接 · 读取状态中")
    ttk.Label(row,textvariable=out,wraplength=500,width=65).grid(columnspan=4,pady=18,sticky="w")
    work=ThreadPoolExecutor(max_workers=1)
    def send(cmd):
        future=work.submit(phone.perform,cmd)
        def poll():
            if not future.done(): window.after(120,poll);return
            try: out.set(future.result())
            except Exception as e: out.set(str(e))
        poll()
    for i,(label,cmd) in enumerate(zip(("启动","暂停","继续","停止","状态","观察","打开游戏","取回诊断"),(*COMMANDS,"observe","launch","export"))):
        ttk.Button(row,text=label,command=lambda c=cmd:send(c)).grid(row=2+i//4,column=i%4,padx=3,pady=4,ipady=6)
    send("status")
    window.mainloop()
    work.shutdown(wait=False,cancel_futures=True)

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("command",choices=(*COMMANDS,"gui","probe","launch","observe","step","export"))
    parser.add_argument("--serial",default=os.getenv("ANDROID_SERIAL"))
    parser.add_argument("--expect",choices=sorted(SAFE))
    args=parser.parse_args()
    try:
        phone=Phone(args.serial)
        if args.command=="gui": gui(phone)
        else: print(phone.perform(args.command,args.expect))
    except Exception as e: parser.exit(1,str(e)+"\n")
