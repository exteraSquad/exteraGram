#!/usr/bin/env python3
"""Verify the pinned official release and prepare an arm64-only dependency."""

import argparse
import hashlib
import io
import json
from pathlib import Path
import shutil
import struct
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[2]
LOCK = json.loads((Path(__file__).with_name("xray-lock.json")).read_text())


def digest(path):
    result = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            result.update(chunk)
    return result.hexdigest()


def fetch_archive(directory, platform="android"):
    name = LOCK[platform + "_archive"]
    target = directory / name
    expected = LOCK[platform + "_sha256"]
    if target.exists() and digest(target) == expected:
        return target
    url = "https://github.com/{}/releases/download/{}/{}".format(
        LOCK["repository"], LOCK["version"], name)
    with tempfile.NamedTemporaryFile(dir=directory, delete=False) as temporary:
        temp = Path(temporary.name)
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "IceGram-Xray"})
            with urllib.request.urlopen(request, timeout=120) as source:
                shutil.copyfileobj(source, temporary)
            temporary.flush()
            if digest(temp) != expected:
                raise ValueError("Official libXray archive SHA-256 mismatch")
            temp.replace(target)
        finally:
            temp.unlink(missing_ok=True)
    return target


def verify_elf(data):
    if data[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<H", data, 18)[0] != 183:
        raise ValueError("libXray is not an arm64 little-endian ELF")
    offset = struct.unpack_from("<Q", data, 32)[0]
    entry_size, count = struct.unpack_from("<HH", data, 54)
    alignments = []
    for index in range(count):
        position = offset + index * entry_size
        if struct.unpack_from("<I", data, position)[0] == 1:
            alignment = struct.unpack_from("<Q", data, position + 48)[0]
            if alignment < 16384:
                raise ValueError("libXray LOAD segment is not 16-KiB-page aligned")
            alignments.append(alignment)
    if not alignments:
        raise ValueError("libXray has no ELF LOAD segments")
    return alignments


def prepare(directory):
    directory.mkdir(parents=True, exist_ok=True)
    archive = fetch_archive(directory)
    with zipfile.ZipFile(archive) as release:
        candidates = [name for name in release.namelist() if name.endswith("/libXray.aar")]
        if len(candidates) != 1:
            raise ValueError("Expected exactly one official AAR")
        original = release.read(candidates[0])
    output = directory / "libXray-arm64.aar"
    native = "jni/arm64-v8a/libgojni.so"
    with zipfile.ZipFile(io.BytesIO(original)) as source:
        alignments = verify_elf(source.read(native))
        with zipfile.ZipFile(io.BytesIO(source.read("classes.jar"))) as classes:
            if b"invoke" not in classes.read("libXray/LibXray.class"):
                raise ValueError("Missing expected official invoke API")
        with zipfile.ZipFile(output.with_suffix(".tmp"), "w", zipfile.ZIP_DEFLATED) as target:
            for item in source.infolist():
                if item.filename.startswith("jni/") and item.filename != native:
                    continue
                target.writestr(item, source.read(item.filename))
    output.with_suffix(".tmp").replace(output)
    report = {"version": LOCK["version"], "apiVersion": LOCK["api_version"],
              "archiveSha256": digest(archive), "aarSha256": digest(output),
              "aarBytes": output.stat().st_size, "abi": LOCK["abi"],
              "loadSegmentAlignment": alignments}
    (directory / "verification.json").write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps(report, indent=2))
    return output


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, default=ROOT / "build/icegram-xray")
    arguments = parser.parse_args()
    prepare(arguments.output_dir.resolve())
