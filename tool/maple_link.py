"""Hermes stdio MCP transport for Maple. No listener, no gesture retries."""
import http.client
import json
import os
from pathlib import Path
import re
import ssl
import sys
import threading
import time
from urllib.parse import urlsplit
import ipaddress

BASE = Path(__file__).resolve().parent
HOME = BASE.parent
VERSION = "2025-11-25"
SCHEMAS = json.loads((BASE / "maple-tools.json").read_text(encoding="utf-8-sig"))
NAMES = {t["name"] for t in SCHEMAS}
CHECKS = {"connection_status": "检查手机连接、最近心跳和可用工具。断线时仍可用。",
          "reconnect": "立即重新连接手机并刷新权限。不会重放动作。"}
for name, desc in CHECKS.items():
    SCHEMAS.append({"name": name, "description": desc,
                    "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False},
                    "annotations": {"readOnlyHint": True, "destructiveHint": False}})

class Offline(Exception):
    pass

def reason(exc):
    if isinstance(exc, Offline):
        return str(exc)
    if isinstance(exc, ssl.SSLCertVerificationError):
        return "TLS_VERIFY：证书、手机 IP 或时间不匹配"
    if isinstance(exc, ssl.SSLError):
        return "TLS_ERROR：证书格式或 TLS 握手异常"
    if isinstance(exc, TimeoutError):
        return "TIMEOUT：手机响应超时，请查看助手前台和网络"
    if isinstance(exc, ConnectionRefusedError):
        return "REFUSED：请确认已在手机开启 MCP，息屏后需重新开启"
    if isinstance(exc, FileNotFoundError):
        return "CONFIG：请检查证书和 .env 文件"
    if isinstance(exc, OSError):
        return "NETWORK：手机未响应，请核对 Wi-Fi 和地址"
    return "PROTOCOL：响应格式不正确"

def send(message):
    with output_lock:
        print(json.dumps({"jsonrpc": "2.0", **message}, ensure_ascii=False, separators=(",", ":")), flush=True)

output_lock = threading.Lock()

# Hermes counts isError responses against the entire server. A phone which
# explicitly refused an observation is reachable. Report that negative outcome
# as data, never as a screenshot, a performed action or a transport failure.
OBSERVATION_STATES = {
    'WINDOW_CHANGED', 'WINDOW_BLOCKED', 'SCENE_BLOCKED', 'NO_WINDOW',
    'WINDOW_SIZE', 'SCREEN_RATIO', 'LOCAL_BUSY', 'CAPTURE_FAILED'
}

def phone_result(name, result):
    if result.get("isError") is not True:
        return result
    blocks = result.get("content", [])
    if len(blocks) != 1 or blocks[0].get("type") != "text":
        return result
    message = blocks[0].get("text", "")
    legacy = {"Window changed": "WINDOW_CHANGED", "Refresh screenshot": "STALE_FRAME",
              "Local runner in control": "LOCAL_BUSY"}
    code = legacy.get(message)
    if not code:
        match = re.match(r"^\[([A-Z_]+)\]", message)
        code = match[1] if match else None
    if code not in OBSERVATION_STATES and code != "STALE_FRAME":
        return result
    if name not in {"screenshot", "get_ui_tree", "tap", "swipe", "back", "home"}:
        return result
    note = ("等待窗口稳定后重新截图，不要重放手势。" if code in {"WINDOW_CHANGED", "STALE_FRAME"}
            else "请在手机核对前台、权限和任务状态，暂停操作。")
    return text_result(json.dumps({"ok":False, "tool":name, "code":code,
        "phone":"connected", "performed":False, "message":message,
        "next":note}, ensure_ascii=False))

