# icegram

An independent Android Telegram client based on
[exteraGram 13.2.2](https://github.com/exteraSquad/exteraGram).
This is not an official Telegram or exteraGram release.

**Experimental: APKs have been built in CI; device testing is still required.**
Lower memory use, a smaller APK or better battery life have not been measured
and are not guaranteed. See [NIGHT_LOG.md](NIGHT_LOG.md) for the feature audit.

## What changes

- A separate app name, icon and application ID: `org.icegram.messenger`.
- The **full** edition retains Python plugins, their SDK and method hooking.
- Embedded maps, map selection and map thumbnails are disabled; the Google Maps
  SDK is excluded. Google Location remains available. No Maps API key is needed.
- Smaller optional image caches, on-demand HTML widget startup and calmer
  initial animation settings, with a dedicated icegram settings screen.
- Upstream APK updates and default Analytics/Crashlytics collection are disabled.
  Messaging, calls and push notifications are not intentionally disabled.

Full builds include Python and native plugin libraries. They are larger than
lite builds, and plugins may themselves increase resource use.

## Build on GitHub Actions

Corresponding modified source:
**<https://github.com/Airat-Dev96/IceGram>**.

1. Select the branch containing the icegram changes and enable Actions in the fork.
2. Add your own Telegram, Firebase and signing configuration in
   **Settings → Secrets and variables → Actions**.
3. Open **Actions → Build icegram APK → Run workflow**, select that branch
   and `arm64` (or `armv7` for an older 32-bit phone).
4. After a successful run, download the `icegram-full-*` artifact and extract
   its APK. A successful build still requires the device checks below.

See [ICEGRAM.md](ICEGRAM.md) for the required secret names, toolchain,
local build commands and Russian documentation. Never commit `API_KEYS`,
`google-services.json`, signing keys or passwords.

The **icegram checks** workflow validates source integration and cache-budget
policy without private keys. It does not compile the complete Android client.
The release workflow builds one ARM architecture, including the plugin engine.

## Development

Use JDK 17, Android SDK 37, Build Tools 36.0.0, NDK 29.0.14206865,
CMake 4.x and **Python 3.11**. Initialize the pinned submodules first.
See [ICEGRAM.md](ICEGRAM.md) rather than the older upstream Dockerfile.

Before distributing an APK, complete
[the testing checklist](Tools/icegram/TESTING.md). Include a link to the exact
source revision used to build it; the workflow adds this link to its artifact.
Plugin SDK documentation is in [plugins-pysdk](plugins-pysdk/README.md).

## Credits and license

### Personal Xray subscriptions (arm64)

In **IceGram settings → Network → Xray / subscriptions**, add your own HTTPS
subscription URL. There are no default Xray subscriptions, nodes or providers.
Raw or base64-encoded v2rayN lists containing `vless`, `vmess`, `trojan` and `ss`
links are supported by the pinned official native converter. Names and measured
latencies are cached. Select a node or enable Xray to choose the best measured
node. Update-now and deleting only a subscription's own nodes are available.

Subscription URLs and node credentials are encrypted with Android Keystore /
AES-GCM in no-backup storage; URLs are masked in settings. Fetching is direct
HTTPS (not through the Telegram proxy). HTTP subscriptions and insecure TLS
nodes are rejected. HTTPS latency probes go through candidates to `telegram.org`.
The existing connected-network periodic schedule and ultra-economy pause apply.

The official `XTLS/libXray` **v26.11.9** AAR is downloaded only after SHA-256
verification against [`xray-lock.json`](Tools/icegram/xray-lock.json). Only
arm64-v8a is packaged. No VPN, new foreground service or full geodata is added.
Bound `:xray` serves authenticated random-credential loopback SOCKS; short-lived
`:xray_probe` isolates native checks from the active transport. Telegram startup
is skipped in both processes. Each Go runtime is configured before loading for
two processors and a 64-MiB **soft Go memory limit**, not a total RSS cap.
Android may reclaim background processes; lifetime/recovery still needs device
testing. No CI result establishes on-device smoothness or battery consumption.

Thanks to **XTLS** for [Xray-core](https://github.com/XTLS/Xray-core/tree/676eaf66f8f0)
(MPL-2.0), [libXray](https://github.com/XTLS/libXray/tree/v26.11.9) (MIT), and the
Go contributors for the runtime and gomobile wrappers (BSD). Official native code
is unmodified. Full license texts and notices for **all 51 embedded Go modules**
are preserved in [`assets/xray-licenses`](TMessagesProj/src/main/assets/xray-licenses)
and accessible under **About IceGram → Xray acknowledgments and licenses**.
Module notices were verified against the actual binary's embedded Go `h1` sums;
[`audit-xray-licenses.py`](Tools/icegram/audit-xray-licenses.py) checks the inventory.
The test-only vendored JSON-Java artifact retains its own license and is not an
APK runtime dependency. These acknowledgments do not imply affiliation.

See [`XRAY_LOG.md`](XRAY_LOG.md) for exact source/run IDs, APK measurements,
limitations and reproducible manual-device checks. Run host checks with
`python3 Tools/icegram/test-xray.py --java`; official-Linux native tests use
`--native` and are distinct from Android device tests.

### Existing upstream credits

Based on [exteraGram](https://github.com/exteraSquad/exteraGram) and
[Telegram for Android](https://github.com/DrKLO/Telegram).
Upstream authorship and copyright notices are retained.

Thanks to [AyuGram](https://github.com/AyuGram/AyuGram4A) for the privacy and
message-history reference implementation and to **@ProxyMTProto** for the
public proxy source. These credits do not imply affiliation or endorsement.

Upstream also credits [Catogram](https://github.com/Catogram/Catogram),
[Nekogram](https://gitlab.com/Nekogram/Nekogram),
[OwlGram](https://github.com/OwlGramDev/OwlGram) and
[Crowdin translators](https://crowdin.com/project/exteralocales).

[GNU General Public License v3.0 or later](LICENSE), with
[additional terms](ADDITIONAL_TERMS.md) concerning attribution and the use of
the exteraGram name and logo. icegram uses its own launcher branding.
