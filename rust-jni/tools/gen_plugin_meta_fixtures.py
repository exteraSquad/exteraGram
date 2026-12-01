#!/usr/bin/env python3
"""Generate differential fixtures for the Rust plugin-metadata parser.

For every ``fast__*.py`` fixture we run the *real* Python parser and store the
expected ``{key: str(value)}`` map as JSON.  The Rust test asserts that the Rust
fast path returns exactly the same map.

Files named ``fallback__*.py`` use constructs the Rust fast path deliberately
does not handle (floats, b-strings, malformed syntax, …); the Rust test asserts
that the fast path returns ``None`` so the caller falls back to Python.

Run from the rust-jni workspace root:

    py -3.11 tools/gen_plugin_meta_fixtures.py
"""
from __future__ import annotations

import json
import os
import sys
import textwrap

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)  # rust-jni/
REPO = os.path.dirname(ROOT)  # repo root
SRC = os.path.join(REPO, "plugins-pysdk", "src")
OUT = os.path.join(ROOT, "crates", "tmessages-jni", "tests", "fixtures", "plugin_meta")

sys.path.insert(0, SRC)
from extera_utils import metadata_parser  # noqa: E402

FAST = {
    "basic": '''
        """Docstring"""
        try:
            import missing
        except Exception:
            pass

        __id__ = "probe"
        __name__ = "Probe"; __version__ = "1.0"
        __description__ = (
            "first "
            "second"
        )
        __requirements__ = [
            "requests",  # comment
            "pillow",
        ]
        __min_version__ = "12.0.0"

        def setup():
            __id__ = "inner"

        class Plugin:
            __author__ = "inner"
    ''',
    "semicolons": '__name__ = "A"; __id__ = "aa"; __version__ = "2.3"',
    "triple_quoted": '__id__ = "triple"\n__description__ = """line one\nline two"""\n',
    "escapes": '__id__ = "esc"\n__name__ = "tab\\there\\nnew"',
    "unicode_escape": '__id__ = "uni"\n__name__ = "caf\\u00e9"',
    "list_numbers": '__id__ = "nums"\n__version__ = [1, 2, 3]',
    "chained": '__id__ = __name__ = "chain"\n',
    "int_value": '__id__ = "intv"\n__version__ = 42\n',
    "hex_value": '__id__ = "hexv"\n__version__ = 0x1F\n',
    "min_version_app_override": '__id__ = "mv"\n__min_version__ = "13.0"\n__app_version__ = ">=14.0"\n',
    "nested_ignored": '__id__ = "nested"\n\ndef f():\n    __name__ = "no"\n',
    "non_literal_value": '__id__ = "nlv"\n__name__ = some_variable\n',
    "annotated_ignored": '__id__ = "ann"\n__name__: str = "ann"\n',
    "raw_string": '__id__ = "raw"\n__description__ = r"a\\b"\n',
    "empty": '',
}

# A logical line longer than metadata_parser.MAX_STATEMENT_CHARS is skipped
# entirely (both implementations), so the value must not appear.
FAST["huge_value_skipped"] = '__id__ = "huge"\n__name__ = ' + "-" * 200000 + "1\n"

FALLBACK = {
    "float_value": '__id__ = "flt"\n__version__ = 1.5\n',
    "bytes_string": '__id__ = "byt"\n__name__ = b"bytes"\n',
    "fstring": '__id__ = "fst"\n__name__ = f"x{1}"\n',
}


def normalise(metadata: dict) -> dict:
    result = {}
    for key, value in metadata.items():
        result[str(key)] = value if isinstance(value, str) else str(value)
    return result


def main() -> int:
    os.makedirs(OUT, exist_ok=True)
    for name in os.listdir(OUT):
        if name.endswith((".py", ".json")):
            os.remove(os.path.join(OUT, name))

    for name, source in FAST.items():
        source = textwrap.dedent(source)
        path = os.path.join(OUT, f"fast__{name}.py")
        with open(path, "w", encoding="utf-8", newline="\n") as handle:
            handle.write(source)
        metadata = metadata_parser.get_metadata(path)
        with open(os.path.join(OUT, f"fast__{name}.json"), "w", encoding="utf-8", newline="\n") as handle:
            json.dump(normalise(metadata), handle, ensure_ascii=False, sort_keys=True, indent=2)
            handle.write("\n")

    for name, source in FALLBACK.items():
        path = os.path.join(OUT, f"fallback__{name}.py")
        with open(path, "w", encoding="utf-8", newline="\n") as handle:
            handle.write(source)
        # Sanity-check that Python still parses something (proves these are valid
        # Python, just outside the Rust fast-path contract).
        metadata_parser.get_metadata(path)

    print(f"Wrote {len(FAST)} fast + {len(FALLBACK)} fallback fixtures to {OUT}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
