#!/usr/bin/env python3
"""Xray source invariants, actual Java config/parser tests and optional native probes."""

import argparse
import ctypes
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
XRAY = JAVA / "org/icegram/messenger/xray"
CACHE = ROOT / "build/icegram-xray-tests"
ANDROID = "{http://schemas.android.com/apk/res/android}"
JSON_SHA256 = "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796"


def source_checks():
    manifest = ET.parse(ROOT / "TMessagesProj/src/main/AndroidManifest.xml").getroot()
    services = {entry.get(ANDROID + "name"): entry for entry in manifest.iter("service")}
    for name, process in (("XrayService", ":xray"), ("XrayProbeService", ":xray_probe")):
        service = services["org.icegram.messenger.xray." + name]
        assert service.get(ANDROID + "process") == process
        assert service.get(ANDROID + "exported") == "false"
        assert service.get(ANDROID + "foregroundServiceType") is None
    application = (JAVA / "org/telegram/messenger/ApplicationLoader.java").read_text()
    startup = application[application.index("public void onCreate()") :]
    assert startup.index("XrayProcess.isDedicated()") < startup.index("AndroidUtilities.getHelloWorld()")
    post = application[application.index("public static void postInitApplication()") :]
    assert "XrayProcess.isDedicated()" in post[:180]
    process = (XRAY / "XrayProcess.java").read_text()
    assert 'endsWith(":xray")' in process and 'endsWith(":xray_probe")' in process
    assert '"GOMEMLIMIT", "64MiB"' in process and '"GOMAXPROCS", "2"' in process
    store = (XRAY / "XrayStore.java").read_text()
    for token in ("AndroidKeyStore", "AES/GCM/NoPadding", "getNoBackupFilesDir", "updateAAD", "AtomicFile"):
        assert token in store
    assert 'put("subscriptions", new JSONArray())' in store
    assert "http://" not in store and "https://" not in store
    for path in [*XRAY.glob("*.java"), *XRAY.glob("*.kt")]:
        text = path.read_text()
        for forbidden in ("FileLog.", "Log.", "printStackTrace", "System.out", "System.err", "startForeground"):
            assert forbidden not in text, "Unexpected logging/foreground API: " + path.name
    subscription = (XRAY / "XraySubscription.java").read_text()
    assert "Proxy.NO_PROXY" in subscription and "setInstanceFollowRedirects(false)" in subscription
    assert '"https".equalsIgnoreCase' in subscription and "getUserInfo()" in subscription
    probe = (XRAY / "XrayProbeService.java").read_text()
    measurements = (XRAY / "XrayTelegramProbe.java").read_text()
    assert "checkProxy(settings" in measurements and "SystemClock.elapsedRealtime() - started" in measurements
    assert "pingBatch" not in probe and "telegram.org" not in probe
    assert 'optBoolean("service")' in measurements and "90_000" in measurements and "8_000" in measurements
    automation = (XRAY / "XrayAutomation.java").read_text()
    auto_proxy = (JAVA / "com/exteragram/messenger/proxy/AutoProxyController.java").read_text()
    for source in (measurements, automation, auto_proxy):
        assert "XrayCheckBudget.acquire()" in source and "lease.close()" in source
    assert "active >= 3" in (XRAY / "XrayCheckBudget.java").read_text()
    vpn = (XRAY / "XrayVpnController.java").read_text()
    assert "registerNetworkCallback" in vpn and "TRANSPORT_VPN" in vpn and "clearCapabilities()" in vpn
    assert "postDelayed" not in vpn and "scheduleAtFixedRate" not in vpn
    assert "manualChange()" in vpn and "isPaused()" in automation
    scheduler = (XRAY / "XrayScheduler.java").read_text()
    assert "NetworkType.CONNECTED" in scheduler and "APPEND_OR_REPLACE" in scheduler
    assert "UltraEconomyController.isBackgroundWorkPaused()" in scheduler
    for source in (automation, (XRAY / "XrayController.java").read_text()):
        assert "XrayVpnController.isPaused()" in source
    assert "withoutOwner(nodes, owner)" in probe
    snapshot = probe[probe.index("private static Bundle snapshot("):]
    assert 'getString("url")' not in snapshot and 'getJSONObject("outbound")' not in snapshot
    controller = (XRAY / "XrayController.java").read_text()
    assert 'putString("url"' not in controller and 'putString("outbound"' in controller
    proxy = (JAVA / "com/exteragram/messenger/proxy/ProxyController.java").read_text()
    assert "infoToSerialize.removeIf(info -> info.xray)" in proxy
    assert 'return "icegram:xray:local"' in proxy
    settings = (JAVA / "org/telegram/utils/proxy/ProxySettings.java").read_text()
    assert "XrayController.isEndpoint(this)" in settings and "setPort(9)" in settings
    view = (JAVA / "com/exteragram/messenger/preferences/XrayPreferencesActivity.kt").read_text()
    for token in ("PasswordTransformationMethod", "isSaveEnabled = false", "IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS"):
        assert token in view
    assert "setText(\"https" not in view
    assert "sendingUid != android.os.Process.myUid()" in (XRAY / "XrayBoundService.java").read_text()
    print("PASS: Xray process, empty defaults, ownership, encryption and no-logging source invariants")


