"""Exercise the real phone MCP endpoint. No ADB or game controls."""
import argparse
import asyncio
import base64
import hashlib
import http.client
import ipaddress
import json
import re
import site
import ssl
import struct
import sys
from pathlib import Path

BUILD = Path(__file__).resolve().parents[1] / "build"
PAIR = BUILD / "mcp-pair" / "pair.txt"
sys.path.insert(0, str(BUILD / "hermes-sdk"))
OUT = BUILD / "practice"


def check(ok, msg):
    if not ok:
        raise RuntimeError(msg)


def connect():
    raw = PAIR.read_bytes()
    text = raw.decode("utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig")
    cert = re.search(r"-----BEGIN CERTIFICATE-----([a-zA-Z0-9+/=\s]+)-----END CERTIFICATE-----", text)
    check(cert, "Missing PEM certificate")
    token = re.search(r"(?m)^\s*(?:MAPLE_MCP_TOKEN=|Bearer )?([A-Za-z0-9_-]{43})\s*$", text[cert.end():])
    check(token, "Missing token line")
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    tls.load_verify_locations(cadata=cert.group().replace("\r", "") + "\n")
    return tls, "Bearer " + token.group(1)


class Wire:
    def __init__(self, ip, context, bearer):
        self.ip, self.context, self.bearer = ip, context, bearer
        self.i = 0
        self.version = None

    async def send(self, method, params=None, notify=False):
        self.i += 1
        msg = {"jsonrpc": "2.0", "method": method, "params": params or {}}
        if not notify:
            msg["id"] = self.i
        headers = {"Authorization": self.bearer, "Content-Type": "application/json",
                   "Accept": "application/json, text/event-stream"}
        if self.version:
            headers["MCP-Protocol-Version"] = self.version
        conn = http.client.HTTPSConnection(self.ip, 8765, context=self.context, timeout=12)
        try:
            conn.request("POST", "/mcp", json.dumps(msg), headers)
            res = conn.getresponse()
            body = res.read(8 * 1024 * 1024)
            check(res.status == (202 if notify else 200), f"{method} HTTP {res.status}")
            if notify:
                return
            reply = json.loads(body)
            check(reply.get("id") == self.i and "result" in reply and reply.get("jsonrpc") == "2.0",
                  f"RPC failure {method}")
            return reply["result"]
        finally:
            conn.close()

    async def run(self, args):
        init = await self.send("initialize", {"protocolVersion": "2025-11-25",
              "capabilities": {}, "clientInfo": {"name": "hermes-practice-check", "version": "1.0"}})
        check(init["serverInfo"]["name"] == "maple-phone", "Unexpected endpoint")
        self.version = init["protocolVersion"]
        await self.send("notifications/initialized", notify=True)
        await self.send("ping")
        tools = await self.send("tools/list")
        async def invoke(name, kw):
            return await self.send("tools/call", {"name": name, "arguments": kw})
        await exercise(args, invoke, self.version, [t["name"] for t in tools["tools"]])


async def sdk(args, context, bearer):
    site.addsitedir(str(BUILD / "hermes-sdk"))
    import httpx
    from mcp import ClientSession
    from mcp.client.streamable_http import streamable_http_client

    async with httpx.AsyncClient(verify=context, trust_env=False, follow_redirects=False,
                                 headers={"Authorization": bearer}, timeout=15) as http:
        async with streamable_http_client(f"https://{args.ip}:8765/mcp", http_client=http) as (rx, tx, _):
            async with ClientSession(rx, tx) as session:
                init = await session.initialize()
                check(init.serverInfo.name == "maple-phone", "Unexpected endpoint")
                await session.send_ping()
                tools = await session.list_tools()
                async def invoke(name, kw):
                    return (await session.call_tool(name, kw)).model_dump(mode="json", by_alias=True)
                await exercise(args, invoke, init.protocolVersion, [t.name for t in tools.tools])


