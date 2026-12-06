"""Import-compatibility entry point for simple exteraGram plugin sources.

This is not a full replacement for Android's ``base_plugin`` module. It intentionally exports only
the platform-neutral contract implemented by ``plugin_api``.
"""
from plugin_api import AppEvent, BasePlugin, HookParams, HookResult, HookStrategy

__all__ = ["AppEvent", "BasePlugin", "HookParams", "HookResult", "HookStrategy"]
