#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
command -v javac >/dev/null 2>&1 || { echo 'Install JDK 17 to run these tests.' >&2; exit 1; }
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac -encoding UTF-8 -d "$OUT" \
    "$ROOT/TMessagesProj/src/main/java/org/icegram/messenger/ImageCachePolicy.java" \
    "$ROOT/Tools/icegram/ImageCachePolicyTest.java"
java -cp "$OUT" ImageCachePolicyTest
javac -encoding UTF-8 -d "$OUT" \
    "$ROOT/TMessagesProj/src/main/java/org/icegram/messenger/DeletedMessageProjection.java" \
    "$ROOT/Tools/icegram/tests/DeletedMessageProjectionTest.java"
java -cp "$OUT" org.icegram.messenger.DeletedMessageProjectionTest