async def exercise(args, invoke, protocol, tools):
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    print("protocol", protocol, "tools", len(tools), ", ".join(tools))
    async def call(name, **kwargs):
        check(name in tools, "Unavailable tool " + name)
        reply = await invoke(name, kwargs)
        content = reply["content"]
        if reply.get("isError"):
            raise RuntimeError(name + " rejected: " + content[0]["text"][:110])
        return json.loads(content[0]["text"]), content[1:]

    async def observe(tag):
        tree, _ = await call("get_ui_tree")
        check(tree["scene"] == "practice" and "点我一次" in tree["labels"], "Not on practice screen")
        print(tag, tree["labels"])
        frame, rest = await call("screenshot")
        check(frame["scene"] == "practice" and len(rest) == 1, "Unexpected scene or image")
        data = base64.b64decode(rest[0]["data"], validate=True)
        check(rest[0]["mimeType"] == "image/png" and data[:8] == b"\x89PNG\r\n\x1a\n"
              and struct.unpack(">II", data[16:24]) == (frame["width"], frame["height"]), "Bad PNG")
        OUT.mkdir(exist_ok=True)
        (OUT / (args.action + "-" + tag + ".png")).write_bytes(data)
        print(tag, "PNG", frame["width"], frame["height"], hashlib.sha256(data).hexdigest()[:12])
        return frame, " ".join(tree["labels"]), data

    state, _ = await call("device_status")
    print("status", state, flush=True)
    if args.action == "status":
        return
    check(state["accessibility"] and state["window_capture"], "Enable daily accessibility")
    check(not state["star"] and state["daily"] != "running", "Local runner owns device")
    if args.action == "open" and state["foreground"] != "practice":
        check(state["foreground"] == "private", "Bring helper to foreground")
        await call("open_app", app="practice")
        await asyncio.sleep(1.2)
        state, _ = await call("device_status")
    check(state["foreground"] == "practice", "Practice not in foreground")
    frame, before, img = await observe("before")
    if args.action in ("open", "see"):
        return
    check(frame["width"] == args.width and frame["height"] == args.height, "View size changed")
    params = {"frame_id": frame["frame_id"]}
    if args.action == "tap":
        x, y = args.xy
        params.update(x=x, y=y)
    elif args.action == "swipe":
        x1, y1, x2, y2 = args.xy
        params.update(x1=x1, y1=y1, x2=x2, y2=y2, duration_ms=650)
    result, _ = await call(args.action, **params)
    check(result["performed"], "Gesture did not complete")
    await asyncio.sleep(.85)
    if args.action == "back":
        state, _ = await call("device_status")
        check(state["foreground"] == "private", "Did not return to helper")
        print("PASS back")
        return
    fresh, after, new_img = await observe("after")
    check(frame["frame_id"] != fresh["frame_id"] and img != new_img, "No visible change")
    def values(labels):
        return (int(re.search(r"点击\s*(\d+)\s*次", labels)[1]),
                int(re.search(r"(\d+)%", labels)[1]))
    c0, p0 = values(before)
    c1, p1 = values(after)
    if args.action == "tap":
        check(c1 == c0 + 1 and p1 == p0, "Tap not verified")
    else:
        check(c1 == c0 and p1 > p0, "Slider did not move right")
    print("PASS", args.action, (c0, p0), "->", (c1, p1))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("ip")
    parser.add_argument("action", choices=["status", "open", "see", "tap", "swipe", "back"])
    parser.add_argument("xy", nargs="*", type=int)
    parser.add_argument("--width", type=int)
    parser.add_argument("--height", type=int)
    parser.add_argument("--sdk", action="store_true")
    args = parser.parse_args()
    addr = ipaddress.IPv4Address(args.ip)
    check(addr.is_private and not addr.is_link_local and not addr.is_unspecified, "LAN only")
    tls, auth = connect()
    asyncio.run(sdk(args, tls, auth) if args.sdk else Wire(args.ip, tls, auth).run(args))
