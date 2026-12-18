from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SCOPE = ROOT / "TMessagesProj/src/main/java/com/exteragram/messenger/translator/core/TranslationScope.java"
TEST = Path(__file__).with_name("TranslationScopeTest.java")


def main():
    javac = shutil.which("javac")
    java = shutil.which("java")
    if javac is None or java is None:
        raise SystemExit("A JDK 17+ javac and java executable are required on PATH")
    with tempfile.TemporaryDirectory(prefix="exteragram-translation-scope-") as output:
        subprocess.run([javac, "--release", "17", "-d", output, str(SCOPE), str(TEST)], check=True)
        subprocess.run([java, "-cp", output, "com.exteragram.messenger.translator.core.TranslationScopeTest"], check=True)


if __name__ == "__main__":
    main()
