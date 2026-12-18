"""Compile actual TranslateController request/guard methods against deterministic doubles.
Run: python tests/auto-translation/run.py (JDK 17+).
No Android application build or live HTTP request is performed.
"""
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
source = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/TranslateController.java").read_text(encoding="utf-8")

def block(signature, source=source):
    start = source.index(signature)
    end = source.index("{", start) + 1
    depth = 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]

start = source.index("    private static final int AUTO_MESSAGE")
end = source.index("    private void pushToSummarize(", start)
methods = source[start:end] + "\n".join(block(signature) for signature in (
    "    private void pushToSummarize(",
    "    private static class PendingTranslation {",
    "    private void pushToTranslate(",
    "    private static class PendingPollTranslation {",
    "    private void pushPollToTranslate(",
    "    private ArrayList<TLRPC.TL_textWithEntities> collectPollSources(",
    "    private void applyPollTranslations(",
    "    private static class PendingRichTranslation {",
    "    private void pushRichMessageToTranslate(",
    "    public void invalidateTranslation(",
    "    public void clearMessageTranslationState(",
    "    public void cancelAllTranslations()",
    "    public void cancelTranslations(long dialogId)",
    "    public void cleanup()",
))
inline_source = (ROOT / "TMessagesProj/src/main/java/com/exteragram/messenger/translator/InlineTranslationController.java").read_text(encoding="utf-8")
payload_guard = block("    public static boolean canCopyTranslationPayload(", inline_source)
helper = '''package com.exteragram.messenger.translator;
import org.telegram.messenger.AutoTranslationTest.MessageObject;
import org.telegram.messenger.AutoTranslationTest.TLRPC;
import org.telegram.messenger.AutoTranslationTest.TextUtils;
import java.util.Objects;
public class InlineTranslationController {
    public static String sourceVersion(MessageObject message) { return message == null ? null : message.version(); }
    public static String originalPayloadVersion(MessageObject message) { return message == null ? null : message.originalVersion(); }
    /* PRODUCTION_PAYLOAD_GUARD */
    private static String encoded(TLRPC.TL_textWithEntities value) { return value.text + ":" + value.entities; }
    public static InlineTranslationController getInstance(int account) { return new InlineTranslationController(); }
    public void cleanup() {}
}
'''
template = (HERE / "AutoTranslationTest.java.in").read_text(encoding="utf-8")
with tempfile.TemporaryDirectory(prefix="compile-", dir=HERE) as directory:
    work = Path(directory)
    java = work / "AutoTranslationTest.java"
    java.write_text(template.replace("/* PRODUCTION_METHODS */", methods), encoding="utf-8")
    stub = work / "InlineTranslationController.java"
    stub.write_text(helper.replace("/* PRODUCTION_PAYLOAD_GUARD */", payload_guard), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(work), str(java), str(stub)], check=True)
    subprocess.run(["java", "-cp", str(work), "org.telegram.messenger.AutoTranslationTest"], check=True)