class Link:
    def __init__(self):
        self.lock = threading.Lock()
        self.probing = threading.Lock()
        self.ready = threading.Event()
        self.stop = threading.Event()
        self.state, self.detail, self.live, self.last_ok = "checking", "", set(), None
        self.counter = 0
        self.notified = None

    def post(self, method, params, timeout=5):
        endpoint = urlsplit((BASE / "endpoint").read_text().strip())
        if (endpoint.scheme != "https" or endpoint.port != 8765 or endpoint.path != "/mcp"
                or not ipaddress.IPv4Address(endpoint.hostname).is_private):
            raise Offline("CONFIG：请检查手机地址")
        lines = (HOME / ".env").read_text().splitlines()
        tokens = [m[1] for line in lines if (m := re.fullmatch(
            r'\s*(?:export\s+)?MAPLE_MCP_TOKEN\s*=\s*["\x27]?([a-zA-Z0-9_-]{43})["\x27]?\s*', line))]
        if len(tokens) != 1:
            raise Offline("CONFIG：请检查 MAPLE_MCP_TOKEN")
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
        ctx.load_verify_locations(cafile=str(HOME / "maple-ca.pem"))
        with self.lock:
            self.counter += 1
            seq = self.counter
        conn = http.client.HTTPSConnection(endpoint.hostname, endpoint.port, context=ctx, timeout=timeout)
        try:
            conn.request("POST", "/mcp", json.dumps({"jsonrpc": "2.0", "method": method,
                         "params": params, "id": seq}),
                         {"Content-Type": "application/json", "MCP-Protocol-Version": VERSION,
                          "Accept": "application/json, text/event-stream", "Authorization": "Bearer " + tokens[0]})
            response = conn.getresponse()
            if response.status in (401, 403):
                raise Offline("AUTH：手机拒绝认证，请核对令牌与地址")
            if response.status != 200:
                raise Offline("HTTP " + str(response.status))
            obj = json.loads(response.read(8 * 1024 * 1024))
            if obj.get("id") != seq or obj.get("jsonrpc") != "2.0":
                raise Offline("PROTOCOL：响应编号不一致")
            return obj
        finally:
            conn.close()

    def transition(self, state, detail="", live=None):
        with self.lock:
            changed = self.state != state
            refresh = changed or (live is not None and self.live != set(live))
            self.state, self.detail = state, detail
            if live is not None:
                self.live = set(live)
            if state == "connected":
                self.last_ok = int(time.time())
            notify = changed and (state == "disconnected" or self.notified == "disconnected")
            self.notified = state
        if refresh and self.ready.is_set() and not self.stop.is_set():
            send({"method": "notifications/tools/list_changed"})
        if notify and self.ready.is_set() and not self.stop.is_set():
            send({"method": "notifications/message", "params": {
                "level": "warning" if state == "disconnected" else "info", "logger": "maple",
                "data": "手机 MCP 已断开 · " + detail if state == "disconnected" else "手机 MCP 已恢复"}})

    def probe(self):
        with self.probing:
            try:
                if "result" not in self.post("ping", {}, 4):
                    raise Offline("PROTOCOL：心跳未被接受")
                listing = self.post("tools/list", {}, 4)["result"]["tools"]
                live = NAMES.intersection(t["name"] for t in listing)
                if "device_status" not in live:
                    raise Offline("PROTOCOL：未发现 Maple 工具")
                self.transition("connected", live=live)
            except Exception as exc:
                self.transition("disconnected", reason(exc))

    def monitor(self):
        self.ready.wait()
        while not self.stop.is_set():
            self.probe()
            self.stop.wait(20)

    def status(self):
        with self.lock:
            return {"state": self.state, "reason": self.detail,
                    "last_ok_unix": self.last_ok, "check_interval_seconds": 20,
                    "available": sorted(self.live) if self.state == "connected" else [],
                    "registered": sorted(NAMES), "manual_reconnect": "reconnect"}

    def listing(self):
        state = self.status()
        def describe(t):
            if t["name"] in CHECKS:
                return t
            label = state["state"]
            if label == "connected" and t["name"] not in state["available"]:
                label = "disabled"
            return dict(t, description="[" + label + "] " + t["description"])
        return [describe(t) for t in SCHEMAS]

    def call(self, params):
        name = params.get("name")
        if name not in CHECKS and name not in NAMES:
            return text_result("[UNKNOWN_TOOL] 工具不存在", True)
        if name == "reconnect" or self.status()["state"] != "connected":
            self.probe()
        status = self.status()
        if name in CHECKS:
            return text_result(json.dumps(status, ensure_ascii=False))
        if status["state"] != "connected":
            return text_result("[DISCONNECTED] 手机 MCP 已断开，工具仍已注册。"
                               + status["reason"] + "。请调用 reconnect。", True)
        if name not in status["available"]:
            return text_result("[DISABLED] 已连接，手机当前为只读模式或未提供该操作。", True)
        try:
            # New TLS connection per call. Never replay an uncertain mutation.
            reply = self.post("tools/call", {"name":name, "arguments":params.get("arguments", {})}, 15)
            if "error" in reply:
                return text_result("[TOOL_REJECTED] 手机已连接，请检查参数、权限或刷新工具状态。", True)
            return phone_result(name, reply["result"])
        except Exception as exc:
            self.transition("disconnected", reason(exc))
            return text_result("[DISCONNECTED] 手机连接异常，执行结果未确认。"
                               + reason(exc) + "。重连后先观察，禁止自动重复操作。", True)

def text_result(value, failed=False):
    return {"content":[{"type":"text", "text":value}], "isError":failed}

def main():
    phone = Link()
    threading.Thread(target=phone.monitor, daemon=True).start()
    try:
        for line in sys.stdin:
            msg = json.loads(line)
            method = msg.get("method")
            if method == "notifications/initialized":
                phone.ready.set()
            if "id" not in msg or not method:
                continue
            params = msg.get("params", {})
            if method == "initialize":
                v = params.get("protocolVersion")
                result = {"protocolVersion":v if v in (VERSION,"2025-06-18","2025-03-26") else VERSION,
                          "capabilities":{"tools":{"listChanged":True},"logging":{}},
                          "serverInfo":{"name":"maple-link","version":"1.7.2"},
                          "instructions":"Use connection_status for phone state. ok=false means the tool failed, even when the phone is connected. Follow next and never repeat uncertain gestures."}
            elif method in ("ping", "logging/setLevel"):
                result = {}
            elif method == "tools/list":
                result = {"tools":phone.listing()}
            elif method == "tools/call":
                result = phone.call(params)
            else:
                send({"id":msg["id"],"error":{"code":-32601,"message":"Method not found"}})
                continue
            send({"id":msg["id"],"result":result})
    finally:
        phone.stop.set()

if __name__ == "__main__":
    main()
