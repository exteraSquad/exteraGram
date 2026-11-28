# Xray integration audit — 2026-11-29

## Starting state and safeguards

- Branch `codex/xray`, from local `codex/night2` at
  `c7ea4dda9dca9de3c6d2c05c4e62122331b53f30`.
- Push only this branch, never force-push; all task commits use `[skip ci]`.
- Maximum six task CI runs; maximum three attempts per error.
- Caller has an uncommitted change to `NIGHT_LOG_5.md`: do not touch or stage it.
  Preserve secrets, signing and licenses. No default subscriptions or servers.
- Checkout was blocked by the pre-existing invalid gitfile
  `TMessagesProj_Modules/media/.git`. Verified HEAD equalled the base, created
  the branch and attached HEAD without rewriting worktree/index/submodules.
- The temporary `apply_patch` launcher has a broken relative binary path.
  Resolve that launcher's actual shell script before native patch invocation;
  the unrelated `codex.js` launcher requires Node, which cannot link here.
  Both failed patch attempts wrote nothing.

## Step 0 — reconnaissance and core selection

- `SharedConfig.ProxyInfo` contains `ProxySettings`, latency and availability.
  `com.exteragram.messenger.proxy.ProxyController` owns selection, list,
  serialization in `mainconfig/proxy_list`, names and automatic membership.
  `ConnectionsManager.setProxySettings` applies SOCKS settings to all accounts.
- `AutoProxyController` checks at most five proxies concurrently, uses timeouts,
  removes only its own automatic entries, and throttles automatic switching.
  Preserve manual proxies, the automatic marker and the disable action.
- `AutoProxyScheduler` uses unique periodic WorkManager work, connected-network
  constraints and the configured interval; retain ultra-economy pause guards.
- Network UI lives in `IcegramFeaturesPreferencesActivity.kt`; follow the nearby
  `AutoProxyPreferencesActivity` conventions. ApplicationLoader already guards
  plugin-analyzer/widget processes; Xray also needs an early dedicated guard.
- Selected **official prebuilt AAR** from `XTLS/libXray` release **v26.11.9**,
  not a fork. Downloaded official archive:
  `https://github.com/XTLS/libXray/releases/download/v26.11.9/libxray-android.zip`.
- Archive: **52,573,017 bytes**. SHA-256 verified against official asset metadata:
  `1b1aa12124a7112af983a6cea74c77f27aadc6b650acf3c5a57019619ba9fa48`.
- Package only `jni/arm64-v8a/libgojni.so` (**34,318,704 uncompressed bytes**),
  with no other ABI or full geodata. Official invoke API version 3 supports
  subscription/link conversion, validation and batched ping.
- This permitted release route does not require a local Go build. Validate its
  artifact in CI before integration; stop and remove integration if unavailable.
- Upstream memory helper is iOS-only; Android's helper is empty. Do not claim it
  enforces an Android memory limit. Runtime limits must precede native loading.

## APK baseline

- Starting SHA's run **46191521136** (#29) was running, not verified successful.
- Last observed successful arm64 run **46165197735** (#28), source
  `84eaab211d1ffbbeefd017e149d9491d29a4d775`.
- Existing file, not modified:
  `~/storage/shared/Download/IceGram-night4-arm64-46165197735.apk`.
- Before: **84,791,412 bytes**; SHA-256:
  `07afccc6e4836f2eb8544a72f05c9a58a22ee6a433076131d3049591a23926de`.
- After: not built. Baseline predates the starting SHA; name both revisions
  rather than attributing all future size differences solely to Xray.

## CI accounting and device status

Task dispatches: 0/6. Do not cancel or attribute existing runs on other branches.
No device checks performed; host tests and CI are not on-device validation.

## Step 1 — official arm64 core dependency

- Added a fixed release lock and SHA-256-checked preparation script. Only the
  official XTLS release is fetched. The arm64 AAR is generated in ignored build
  output, not committed; all other native ABIs are removed without modifying
  official native code, classes or embedded consumer rules.
- The gate verifies AArch64 ELF identity, 16-KiB LOAD-segment alignment and the
  expected invoke API. It fails closed on any checksum or format discrepancy.
- Added a dependency-only dispatch option to the existing build workflow; it
  runs before, and separately from, private build preparation and signing.
  Full application builds retain their signing steps unchanged.
- Runtime integration is not started until that CI gate succeeds.
