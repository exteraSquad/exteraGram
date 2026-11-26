#!/usr/bin/env python3

import hashlib
import json
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path


ARCHIVE = "analyzer.zip"
LIBRARY = "libextera_analyzer.so"
TEXTS = "texts.json"
RELEASE = "analyzer.release"
MACHINES = {"arm64-v8a": (183, 2), "armeabi-v7a": (40, 1)}


def log(message):
    print(f"[Plugin-Analyzer]: {message}", flush=True)


def validate(path, abis):
    with zipfile.ZipFile(path) as archive:
        names = [entry.filename for entry in archive.infolist() if not entry.is_dir()]
        allowed = {f"{abi}/{LIBRARY}" for abi in MACHINES} | {TEXTS}
        if not names or set(names) - allowed or len(names) != len(set(names)) or archive.testzip() is not None:
            raise ValueError(f"analyzer archive must contain only <abi>/{LIBRARY} and {TEXTS}")
        if TEXTS in names:
            texts = json.loads(archive.read(TEXTS).decode("utf-8"))
            if not isinstance(texts.get("statements"), dict) or not isinstance(texts.get("locales"), list):
                raise ValueError(f"malformed {TEXTS}")
        for abi in abis:
            if f"{abi}/{LIBRARY}" not in names:
                raise ValueError(f"analyzer archive has no {abi} library")
        for name in names:
            if name == TEXTS:
                continue
            machine, bits = MACHINES[name.split("/")[0]]
            with archive.open(name) as library:
                header = library.read(20)
            if (len(header) != 20 or header[:4] != b"\x7fELF" or header[4] != bits
                    or header[5] != 1 or int.from_bytes(header[16:18], "little") != 3
                    or int.from_bytes(header[18:20], "little") != machine):
                raise ValueError(f"wrong architecture for {name}")


def read_release_number(path):
    if not path.is_file():
        return None
    text = path.read_text(encoding="ascii").strip()
    if not text.isdecimal() or not 0 < int(text) <= 2**63 - 1:
        raise ValueError("invalid analyzer release number")
    return int(text)


def install_staged_dir(staging_dir, target_dir):
    target_dir.parent.mkdir(parents=True, exist_ok=True)
    if target_dir.exists():
        shutil.rmtree(target_dir.absolute())
    shutil.move(str(staging_dir), target_dir)


def unpack(archive_path, libs_dir, assets_dir, abis, release):
    with tempfile.TemporaryDirectory(prefix="analyzer-unpack-") as temporary:
        libs = Path(temporary) / "jniLibs"
        assets = Path(temporary) / "assets"
        build = hashlib.sha256()
        with zipfile.ZipFile(archive_path) as archive:
            for abi in abis:
                data = archive.read(f"{abi}/{LIBRARY}")
                (libs / abi).mkdir(parents=True)
                (libs / abi / LIBRARY).write_bytes(data)
                build.update(abi.encode() + b"\0" + hashlib.sha256(data).digest())
            texts = archive.read(TEXTS) if TEXTS in archive.namelist() else None
        (assets / "plugin_analyzer").mkdir(parents=True)
        (assets / "plugin_analyzer" / "build_id").write_text(build.hexdigest()[:16], encoding="utf-8")
        if texts is not None:
            (assets / "plugin_analyzer" / TEXTS).write_bytes(texts)
        if release is not None:
            (assets / "plugin_analyzer" / "release").write_text(str(release), encoding="ascii")
        install_staged_dir(libs, libs_dir)
        install_staged_dir(assets, assets_dir)


def main():
    if len(sys.argv) != 5:
        raise SystemExit("usage: bundle_analyzer.py <analyzer dir> <jniLibs dir> <assets dir> <ABI[,ABI...]>")
    source, libs_dir, assets_dir, abi_text = sys.argv[1:]
    abis = [abi for abi in dict.fromkeys(abi_text.split(",")) if abi in MACHINES]
    if not abis:
        raise SystemExit(f"[Plugin-Analyzer]: no analyzer for {abi_text}")
    archive = Path(source) / ARCHIVE
    validate(archive, abis)
    log(f"bundling local analyzer {archive}; do not distribute this build")
    unpack(archive, Path(libs_dir), Path(assets_dir), abis, read_release_number(Path(source) / RELEASE))


if __name__ == "__main__":
    main()
