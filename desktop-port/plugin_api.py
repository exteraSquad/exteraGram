"""Small, platform-neutral subset of exteraGram's Python plugin API for Desktop.

Desktop plugins run in a separate host process. This module deliberately does not expose Android,
Java reflection, Xposed hooks, raw Telegram sessions, or filesystem APIs beyond normal Python.
"""
from __future__ import annotations

from dataclasses import dataclass
from enum import Enum
import logging
from typing import Any


class HookStrategy(str, Enum):
    DEFAULT = "default"
    MODIFY = "modify"
    CANCEL = "cancel"


class AppEvent(str, Enum):
    START = "start"
    STOP = "stop"
    PAUSE = "pause"
    RESUME = "resume"


class HookParams(dict[str, Any]):
    """A JSON-backed message parameter object with both dict and attribute access."""

    def __getattr__(self, key: str) -> Any:
        try:
            return self[key]
        except KeyError as error:
            raise AttributeError(key) from error

    def __setattr__(self, key: str, value: Any) -> None:
        self[key] = value


@dataclass
class HookResult:
    # Keep the Android SDK field order so code using keyword params remains source-compatible.
    strategy: HookStrategy = HookStrategy.DEFAULT
    request: Any = None
    response: Any = None
    update: Any = None
    updates: Any = None
    error: Any = None
    params: Any = None


class BasePlugin:
    """Base class for the Desktop-compatible outgoing-message hook subset.

    Implement ``on_send_message_hook(account, params)`` and call
    ``add_on_send_message_hook`` from ``on_plugin_load``. ``params`` is a JSON-compatible dict
    containing ``chat_id`` and ``text``. To modify it, return
    ``HookResult(strategy=HookStrategy.MODIFY, params=params)``.
    """

    id = ""
    name = ""
    description = ""
    author = ""
    version = "0.0.0"
    enabled = True
    initialized = False

    def __init__(self) -> None:
        self._send_message_priority: int | None = None

    def log(self, message: Any) -> None:
        logging.info("plugin %s: %s", self.id or type(self).__name__, message)

    def create_settings(self) -> list[Any]:
        return []

    def on_plugin_load(self) -> None:
        self.initialized = True

    def on_plugin_unload(self) -> None:
        self.initialized = False

    def on_app_event(self, event_type: AppEvent) -> None:
        pass

    def add_on_send_message_hook(self, priority: int = 0) -> None:
        self._send_message_priority = int(priority)

    def on_send_message_hook(self, account: int, params: dict[str, Any]) -> HookResult:
        return HookResult()
