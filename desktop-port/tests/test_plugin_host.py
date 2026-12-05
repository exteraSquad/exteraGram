import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from plugin_host import PluginHost  # noqa: E402
from plugin_api import HookResult, HookStrategy  # noqa: E402


class PluginHostTests(unittest.TestCase):
    def test_hook_result_keeps_android_sdk_keyword_contract(self):
        result = HookResult(strategy=HookStrategy.MODIFY, params={"text": "changed"})
        self.assertIsNone(result.request)
        self.assertEqual(result.params["text"], "changed")

    def test_android_style_attribute_params_and_metadata(self):
        with tempfile.TemporaryDirectory() as directory:
            Path(directory, "attrs.plugin").write_text(
                "__name__ = 'Attribute plugin'\n"
                "from base_plugin import BasePlugin, HookResult, HookStrategy\n"
                "class Attributes(BasePlugin):\n"
                " def on_plugin_load(self): self.add_on_send_message_hook()\n"
                " def on_send_message_hook(self, account, params):\n"
                "  params.text = params.text + ':' + params.chat_id\n"
                "  return HookResult(strategy=HookStrategy.MODIFY, params=params)\n",
                encoding="utf-8",
            )
            host = PluginHost(Path(directory))
            self.assertEqual(host.plugins[0][2].name, "Attribute plugin")
            result = host.handle({"id": 4, "event": "send_message",
                                  "params": {"chat_id": "42", "text": "hello"}})
            self.assertEqual(result["params"]["text"], "hello:42")
            host.close()

    def test_example_modifies_send_and_is_idempotent(self):
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "prefix.plugin").write_text(
                (ROOT / "examples" / "prefix_outgoing.plugin").read_text(encoding="utf-8"),
                encoding="utf-8",
            )
            host = PluginHost(Path(directory))
            first = host.handle({"id": 1, "event": "send_message", "account": 0,
                                 "params": {"chat_id": "42", "text": "Hello"}})
            second = host.handle({"id": 2, "event": "send_message", "account": 0,
                                  "params": first["params"]})
            self.assertEqual(first["params"]["text"], "[extera] Hello")
            self.assertEqual(second["params"]["text"], "[extera] Hello")
            host.close()

    def test_bad_plugin_does_not_break_other_plugins(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "broken.plugin").write_text("raise RuntimeError('broken')\n", encoding="utf-8")
            (root / "good.plugin").write_text(
                "from plugin_api import BasePlugin\n"
                "class Good(BasePlugin):\n"
                " def on_plugin_load(self): self.add_on_send_message_hook()\n"
                " def on_send_message_hook(self, account, params): return None\n",
                encoding="utf-8",
            )
            host = PluginHost(root)
            self.assertEqual(len(host.plugins), 1)
            self.assertEqual(len(host.errors), 1)
            self.assertEqual(host.handle({"id": 3, "event": "send_message",
                                          "params": {"text": "ok"}})["params"]["text"], "ok")
            host.close()

    def test_app_lifecycle_events_wrap_plugin_process(self):
        with tempfile.TemporaryDirectory() as directory:
            Path(directory, "lifecycle.plugin").write_text(
                "from base_plugin import AppEvent, BasePlugin, HookResult, HookStrategy\n"
                "class Lifecycle(BasePlugin):\n"
                " def __init__(self): super().__init__(); self.events = []\n"
                " def on_plugin_load(self): self.add_on_send_message_hook()\n"
                " def on_app_event(self, event): self.events.append(event)\n"
                " def on_send_message_hook(self, account, params):\n"
                "  return HookResult(strategy=HookStrategy.MODIFY, params={**params, 'text': f'{params.text}:{self.events[-1].value}'})\n",
                encoding="utf-8",
            )
            host = PluginHost(Path(directory))
            plugin = host.plugins[0][2]
            result = host.handle({"id": 10, "event": "send_message",
                                  "params": {"chat_id": "1", "text": "hello"}})
            self.assertEqual(result["params"]["text"], "hello:start")
            host.close()
            self.assertEqual([event.value for event in plugin.events], ["start", "stop"])

    def test_cancel_hook_blocks_send(self):
        with tempfile.TemporaryDirectory() as directory:
            Path(directory, "cancel.plugin").write_text(
                "from base_plugin import BasePlugin, HookResult, HookStrategy\n"
                "class Cancel(BasePlugin):\n"
                " def on_plugin_load(self): self.add_on_send_message_hook()\n"
                " def on_send_message_hook(self, account, params):\n"
                "  return HookResult(strategy=HookStrategy.CANCEL)\n",
                encoding="utf-8",
            )
            host = PluginHost(Path(directory))
            result = host.handle({"id": 8, "event": "send_message",
                                  "params": {"chat_id": "1", "text": "blocked"}})
            self.assertTrue(result["cancelled"])
            host.close()

    def test_json_lines_process_protocol(self):
        with tempfile.TemporaryDirectory() as directory:
            plugin = ROOT / "examples" / "prefix_outgoing.plugin"
            plugin_source = plugin.read_text(encoding="utf-8") + "\nprint('plugin diagnostic output')\n"
            Path(directory, plugin.name).write_text(plugin_source, encoding="utf-8")
            requests = [
                {"id": 7, "event": "send_message", "params": {"chat_id": "1", "text": "hi"}},
                {"id": 9, "event": "send_message", "params": {"chat_id": "1", "text": "again"}},
            ]
            process = subprocess.run(
                [sys.executable, str(ROOT / "plugin_host.py"), directory],
                input="".join(json.dumps(request) + "\n" for request in requests),
                text=True, capture_output=True, check=True,
            )
            results = [json.loads(line) for line in process.stdout.splitlines()]
            self.assertEqual([result["id"] for result in results], [7, 9])
            self.assertIn("plugin diagnostic output", process.stderr)
            self.assertEqual(results[0]["params"]["text"], "[extera] hi")
            self.assertEqual(results[1]["params"]["text"], "[extera] again")


if __name__ == "__main__":
    unittest.main()
