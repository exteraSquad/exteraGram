#!/usr/bin/env python3
"""Runtime debugging of a running exteraGram build over adb.

Talks to the plugin dev server (Plugins -> Developer Mode) and lets you evaluate Python
inside the app, trace Java methods and field writes, and drive the screen.

    extera_debug.py ping
    extera_debug.py eval 'fragment().getClass().getName()'
    extera_debug.py hook org.telegram.ui.ChatActivity.updateBottomOverlay --stack 8
    extera_debug.py watch org.telegram.ui.ChatActivity.pinnedMessageView --stack 8
    extera_debug.py tap --text Settings
    extera_debug.py events --wait 15
    extera_debug.py unhook all
"""

from __future__ import annotations

import argparse
import hashlib
import hmac
import http.client
import importlib.util
import json
import os
import re
import shlex
import socket
import struct
import subprocess
import sys
import tempfile
import time
from pathlib import Path

_CONSOLE = Path(__file__).resolve().parents[1] / "plugins-pysdk" / "src" / "extera_utils" / "debug_console.py"
_spec = importlib.util.spec_from_file_location("extera_debug_console", _CONSOLE)
console = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(console)

SOCKET_NAME = "exteragram_devserver"
DebugError = console.ConsoleError


def adb(serial: str | None, *args: str, binary: bool = False):
    command = ["adb"]
    if serial:
        command += ["-s", serial]
    try:
        result = subprocess.run(command + list(args), capture_output=True)
    except FileNotFoundError:
        raise DebugError("adb is not on PATH")
    if result.returncode != 0:
        message = (result.stderr or result.stdout).decode("utf-8", "replace").strip()
        raise DebugError(f"adb {' '.join(args)} failed: {message}")
    return result.stdout if binary else result.stdout.decode("utf-8", "replace").strip()


def request(serial: str | None, payload: dict, timeout: float) -> dict:
    port = adb(serial, "forward", "tcp:0", f"localabstract:{SOCKET_NAME}")
    try:
        with socket.create_connection(("127.0.0.1", int(port)), timeout=5) as client:
            client.settimeout(timeout)
            client.sendall(json.dumps({"#": 1, **payload}).encode())
            buffer = b""
            while True:
                try:
                    chunk = client.recv(65536)
                except socket.timeout:
                    raise DebugError(f"no answer in {timeout:.0f}s")
                except ConnectionError:
                    chunk = b""
                if not chunk:
                    raise DebugError(
                        "the dev server closed the connection. Is the app running with "
                        "Plugins -> Developer Mode enabled (full flavor, safe mode off)?"
                    )
                buffer += chunk
                try:
                    return json.loads(buffer.decode("utf-8"))
                except (json.JSONDecodeError, UnicodeDecodeError):
                    continue
    finally:
        try:
            adb(serial, "forward", "--remove", f"tcp:{port}")
        except DebugError:
            pass


def evaluate(serial: str | None, code: str, thread: str = "ui", timeout: float = 20, depth: int = 0) -> dict:
    payload = {"@": "debug_eval", "code": code, "thread": thread, "timeout": timeout, "depth": depth}
    response = request(serial, payload, timeout + 10)
    if response.get("error"):
        raise DebugError(response["error"])
    return response


def read_code(args: argparse.Namespace) -> str:
    if args.file:
        with open(args.file, encoding="utf-8") as source:
            return source.read()
    if args.code in (None, "-"):
        return sys.stdin.read()
    return args.code


def run_tap(args: argparse.Namespace) -> int:
    x, y, listing = console.resolve_tap(args, lambda code: evaluate(args.serial, code))
    sys.stdout.write(listing)
    if args.long:
        adb(args.serial, "shell", "input", "swipe", str(x), str(y), str(x), str(y), "700")
    else:
        adb(args.serial, "shell", "input", "tap", str(x), str(y))
    print(f"tapped {x},{y}")
    return 0


def run_screenshot(args: argparse.Namespace) -> int:
    path = args.path
    if not path:
        directory = os.path.join(tempfile.gettempdir(), "extera_debug")
        os.makedirs(directory, exist_ok=True)
        path = os.path.join(directory, time.strftime("screen-%H%M%S.png"))
    data = adb(args.serial, "exec-out", "screencap", "-p", binary=True)
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise DebugError("screencap did not return a PNG; is the screen on and unlocked?")
    with open(path, "wb") as target:
        target.write(data)
    width, height = struct.unpack(">II", data[16:24])
    print(f"{os.path.abspath(path)} ({width}x{height}); tap coordinates are pixels of this image")
    return 0