def bridge(library_path):
    os.environ["GOMEMLIMIT"] = "64MiB"
    os.environ["GOMAXPROCS"] = "2"
    response = os.fdopen(os.dup(1), "w", buffering=1)
    with open(os.devnull, "wb") as sink:
        os.dup2(sink.fileno(), 1)
        os.dup2(sink.fileno(), 2)
    library = ctypes.CDLL(str(library_path))
    library.CGoInvoke.argtypes = [ctypes.c_char_p]
    library.CGoInvoke.restype = ctypes.c_void_p
    library.CGoFree.argtypes = [ctypes.c_void_p]
    library.CGoFree.restype = None
    for line in sys.stdin.buffer:
        pointer = library.CGoInvoke(line.rstrip(b"\n"))
        if not pointer:
            response.write('{"success":false}\n')
            continue
        try:
            response.write(ctypes.string_at(pointer).decode("utf-8") + "\n")
        finally:
            library.CGoFree(pointer)


def native_library():
    spec = importlib.util.spec_from_file_location("prepare_xray", Path(__file__).with_name("prepare-xray.py"))
    prepare = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(prepare)
    archive = prepare.fetch_archive(CACHE, "linux")
    with zipfile.ZipFile(archive) as source:
        candidates = [name for name in source.namelist() if name.endswith(".so")]
        if len(candidates) != 1:
            raise AssertionError("Expected one official Linux shared library")
        library = CACHE / "libXray.so"
        library.write_bytes(source.read(candidates[0]))
    return library


def java_tests(native):
    CACHE.mkdir(parents=True, exist_ok=True)
    jar = ROOT / "Tools/icegram/tests/vendor/json-20250517.jar"
    assert hashlib.sha256(jar.read_bytes()).hexdigest() == JSON_SHA256
    classes = CACHE / "classes"
    classes.mkdir(exist_ok=True)
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(classes),
                    *[str(XRAY / name) for name in ("XrayConfig.java", "XraySubscription.java", "XrayUserInfo.java",
                       "XrayNodeRules.java", "XrayStability.java", "XrayLadderState.java", "XrayVpnState.java", "XrayCheckBudget.java")],
                    str(ROOT / "Tools/icegram/tests/android/net/NetworkCapabilities.java"),
                    str(ROOT / "Tools/icegram/tests/android/util/Base64.java"),
                    str(ROOT / "Tools/icegram/tests/XrayAutomationJvmTest.java"),
                    str(ROOT / "Tools/icegram/tests/XrayJvmTest.java")], check=True, timeout=60)
    command = ["java", "-cp", str(classes) + os.pathsep + str(jar), "org.icegram.messenger.xray.XrayJvmTest"]
    if native:
        command.extend([sys.executable, str(Path(__file__).resolve()), str(native_library())])
    subprocess.run(command, check=True, timeout=120)
    subprocess.run(["java", "-cp", str(classes) + os.pathsep + str(jar),
                    "org.icegram.messenger.xray.XrayAutomationJvmTest"], check=True, timeout=60)


def apk_checks(path):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        libraries = [name for name in names if name.startswith("lib/") and name.endswith(".so")]
        assert {name.split("/")[1] for name in libraries} == {"arm64-v8a"}
        native = "lib/arm64-v8a/libgojni.so"
        assert native in names
        with zipfile.ZipFile(ROOT / "build/icegram-xray/libXray-arm64.aar") as official:
            assert hashlib.sha256(apk.read(native)).digest() == hashlib.sha256(official.read("jni/arm64-v8a/libgojni.so")).digest()
        for name in ("libXray-MIT.txt", "Xray-core-MPL-2.0.txt", "Go-BSD.txt", "gomobile-BSD.txt", "NOTICE.txt"):
            assert "assets/xray-licenses/" + name in names
        dex = b"".join(apk.read(name) for name in names if name.startswith("classes") and name.endswith(".dex"))
        for descriptor in (b"LlibXray/LibXray;", b"Lorg/icegram/messenger/xray/XrayService;", b"Lorg/icegram/messenger/xray/XrayProbeService;"):
            assert descriptor in dex
    print("PASS: actual APK contains pinned arm64 native core, bindings, services and licenses")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", action="store_true")
    parser.add_argument("--native", action="store_true")
    parser.add_argument("--bridge", type=Path)
    parser.add_argument("--apk", type=Path)
    arguments = parser.parse_args()
    if arguments.bridge:
        bridge(arguments.bridge)
        return
    source_checks()
    if arguments.java or arguments.native:
        java_tests(arguments.native)
    if arguments.apk:
        apk_checks(arguments.apk)


if __name__ == "__main__":
    main()
