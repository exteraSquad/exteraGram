# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md at the root of the repository.

"""Optional bridge from the Python plugin SDK to the Rust fast paths.

On device (Chaquopy) the Rust layer is reachable through the Kotlin
``RustPluginBridge`` object. Every entry point here is best-effort: if Chaquopy
is not available (e.g. running the SDK test-suite on a host) or anything fails,
the helpers return ``None`` and the pure-Python implementation is used instead.
This keeps existing plugins and the host test-suite fully backward compatible.
"""

from __future__ import annotations

_bridge = None
_bridge_tried = False


def _get_bridge():
    """Resolve ``RustPluginBridge`` once, or ``None`` when unavailable."""
    global _bridge, _bridge_tried
    if _bridge_tried:
        return _bridge
    _bridge_tried = True
    try:
        from java import jclass  # Chaquopy only

        _bridge = jclass("com.exteragram.messenger.plugins.utils.RustPluginBridge")
    except Exception:
        _bridge = None
    return _bridge


def version():
    """Identifier of the linked Rust layer, or ``None``."""
    bridge = _get_bridge()
    if bridge is None:
        return None
    try:
        return bridge.version()
    except Exception:
        return None


def parse_metadata(file_path):
    """Parse plugin metadata via Rust.

    Returns a ``{str: str}`` dict, or ``None`` to request the Python fallback.
    The Rust parser guarantees a conservative fallback, so a non-``None`` result
    is always byte-for-byte identical to :func:`metadata_parser.get_metadata`.
    """
    if not file_path:
        return None
    bridge = _get_bridge()
    if bridge is None:
        return None
    try:
        flat = bridge.parseMetadataFlat(str(file_path))
        if flat is None:
            return None
        result = {}
        index = 0
        size = len(flat)
        while index + 1 < size:
            result[str(flat[index])] = str(flat[index + 1])
            index += 2
        return result
    except Exception:
        return None


def sha256_file(path):
    """SHA-256 of a file (lowercase hex) via Rust, or ``None``."""
    bridge = _get_bridge()
    if bridge is None or not path:
        return None
    try:
        return bridge.sha256File(str(path))
    except Exception:
        return None