def run_logs(args: argparse.Namespace) -> int:
    pid = evaluate(args.serial, 'jclass("android.os.Process").myPid()', thread="server")["value"]
    start = float(adb(args.serial, "shell", "date", "+%s")) - args.since
    raw = adb(args.serial, "logcat", "-d", "-v", "epoch", "--pid", str(pid), "-T", f"{start:.3f}")
    lines = console.filter_logs(raw, args.grep, args.level, args.all, args.lines)
    for line in lines:
        print(line)
    if not lines:
        print("no matching log lines", file=sys.stderr)
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = console.build_parser(prog="extera_debug.py", description=__doc__)
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"), help="adb device serial")
    parser.add_argument("--in-app", action="store_true", help="run the command inside the app, the way its own terminal does")
    parser.add_argument("--remote", action="store_true", help="send the command through the bot chat to an app with an open remote session; no adb")
    parser.add_argument("--remote-timeout", type=float, help="seconds to wait for the app's answer with --remote")
    return parser


def in_app_argv(args: argparse.Namespace, argv: list) -> list:
    index = 0
    while index < len(argv):
        if argv[index] in ("-s", "--serial", "--remote-timeout"):
            index += 2
        elif argv[index] in ("--in-app", "--remote") or argv[index].startswith(("--serial=", "--remote-timeout=")):
            index += 1
        else:
            break
    if args.command == "eval":
        return ["eval", "--thread", args.thread, "--timeout", str(args.timeout), "--depth", str(args.depth), "--", read_code(args)]
    return argv[index:]


def run_in_app(args: argparse.Namespace, argv: list) -> int:
    response = request(args.serial, {"@": "debug_run", "argv": in_app_argv(args, argv)}, 300)
    if "code" not in response:
        raise DebugError(response.get("error") or "the installed build has no in-app console")
    sys.stdout.write(response.get("output") or "")
    if response.get("error"):
        print(f"error: {response['error']}", file=sys.stderr)
    return int(response["code"])


def remote_settings():
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import send_build

    try:
        settings = send_build.load_settings()
        properties = (send_build.ROOT / "local.properties").read_text(encoding="utf-8")
    except (OSError, ValueError) as e:
        raise DebugError(str(e))
    pairing = None
    for line in properties.splitlines():
        key, _, value = line.partition("=")
        if key.strip() == "debug.remote":
            pairing = re.fullmatch(r"(\d+):([0-9a-f]{64})", value.strip())
    if not pairing:
        raise DebugError(
            "local.properties has no debug.remote=<pairing key>; copy the key in the app: "
            "terminal menu -> Copy Pairing Key"
        )
    return send_build, settings, int(pairing[1]), bytes.fromhex(pairing[2])


def remote_text(args: argparse.Namespace, argv: list) -> str:
    if args.command == "eval":
        return f"eval --thread {args.thread} --timeout {args.timeout} --depth {args.depth}\n{read_code(args).strip()}"
    if args.command == "screenshot":
        return "screenshot"
    parts = in_app_argv(args, argv)
    if any("\n" in part for part in parts):
        raise DebugError("an argument with a line break cannot be sent remotely")
    return shlex.join(parts)


