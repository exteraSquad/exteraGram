"""Parse the changed Java sources with javac's Java 17 parser, without Android.

Run: python tests/java-syntax/run.py [optional Java source paths]
Requires a JDK 17+ java executable on PATH. No class files are generated.
This catches syntax errors only, not missing APIs, type errors or Android issues.
"""
from pathlib import Path
import shutil
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
JAVA_ROOT = ROOT / "TMessagesProj/src/main/java"
DEFAULT_SOURCES = (
    "org/telegram/ui/ChatActivity.java",
    "org/telegram/messenger/MessageObject.java",
    "org/telegram/ui/Cells/ChatMessageCell.java",
    "org/telegram/messenger/TranslateController.java",
    "com/exteragram/messenger/translator/TranslatorUtils.java",
    "com/exteragram/messenger/translator/InlineTranslationController.java",
    "com/exteragram/messenger/translator/InlineTranslationState.java",
    "com/exteragram/messenger/translator/core/TranslationScope.java",
)


def main():
    java = shutil.which("java")
    if java is None:
        raise SystemExit("A JDK 17+ java executable is required on PATH")
    sources = [Path(path).resolve() for path in sys.argv[1:]] if len(sys.argv) > 1 else [
        JAVA_ROOT / path for path in DEFAULT_SOURCES
    ]
    for path in sources:
        if not path.is_file():
            raise SystemExit(f"Java source does not exist: {path}")
    parser = Path(__file__).with_name("ParseJava.java")
    subprocess.run(
        [java, "--source", "17", str(parser), *(str(path) for path in sources)],
        check=True,
    )


if __name__ == "__main__":
    main()
