"""Compile extracted current production repeat and menu methods with deterministic doubles.

Run with Java 23 on PATH: python tests/repeat-without-attribution/run.py
All generated Java/classes live in a temporary directory. No production file is written.
"""
from pathlib import Path
import hashlib
import os
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CHAT = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java"
ROW = ROOT / "TMessagesProj/src/main/java/com/exteragram/messenger/components/ActionRow.java"
snapshots = {p: p.read_bytes() for p in (CHAT, ROW)}
source, row_source = (snapshots[p].decode("utf-8") for p in (CHAT, ROW))


def block(text, signature):
    if text.count(signature) != 1:
        raise AssertionError(f"Expected one exact extraction target: {signature}")
    start = text.index(signature)
    body = text.index("{", start)
    depth, end = 1, body + 1
    while depth:
        depth += (text[end] == "{") - (text[end] == "}")
        end += 1
    return text[start:end]


signatures = (
    "private ArrayList<MessageObject> getMessagesForRepeatWithoutAttribution(",
    "private boolean canRepeatWithoutAttribution(",
    "private void processRepeatWithoutAttribution()",
    "private void forwardMessages(ArrayList<MessageObject> arrayList, boolean fromMyName, boolean hideCaption, boolean notify, int scheduleDate, long payStars)",
    "private void forwardMessages(ArrayList<MessageObject> arrayList, boolean fromMyName, boolean hideCaption, boolean notify, int scheduleDate, long id, long payStars)",
    "private void forwardMessages(ArrayList<MessageObject> arrayList, boolean fromMyName, boolean hideCaption, boolean notify, int scheduleDate, long id, long payStars, MessageObject thread, boolean preserveComposer)",
)
methods = chr(10).join(block(source, s) for s in signatures)
state = [line for line in source.splitlines() if line.startswith("    private ") and ("final HashMap<String, Long> repeatWithoutAttribution" in line or "long repeatWithoutAttributionGeneration;" in line)]
assert len(state) == 3, "Extract the actual two operation maps and generation field"
menu = chr(10).join(block(source, s) for s in (
    "if (canRepeatWithoutAttribution(getMessagesForRepeatWithoutAttribution(selectedObject, selectedObjectGroup)))",
    "if (ExteraConfig.getShowRepeatMessageButton())",
))
row_methods = chr(10).join(block(row_source, s) for s in (
    "public void updateItems(List<ActionItem> items, Theme.ResourcesProvider resourcesProvider)",
    "public boolean isItemPresent(@DrawableRes int iconResId)",
    "public boolean isItemPresent(ActionItem item)",
))
row_item = block(row_source, "public static class ActionItem")
dedup = block(source, "if (actionRow != null && actionRow.isItemPresent(icons.get(i)))")
dispatch = block(source, "case OPTION_REPEAT_WITHOUT_ATTRIBUTION:")
assert "processRepeatMessage(false);" in block(source[:source.index("case OPTION_REPEAT_WITHOUT_ATTRIBUTION:")], "case OPTION_REPEAT:")
constants = []
for name in ("OPTION_REPEAT", "OPTION_REPEAT_WITHOUT_ATTRIBUTION"):
    match = re.search(r"private final static int " + name + r" = ([0-9]+);", source)
    assert match, name
    constants.append(f"static final int {name} = {match.group(1)};")
assert constants[0].split(" = ")[1] != constants[1].split(" = ")[1], "Old/new menu option IDs must be distinct"

template = (Path(__file__).parent / "RepeatWithoutAttributionTest.java.in").read_text(encoding="utf-8")
replacements = {
    "/* PRODUCTION_METHODS */": methods,
    "/* PRODUCTION_STATE */": chr(10).join(state),
    "/* PRODUCTION_MENU */": menu,
    "/* PRODUCTION_ROW_METHODS */": row_methods,
    "/* PRODUCTION_ROW_ITEM */": row_item,
    "/* PRODUCTION_DEDUP */": dedup,
    "/* PRODUCTION_DISPATCH */": dispatch,
    "/* PRODUCTION_OPTIONS */": chr(10).join(constants),
}
for marker, value in replacements.items():
    assert template.count(marker) == 1, marker
    template = template.replace(marker, value)
assert "/* PRODUCTION_" not in template
java_home = os.environ.get("JAVA_HOME")
executables = {}
for executable in ("javac", "java"):
    candidate = Path(java_home) / "bin" / (executable + (".exe" if os.name == "nt" else "")) if java_home else None
    resolved = str(candidate) if candidate and candidate.is_file() else shutil.which(executable)
    if not resolved:
        raise SystemExit(f"{executable} is required via JAVA_HOME or PATH")
    executables[executable] = resolved
subprocess.run([executables["javac"], "-version"], check=True)
subprocess.run([executables["java"], "-version"], check=True)
for path, data in snapshots.items():
    print(f"SOURCE SHA256 {path.relative_to(ROOT)} {hashlib.sha256(data).hexdigest()}", flush=True)
print("Extracted: 6 ChatActivity methods, 3 state declarations, 2 menu blocks, dispatch, 3 ActionRow methods and ActionItem", flush=True)
try:
    with tempfile.TemporaryDirectory(prefix="exteragram-repeat-test-") as directory:
        java = Path(directory) / "RepeatWithoutAttributionTest.java"
        java.write_text(template, encoding="utf-8")
        subprocess.run([executables["javac"], "--release", "17", "-encoding", "UTF-8", "-d", directory, str(java)], check=True)
        subprocess.run([executables["java"], "-cp", directory, "com.exteragram.messenger.translator.RepeatWithoutAttributionTest"], check=True)
finally:
    assert all(path.read_bytes() == data for path, data in snapshots.items()), "Production source changed during this run"
    print("Production source integrity: unchanged (ChatActivity + ActionRow)", flush=True)