def run_remote(args: argparse.Namespace, argv: list) -> int:
    send_build, settings, chat, key = remote_settings()

    def api(method: str, params: dict, timeout: float = 15):
        try:
            return send_build.bot_api(settings, method, params, timeout=timeout)
        except (OSError, ValueError, http.client.HTTPException) as e:
            raise DebugError(f"Bot API {method}: {e}")

    def download(document: dict) -> bytes:
        path = api("getFile", {"file_id": document["file_id"]}).get("file_path") or ""
        if not path.startswith("/"):
            raise DebugError("the reply file is not on the local Bot API server")
        result = subprocess.run(["docker", "exec", send_build.CONTAINER, "cat", path], capture_output=True)
        if result.returncode != 0:
            raise DebugError(f"could not read the reply file: {result.stderr.decode('utf-8', 'replace').strip()}")
        return result.stdout

    text = remote_text(args, argv)
    counter = int(time.time() * 1000)
    signature = hmac.new(key, f"{counter}\n{text}".encode("utf-8"), hashlib.sha256).hexdigest()[:32]
    message = f"{text}\n#{counter} {signature}"
    if len(message) > 4096:
        raise DebugError("the command is longer than a Telegram message (4096 characters)")

    wait_total = args.remote_timeout
    if wait_total is None:
        wait_total = {"eval": getattr(args, "timeout", 0), "events": getattr(args, "wait", 0)}.get(args.command, 60) + 60
    allowed = json.dumps(["message"])
    pending = api("getUpdates", {"timeout": 0, "allowed_updates": allowed})
    offset = pending[-1]["update_id"] + 1 if pending else None
    sent = api("sendMessage", {"chat_id": chat, "text": message})

    deadline = time.time() + wait_total
    head = None
    files = []
    expected_files = 0
    while head is None or len(files) < expected_files:
        remaining = deadline - time.time()
        if remaining <= 0 and head is not None:
            sys.stdout.write((head.get("text") or head.get("caption") or "") + "\n")
            raise DebugError(f"the app answered, but {expected_files - len(files)} of its files did not arrive in {wait_total:.0f}s")
        if remaining <= 0:
            raise DebugError(
                f"no answer in {wait_total:.0f}s. Is the app on screen with a remote session open "
                "(terminal menu -> Remote Session)?"
            )
        wait = int(min(25, max(1, remaining)))
        params = {"timeout": wait, "allowed_updates": allowed}
        if offset is not None:
            params["offset"] = offset
        for update in api("getUpdates", params, timeout=wait + 15):
            offset = update["update_id"] + 1
            reply = update.get("message") or {}
            if reply.get("chat", {}).get("id") != chat or reply.get("from", {}).get("id") != chat:
                continue
            if (reply.get("reply_to_message") or {}).get("message_id") != sent["message_id"]:
                continue
            document = reply.get("document")
            if document and not (reply.get("caption") or "").strip():
                files.append(document)
                continue
            head = reply
            counted = re.search(r"(?:^|\n)\+(\d+) files$", reply.get("text") or reply.get("caption") or "")
            expected_files = int(counted[1]) if counted else 0
    api("getUpdates", {"offset": offset, "timeout": 0, "allowed_updates": allowed})

    body = head.get("text") or head.get("caption") or ""
    body = re.sub(r"(?:^|\n)\+\d+ files$", "", body)
    if body.startswith("✗ rejected: "):
        print(f"error: the app {body[2:]}", file=sys.stderr)
        return 3
    code = 0
    failed = re.match(r"✗ exit (\d+)\n?", body)
    if failed:
        code = int(failed[1])
        body = body[failed.end():]
    if head.get("document"):
        body = download(head["document"]).decode("utf-8", "replace")

    if args.command == "screenshot" and files and code == 0:
        path = args.path
        if not path:
            directory = os.path.join(tempfile.gettempdir(), "extera_debug")
            os.makedirs(directory, exist_ok=True)
            path = os.path.join(directory, time.strftime("screen-%H%M%S.png"))
        data = download(files[0])
        with open(path, "wb") as target:
            target.write(data)
        width, height = struct.unpack(">II", data[16:24])
        print(f"{os.path.abspath(path)} ({width}x{height}); tap coordinates are pixels of this image")
        return 0
    sys.stdout.write(body if body.endswith("\n") else body + "\n")
    return code


def run_local(args: argparse.Namespace) -> int | None:
    if args.command == "screenshot":
        return run_screenshot(args)
    if args.command == "tap":
        return run_tap(args)
    if args.command == "find":
        views = console.find_views(lambda code: evaluate(args.serial, code), args.text, args.view)
        sys.stdout.write(console.format_views(views))
        if not views:
            print("no visible view matches", file=sys.stderr)
        return 0
    if args.command == "swipe":
        adb(args.serial, "shell", "input", "swipe", str(args.x1), str(args.y1), str(args.x2), str(args.y2), str(args.ms))
        return 0
    if args.command == "text":
        adb(args.serial, "shell", "input", "text", args.value.replace(" ", "%s"))
        return 0
    if args.command == "back":
        adb(args.serial, "shell", "input", "keyevent", "KEYCODE_BACK")
        return 0
    if args.command == "logs":
        return run_logs(args)
    return None


def main() -> int:
    try:
        args = build_parser().parse_args()
    except console.ConsoleExit as e:
        sys.stdout.write(str(e))
        return 0
    except DebugError as e:
        print(e, file=sys.stderr)
        return 2
    try:
        if args.remote:
            return run_remote(args, sys.argv[1:])
        if args.in_app:
            return run_in_app(args, sys.argv[1:])
        handled = run_local(args)
        if handled is not None:
            return handled
        if args.command == "eval":
            args.code, args.file = read_code(args), None
        payload, timeout = console.build_payload(args)
        response = request(args.serial, payload, timeout)
    except DebugError as e:
        print(f"error: {e}", file=sys.stderr)
        return 2

    text, error, code = console.render(response)
    sys.stdout.write(text)
    if error:
        print(f"error: {error}", file=sys.stderr)
    return code


if __name__ == "__main__":
    sys.exit(main())
