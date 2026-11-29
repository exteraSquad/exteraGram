#!/usr/bin/env python3
"""Preserve Xray licenses and audit Go module notices against embedded h1 sums."""

import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "TMessagesProj/src/main/assets/xray-licenses"
CACHE = ROOT / "build/icegram-xray-license-cache"
LICENSES = {
    "libXray-MIT.txt": "https://raw.githubusercontent.com/XTLS/libXray/v26.11.9/LICENSE",
    "Xray-core-MPL-2.0.txt": "https://raw.githubusercontent.com/XTLS/Xray-core/676eaf66f8f0/LICENSE",
    "Go-BSD.txt": "https://raw.githubusercontent.com/golang/go/go1.27.3/LICENSE",
    "gomobile-BSD.txt": "https://raw.githubusercontent.com/golang/mobile/197770444867/LICENSE",
}


def embedded_modules():
    with zipfile.ZipFile(ROOT / "build/icegram-xray/libXray-arm64.aar") as aar:
        data = aar.read("jni/arm64-v8a/libgojni.so")
    start = data.index(b"\xff Go buildinf:")
    if not data[start + 15] & 2:
        raise ValueError("Unexpected official Go build-info format")
    position = start + 32

    def read_string():
        nonlocal position
        length = 0
        shift = 0
        while True:
            item = data[position]
            position += 1
            length |= (item & 127) << shift
            if item < 128:
                break
            shift += 7
        value = data[position:position + length]
        position += length
        return value

    version = read_string().decode()
    text = read_string()[16:-16].decode()
    modules = []
    for line in text.splitlines():
        fields = line.split("\t")
        if fields[0] == "dep":
            modules.append({"module": fields[1], "version": fields[2], "h1": fields[3] if len(fields) > 3 else ""})
    return version, modules


def escaped(value):
    return "".join("!" + character.lower() if character.isupper() else character for character in value)


def module_notice(module):
    name, version = module["module"], module["version"]
    if name == "github.com/xtls/libxray" and not module["h1"]:
        return dict(module, file="libXray-MIT.txt")
    if not module["h1"].startswith("h1:"):
        raise ValueError("Unverifiable embedded module: " + name)
    filename = re.sub(r"[^A-Za-z0-9._-]", "_", name) + ".txt"
    cached = CACHE / (filename + ".zip")
    url = "https://proxy.golang.org/{}/@v/{}.zip".format(escaped(name), escaped(version))
    if not cached.exists():
        cached.write_bytes(urllib.request.urlopen(url, timeout=90).read())
    with zipfile.ZipFile(cached) as archive:
        names = sorted(entry.filename for entry in archive.infolist() if not entry.is_dir())
        total = hashlib.sha256()
        notices = []
        for path in names:
            content = archive.read(path)
            total.update((hashlib.sha256(content).hexdigest() + "  " + path + "\n").encode())
            basename = path.rsplit("/", 1)[-1].lower()
            if any(basename == prefix or basename.startswith(prefix + ".")
                   for prefix in ("license", "licence", "copying", "notice", "authors", "patents")):
                notices.append((path, content))
        actual = "h1:" + base64.b64encode(total.digest()).decode()
        if actual != module["h1"]:
            raise ValueError("Go module h1 mismatch: " + name)
        if not notices:
            raise ValueError("Missing upstream license notice: " + name)
    content = (name + " " + version + "\n" + module["h1"] + "\n\n").encode()
    for path, notice in notices:
        content += ("===== " + path + " =====\n").encode() + notice + b"\n\n"
    target = ASSETS / "third-party" / filename
    target.write_bytes(content)
    return dict(module, file="third-party/" + filename, source=url)


def generate():
    ASSETS.mkdir(parents=True, exist_ok=True)
    (ASSETS / "third-party").mkdir(exist_ok=True)
    CACHE.mkdir(parents=True, exist_ok=True)
    for name, url in LICENSES.items():
        (ASSETS / name).write_bytes(urllib.request.urlopen(url, timeout=45).read())
    version, modules = embedded_modules()
    with ThreadPoolExecutor(max_workers=4) as executor:
        notices = list(executor.map(module_notice, modules))
    notice = """Xray support in IceGram

Thanks to the XTLS contributors for Xray-core (MPL-2.0) and libXray (MIT),
and the Go authors for the runtime and generated gomobile bindings (BSD).
No affiliation, endorsement, default subscriptions or bundled proxy servers.

Official libXray release: v26.11.9, invoke API 3.
Xray-core commit: 676eaf66f8f0.
Go runtime: go1.27.3. golang.org/x/mobile commit: 197770444867.
The unmodified native core is obtained from the official XTLS/libXray release;
only non-arm64 AAR entries are removed. No upstream native code was changed.

Official corresponding source:
https://github.com/XTLS/libXray/tree/v26.11.9
https://github.com/XTLS/Xray-core/tree/676eaf66f8f0
https://github.com/golang/go/tree/go1.27.3
https://github.com/golang/mobile/tree/197770444867

Full primary license texts are in this directory. third-party/ preserves
license, copyright, author and notice files from all embedded versioned Go
modules; each module archive was verified against its embedded Go h1 sum.
audit.json records exact modules, versions, checksums and notice files.
Android/Keystore/device behavior is not established by this license audit.
"""
    (ASSETS / "NOTICE.txt").write_text(notice)
    files = {str(path.relative_to(ASSETS)): hashlib.sha256(path.read_bytes()).hexdigest()
             for path in sorted(ASSETS.rglob("*")) if path.is_file() and path.name != "audit.json"}
    lock = json.loads(Path(__file__).with_name("xray-lock.json").read_text())
    report = {"archiveSha256": lock["android_sha256"], "goVersion": version, "modules": notices,
              "licenseSources": LICENSES, "files": files}
    (ASSETS / "audit.json").write_text(json.dumps(report, indent=2) + "\n")


def check():
    report = json.loads((ASSETS / "audit.json").read_text())
    version, modules = embedded_modules()
    assert report["goVersion"] == version
    expected = {(item["module"], item["version"], item["h1"]) for item in modules}
    actual = {(item["module"], item["version"], item["h1"]) for item in report["modules"]}
    assert expected == actual
    for name, checksum in report["files"].items():
        assert hashlib.sha256((ASSETS / name).read_bytes()).hexdigest() == checksum
    print("PASS: preserved notices for", len(modules), "embedded Go modules;", len(report["files"]), "license files")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--generate", action="store_true")
    arguments = parser.parse_args()
    if arguments.generate:
        generate()
    check()
