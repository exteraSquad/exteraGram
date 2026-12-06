"""JSON-lines host for a small, cross-platform subset of exteraGram plugins.

Run with ``python3 desktop-port/plugin_host.py PLUGIN_DIRECTORY``. The process reads one request
per line from stdin and writes one response per line to stdout. Plugin code is arbitrary Python;
loading a plugin grants it the same OS-user permissions as this process.
"""
from __future__ import annotations

import contextlib
import importlib.machinery
import importlib.util
import json
import logging
import sys
import traceback
from pathlib import Path
from types import ModuleType
from typing import Any

from plugin_api import AppEvent, BasePlugin, HookParams, HookResult, HookStrategy

logging.basicConfig(stream=sys.stderr, level=logging.INFO, format="%(levelname)s: %(message)s")


class PluginHost:
    def __init__(self, directory: Path) -> None:
        self.directory = directory.expanduser().resolve()
        if str(self.directory) not in sys.path:
            sys.path.insert(0, str(self.directory))
        self.plugins: list[tuple[int, str, BasePlugin]] = []
        self.errors: list[dict[str, str]] = []
        self._load_plugins()

    def _load_file(self, path: Path) -> ModuleType:
        module_name = f"exteragram_desktop_plugin_{path.stem}"
        loader = importlib.machinery.SourceFileLoader(module_name, str(path))
        spec = importlib.util.spec_from_loader(module_name, loader)
        if spec is None:
            raise ImportError(f"cannot load {path.name}")
        module = importlib.util.module_from_spec(spec)
        # Match the Android plugin convention: metadata may be declared at module scope.
        sys.modules[module_name] = module
        with contextlib.redirect_stdout(sys.stderr):
            spec.loader.exec_module(module)
        return module

    def _load_plugins(self) -> None:
        if not self.directory.is_dir():
            return
        for path in sorted(self.directory.iterdir()):
            if path.suffix not in (".plugin", ".py") or not path.is_file():
                continue
            try:
                module = self._load_file(path)
                classes = [
                    value for value in vars(module).values()
                    if isinstance(value, type) and issubclass(value, BasePlugin)
                    and value is not BasePlugin and value.__module__ == module.__name__
                ]
                if len(classes) != 1:
                    raise ValueError("plugin must define exactly one BasePlugin subclass")
                plugin = classes[0]()
                plugin.id = str(getattr(plugin, "id", "") or getattr(module, "__id__", "") or path.stem)
                module_name = getattr(module, "__name__", "")
                metadata_name = module_name if module_name != f"exteragram_desktop_plugin_{path.stem}" else ""
                plugin.name = str(getattr(plugin, "name", "") or metadata_name or path.stem)
                if any(existing_id == plugin.id for _, existing_id, _ in self.plugins):
                    raise ValueError(f"duplicate plugin id: {plugin.id}")
                with contextlib.redirect_stdout(sys.stderr):
                    plugin.on_plugin_load()
                    plugin.on_app_event(AppEvent.START)
                if plugin._send_message_priority is not None:
                    self.plugins.append((plugin._send_message_priority, plugin.id, plugin))
            except Exception as error:  # Keep one broken plugin from disabling the rest.
                logging.error("Could not load %s: %s", path.name, error)
                self.errors.append({"file": path.name, "error": str(error)})
        self.plugins.sort(key=lambda item: (-item[0], item[1]))

    def handle(self, request: dict[str, Any]) -> dict[str, Any]:
        request_id = request.get("id")
        event = request.get("event")
        if event == "list_plugins":
            return {
                "id": request_id,
                "plugins": [
                    {"id": plugin.id, "name": plugin.name, "version": plugin.version}
                    for _, _, plugin in self.plugins
                ],
                "errors": self.errors,
            }
        if event != "send_message":
            return {"id": request_id, "error": "unsupported event"}

        account = request.get("account", 0)
        params = request.get("params")
        if not isinstance(params, dict) or not isinstance(params.get("text"), str):
            return {"id": request_id, "error": "send_message requires params.text"}
        current = HookParams(params)
        for _, plugin_id, plugin in self.plugins:
            try:
                with contextlib.redirect_stdout(sys.stderr):
                    result = plugin.on_send_message_hook(account, current)
                if result is None:
                    continue
                if not isinstance(result, HookResult):
                    raise TypeError("hook must return HookResult or None")
                if result.strategy == HookStrategy.CANCEL:
                    return {"id": request_id, "cancelled": True, "plugin": plugin_id}
                if result.strategy == HookStrategy.MODIFY:
                    if not isinstance(result.params, dict) or not isinstance(result.params.get("text"), str):
                        raise ValueError("MODIFY result must contain a string params.text")
                    current = HookParams(result.params)
            except Exception as error:
                logging.error("Plugin %s failed: %s\n%s", plugin_id, error, traceback.format_exc())
        return {"id": request_id, "params": current}

    def close(self) -> None:
        for _, _, plugin in reversed(self.plugins):
            try:
                with contextlib.redirect_stdout(sys.stderr):
                    plugin.on_app_event(AppEvent.STOP)
                    plugin.on_plugin_unload()
            except Exception:
                logging.exception("Plugin unload failed: %s", plugin.id)


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: plugin_host.py PLUGIN_DIRECTORY", file=sys.stderr)
        return 2
    host = PluginHost(Path(sys.argv[1]))
    try:
        for line in sys.stdin:
            try:
                request = json.loads(line)
                if not isinstance(request, dict):
                    raise ValueError("request must be a JSON object")
                response = host.handle(request)
            except Exception as error:
                response = {"id": None, "error": str(error)}
            print(json.dumps(response, ensure_ascii=False, separators=(",", ":")), flush=True)
    finally:
        host.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
