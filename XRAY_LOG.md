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

Task dispatches: 4/6; on resumption the caller authorized two additional runs
beyond the original six (four dispatches remaining; absolute ceiling eight).
The intentionally cancelled run below still counts as an actual dispatch.
Do not cancel or attribute existing runs on other branches.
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

Dependency gate **46193709482** (#30), SHA
`aa294df7ea8f3af426f5c7fcf9aa25151a1afb7b`: **success**, watched with
`gh run watch 46193709482 --exit-status`. Release/signing job intentionally
skipped; this is not an APK build. ARM64 AAR: **11,841,064 bytes**, SHA-256
`ba791f03e9ac20c5975e9ed1f4129a96b896cf9cc0150cddfc0d818d587ebf37`.

## Step 2 — dedicated runtime

- Bound-only, non-exported `:xray` service; no foreground service added.
  Early process guards cover both ApplicationLoader entry points.
- Minimal generated configuration: password-authenticated TCP SOCKS bound only
  to `127.0.0.1`, fresh random credentials and an ephemeral port on each start;
  three bounded attempts if the bind races. No mux, stats, routing or geodata.
  Warning level, disabled access/error sinks; no subscription/core error values
  are returned to logs. Native stdout/stderr are discarded in dedicated processes.
- Before any reflective native class loading, configure the embedded Go runtime
  with `GOMEMLIMIT=64MiB` and `GOMAXPROCS=2`. GOMEMLIMIT is a Go soft memory limit,
  not an RSS cap; libXray's Android helper itself does not enforce it.
- Important official API constraint: v26.11.9 `pingBatch` refuses to run while
  a managed Xray instance exists in the same process. A separate short-lived
  bound-only `:xray_probe` process is therefore required for probes/updates;
  never stop active Telegram transport just to measure candidates. Both process
  names are excluded from Telegram initialization. Probe implementation follows.
- Service binding and kernel startup are wired only with node selection in the
  integration step. No runtime/device success is claimed by this commit.

## Step 3 — subscriptions and isolated checks

- Added direct HTTPS-only subscription fetching with `Proxy.NO_PROXY`, bounded
  redirects, verified TLS, gzip/body limits and connection/read deadlines.
  No hardcoded subscription URL or proxy node exists. Explicit HTTP URLs are
  rejected rather than sending subscription bearer tokens unencrypted.
- Official libXray decodes base64/v2rayN text, parses the four requested schemes
  and validates each generated outbound. Work stays on service executors.
- Short-lived `:xray_probe` performs official libXray ping batches of at most
  five, five-second probe timeouts, a 90-second refresh budget, at most eight
  subscriptions/60 cached nodes. HTTPS reachability probe: `telegram.org`;
  this is a measurement endpoint, not a default proxy or subscription.
- Failed fetch/parse preserves that subscription's cached nodes; successful
  replacement only affects its own owner ID. Manual/MTProto proxies are never
  passed to this code. Snapshot contains names, latency and opaque IDs only.
- URLs and outbound credentials are persisted solely in an AES-256-GCM
  Android-Keystore-encrypted AtomicFile under `noBackupFilesDir`. No plaintext
  subscription preferences or default values. An unreadable store fails closed,
  never resets itself. Public labels do not expose URL hosts, paths or queries.
- Five-minute refresh caching and 15-minute best-node freshness bounds avoid
  probing while merely redrawing settings. WorkManager wiring follows in step 4.

## Step 4 — Telegram and existing scheduler integration

- Added asynchronous, bounded Messenger clients. Subscription IPC contains
  masked snapshots; only explicit selection transfers an outbound in memory.
  Bound core stays alive only while Xray is selected; probe binding is released
  when its work finishes. No new foreground service or scheduler was added.
- Local `ProxyInfo` is transient, explicitly marked Xray, displayed as Xray,
  and excluded from the persisted proxy list. Global preference serialization
  writes a closed loopback placeholder, never ephemeral SOCKS credentials.
  Startup restores an explicitly enabled selection without silently going direct.
- Manual selection and the existing proxy-disable action stop Xray through the
  transport hook. Only Xray-owned transient entries are removed; ordinary
  proxies and automatic ownership remain unchanged. Generic proxy rotation
  does not rotate an Xray selection into unrelated proxies.
- Reused the existing connected-network WorkManager interval and worker, also
  when only personal Xray subscriptions are configured. Background refresh
  respects ultra-economy suspension. Automatic best-node changes are limited
  to an active Xray selection and throttled to five minutes.
- Core death leaves an unavailable loopback proxy (no silent direct fallback)
  and schedules at most three bounded reconnect attempts. Real process death,
  background lifetime and restart behavior still require device validation.

## Step 5 — personal subscriptions UI

- Added Network → Xray / subscriptions, using existing preference rows and
  localized neutral ru/en resources. Includes enable/disable, an initially empty
  HTTPS input, masked subscription labels/deletion, node names/latencies and
  selection, update-now, timestamp and a neutral last-update summary.
- Input is password-masked, not saved in view state, excluded from autofill and
  personalized IME learning, and cleared after dismissal. URLs never appear
  in list rows or bulletins. No provider names, recommendations or advertisements.
- UI receives lightweight cached snapshots; fetch/parse/validation/probes remain
  on dedicated process executors. Control is asynchronous and requests bounded.
- No rendering or touch behavior has been verified on a device yet.

## Step 6 — security review and hardening

- Subscription URLs and outbound credentials remain only in the Keystore-backed
  AES-GCM no-backup store; public preferences contain booleans and opaque IDs.
  AtomicFile backup recovery is retained, including interrupted writes.
- Bound IPC additionally verifies sender UID. Core failures return a generic
  boolean, never exception text, subscription contents or configuration.
- Temporary SOCKS credentials are never persisted in proxy settings, lists or
  proxy metadata keys. Local listener is IPv4 loopback only, authenticated;
  unverifiable TLS (`allowInsecure`) is rejected rather than enabled silently.
- Input uses password IME semantics as well as masking/no-autofill/no-state.
  Fetches remain HTTPS-only across redirects with finite body/time budgets.
- Manual proxy/disable cancellation is immediate on the main thread, invalidating
  in-flight activation before it can overwrite a user's newer selection.
- An activation failure with an existing Xray selection leaves it unavailable
  and enabled, not silently routed direct; initial failure preserves a manual
  proxy. ABI support detection is case-insensitive for generated flavor names.
- No Keystore access, socket binding, ciphertext behavior or process-recovery
  behavior has yet been exercised on a physical device.

## Step 7 — executable tests

- Added source-level regression checks for process guards, no defaults,
  bounded probes, URL masking/encryption, ownership and absence of logging APIs.
  These are explicitly structural checks, not Android runtime proof.
- JVM harness compiles the actual production config and subscription classes.
  A pinned/checksummed JSON library is test-only, not an APK dependency.
- Native CI mode uses a second SHA-256-pinned official Linux libXray release,
  exercising the actual Java parser against real native conversion/validation:
  vless/vmess/trojan/ss, raw/base64/unpadded/url-safe lists, duplicates/ownership,
  invalid input, no default routing/geodata, authenticated loopback SOCKS,
  wrong/no-auth rejection, lifecycle and the five-probe/isolation constraint.
  All fixture servers are loopback or reserved `.invalid`; no live subscription.
- Actual-APK mode checks the packaged native bytes against the verified AAR,
  arm64-only ABI, retained bindings/services and required license assets.
- Host Java checks and all pre-existing checks are run separately; Android
  process behavior and Keystore implementation still require manual validation.

Native-contract follow-up: upstream `decodeSubscriptionText` only unwraps Age,
not base64. Base64/v2rayN conversion belongs to `convertShareLinksToXrayJson`.
The production parser now passes the complete bounded text to that converter,
then filters/deduplicates/validates the four supported outbound protocols.
This avoids an Android-version-dependent secondary decoder and preserves names.
Local result: **41 executable Java assertions** and source invariants passed;
native assertions remain a distinct CI gate, not claimed as a local pass.

Native gate attempt **46195133950** (#31), SHA
`1437cf3ee452faa23ae2f38783661a492b79cd60`: failed before native execution
because Maven Central returned HTTP **429** for the test-only JSON JAR.
Inspected with `gh run view 46195133950 --log-failed`. This is not a core build
failure or a native-test pass. Recovery: vendor the unchanged 82,710-byte,
SHA-256-pinned official test JAR with its original license/source attribution;
remove network access for that test dependency. No signing configuration changed.

## Step 8 — acknowledgments and complete notices

- Added About IceGram → Xray acknowledgments and licenses, with full primary
  license texts and individual dependency notices loaded off the UI thread.
  README documents operation, direct-fetch privacy, process lifetime, soft
  memory limits, official sources and manual-validation limitations.
- Preserved official libXray MIT, Xray-core MPL-2.0, Go and gomobile BSD texts.
  Existing project licenses and upstream acknowledgments were not removed.
- Read the verified Android native binary's Go build info: **go1.27.3** and
  **51 embedded modules**. All 50 versioned module archives were fetched from
  the official Go module proxy and independently verified against their exact
  embedded `h1` checksums. Their original LICENSE/NOTICE/COPYING/AUTHORS/PATENTS
  files are preserved, including nested notices; the locally replaced official
  libXray module is covered by its pinned-release MIT license.
- Generated **55 notice files**, approximately 436 KiB on disk, plus an audited
  inventory of module versions, source URLs and file SHA-256 values. This is
  additional to the existing application's licenses, not a replacement.
- CI now audits this inventory and, after signing verification, checks actual
  APK native bytes/bindings/services/license assets. The signing steps and
  secrets themselves are unchanged. License audit passes locally.
- One multi-file patch failed at its final log hunk after applying earlier
  files. Inspected the actual state before resuming; removed its empty workflow
  step and did not replay completed additions.

Build-scope follow-up: declare the AAR only when the existing ABI-selection
logic creates an arm64 flavor. This avoids breaking armv7-only Gradle requests.
Arm64 R8-only diagnostic jobs also prepare the dependency before resolving it;
no changes to signing or private-configuration preparation.

## Step 9 — reproducible device measurements and acceptance checks

**Not measured on an Android app/device during this task.** No numeric jank,
RSS/PSS or battery improvement is claimed. Host OpenJDK tests on this workstation
are not Telegram Android runtime/device tests. The following commands are the
required reproducible manual method, not fabricated results.

Use an authorized ADB device (`adb devices -l`, optionally `ANDROID_SERIAL`),
the same device/refresh rate/network, and comparable chat/cache state. Do not
clear an existing account's application data. Use a separate test profile for
first-install/default-state checks. Install only the APK whose SHA and run ID
match the final artifact record below; installation is not performed implicitly.

### Smoothness, main/core memory and battery

Before each comparable two-minute run, reset only the graphics counters:

```sh
adb shell dumpsys gfxinfo org.icegram.messenger reset
# Or: sh Tools/icegram/measure-xray.sh reset
```

For each run, scroll the same chat list/chat, open Network settings, and scroll
nodes while updating a real personal subscription. Compare Xray off, selected
Xray steady-state, and refresh-in-progress. Record total/janky frames and the
90th/95th/99th frame percentiles, not just one attractive percentage.

```sh
adb shell dumpsys gfxinfo org.icegram.messenger framestats
adb shell dumpsys meminfo org.icegram.messenger
adb shell dumpsys meminfo org.icegram.messenger:xray
adb shell dumpsys meminfo org.icegram.messenger:xray_probe
adb shell dumpsys batterystats --charged org.icegram.messenger
# Non-overwriting capture helper (choose a NEW output directory):
sh Tools/icegram/measure-xray.sh "$HOME/storage/shared/Download/IceGram-xray-measurements-<new-id>"
```

Capture main/core/probe PSS, private dirty and total RSS after 30 seconds steady
state and at peak refresh. The probe process should disappear after work; core
should stop after disabling/switching to another proxy. The Go memory setting
is soft and does not imply a 64-MiB process RSS ceiling.

For battery, keep screen/network/message workload fixed and record before/after
charged batterystats over an adequately long period (e.g. 30 minutes), noting
device power state and unrelated activity. Do not reset global battery history
or infer power savings from CI duration. If the device refuses DUMP access,
record the exact permission failure rather than inventing a number.

### Functional/security manual matrix

- Clean **test profile**: no subscriptions/nodes/selected endpoint; empty input.
- Add a personal HTTPS v2rayN/base64 list of each requested link type. Confirm
  Unicode names, pings, refresh summary, selection and actual Telegram traffic.
  Verify HTTP/insecure TLS and malformed or oversized data fail neutrally.
- During refresh and failed fetch, continue scrolling and using the selected
  proxy; the active kernel must not be stopped merely to ping candidates.
- Add a manual SOCKS/MTProto proxy first. Refresh/delete Xray subscriptions and
  confirm manual entries and automatic markers remain intact. Selecting another
  proxy or the existing disable action must stop the Xray core.
- Confirm `:xray` / `:xray_probe` do not initialize accounts, plugins, push or
  Telegram native client libraries. Check app background/foreground and OS
  process reclamation/rebinding without silently falling back to a direct route.
- Inspect bound local sockets with authorized device tools: only `127.0.0.1`,
  fresh port/credentials each start; no unauthenticated SOCKS or LAN listener.
  Native Linux auth tests do not substitute for this Android check.
- Use a controlled **fake canary**, never a real token in commands or bug logs,
  to inspect scoped logcat for accidental subscription leakage. Check both UI
  masking and input-state/autofill behavior. Do not publish raw account logcat.
- Verify the encrypted no-backup store and Keystore failure/restart behavior in
  an authorized debuggable test build; do not root or export production secrets.
- Open About IceGram → Xray acknowledgments and all primary license texts;
  verify scrolling, long node names, dark/light themes and large font settings.

The helper creates a new directory and does not overwrite prior measurements.

## Full-build gate recovery

- Full dispatch **46195919202** (#32), source
  `f619e8ee28ae4b355457f1851166840dfaf61c44`, failed in native parser tests
  before the Android/signing job. Watched with `--exit-status`; inspected its
  `--log-failed`. No APK was produced and no successful build is claimed.
- Source audit found that this libXray API accepts URI-style VMess but does not
  itself convert legacy v2rayN `vmess://base64(JSON)` nodes. Added a bounded
  local adapter for legacy VMess QR fields (including WS/TLS/name), and legacy
  fully-base64 Shadowsocks; official conversion and validation remain mandatory.
  Outer base64 is normalized before per-node adaptation. Nonzero legacy alterId
  and explicitly insecure TLS are rejected rather than misconfigured silently.
- JVM tests use a small Android Base64 API fixture backed by OpenJDK's codec;
  this does not claim Android runtime verification. Native test diagnostics
  print only fixture protocol/method names, never links or credential contents.
- Starting-revision baseline is now available: run **46191521136** (#29), exact
  starting SHA `c7ea4dda9dca9de3c6d2c05c4e62122331b53f30`, successful.
  Downloaded to ignored build output: **84,791,940 bytes**, SHA-256
  `91f725ef163c6603b426b650083f6a8e09be5a5d86f9e3b8b96eed73c2c781be`.
  Use this exact baseline, not the older #28 file, for the final size delta.
- ADB is not installed in this environment. All documented graphics/memory/
  battery/Android process checks remain manual and unmeasured.

Full run **46196370619** (#33), source
`3a7fa62501dadbe119355a70f281d0a398e7654d`: native conversion/configuration,
authenticated SOCKS lifecycle and license-audit job **passed**. Android release
build was still running at that checkpoint; no APK success was claimed. Host checks include
42 Java assertions plus all existing policy/history/ghost/sponsor/APK suites.

Packaging audit while waiting: a generated copy of the official arm64 library
changes bytes when passed through local `llvm-strip --strip-unneeded` (original
SHA-256 `fc24833ba7dd48910e8f5868cbb359a5b1b5ac45b5af6d0b9f8db00b7c508721`).
The existing Android packaging rules did not exempt this already-stripped Go
library. Added a narrowly scoped `keepDebugSymbols` rule for **libgojni.so only**
so the APK can retain the exact pinned native bytes instead of relying on
stripping being idempotent. No existing library/signing rule is changed. This is
a host packaging diagnostic, not an Android app/device measurement.

## Autonomous continuation — 2026-11-29

- The preceding session stopped because access to the CLI was lost, not because
  the task was complete. Run **46196370619** was **intentionally cancelled**:
  Gradle packaging could strip `libgojni.so` again and change the pinned official
  native bytes. GitHub now confirms `completed/cancelled`, source
  `3a7fa62501dadbe119355a70f281d0a398e7654d`; this is not a build-error failure.
- Inspected `XRAY_LOG.md`, `git log -10`, and
  `git status --short --branch --ignore-submodules=all`. Remain on `codex/xray`.
  The pre-existing uncommitted `NIGHT_LOG_5.md` change is left untouched.
- Verified local commit `0d18aeced6c429979405636d31573d61bf9f7673` belongs to this
  branch and inspected `git show --stat` and its exact diff. Ordinary push
  advanced only `refs/heads/codex/xray` from `3a7fa625` to `0d18aece`.
- `packaging.jniLibs.keepDebugSymbols += ['**/libgojni.so']` exempts only the
  official Go library from another strip pass; existing native/signing rules
  remain unchanged. The actual-APK Xray test already compares SHA-256 with the
  verified AAR. Added an explicit fail-closed CI comparison of both SHA-256 and
  complete bytes, printing native/APK hashes and compressed/uncompressed sizes.
- Final size comparison will use the exact starting-revision baseline:
  **84,791,940 bytes**, source `c7ea4dda9dca9de3c6d2c05c4e62122331b53f30`,
  successful run **46191521136**. No successful new APK is claimed yet.
