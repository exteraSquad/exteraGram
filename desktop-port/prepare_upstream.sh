#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PORT="$ROOT/desktop-port"
WORKTREE="${TDESKTOP_WORKTREE:-$PORT/.work/tdesktop}"
if command -v cygpath >/dev/null 2>&1 && [[ "$WORKTREE" =~ ^[A-Za-z]:[\\/] ]]; then
  WORKTREE="$(cygpath -u "$WORKTREE")"
fi
PYTHON="${PYTHON:-python3}"
if ! command -v "$PYTHON" >/dev/null 2>&1; then
  PYTHON=python
fi
REPO="$("$PYTHON" -c 'import json, pathlib, sys; print(json.loads(pathlib.Path(sys.argv[1]).read_text())["repository"])' "$PORT/upstream.json")"
COMMIT="$("$PYTHON" -c 'import json, pathlib, sys; print(json.loads(pathlib.Path(sys.argv[1]).read_text())["commit"])' "$PORT/upstream.json")"

mkdir -p "$PORT/.work"
if [[ ! -d "$WORKTREE/.git" ]]; then
  git clone --filter=blob:none --no-checkout "$REPO" "$WORKTREE"
fi
git -C "$WORKTREE" fetch --depth=1 origin "$COMMIT"
git -C "$WORKTREE" reset --hard >/dev/null
git -C "$WORKTREE" clean -fd >/dev/null
git -C "$WORKTREE" checkout --detach "$COMMIT"
git -C "$WORKTREE" reset --hard "$COMMIT" >/dev/null
git -C "$WORKTREE" clean -fd >/dev/null
if [[ "${TDESKTOP_WINDOWS_BUILD:-0}" == "1" ]]; then
  # The Windows build does not use the Linux-only cppgir binding under cmake/.
  git -C "$WORKTREE" submodule update --init --depth=1
  git -C "$WORKTREE/Telegram/ThirdParty/widget-sandbox" submodule update \
    --init --depth=1 -- packages/ios/Sources/CQuickJS/quickjs
else
  git -C "$WORKTREE" submodule update --init --recursive --depth=1
fi

for patch in "$PORT"/patches/*.patch; do
  [[ -e "$patch" ]] || continue
  git -C "$WORKTREE" apply --unidiff-zero --check "$patch"
  git -C "$WORKTREE" apply --unidiff-zero "$patch"
done

printf 'Prepared Telegram Desktop at %s\n' "$WORKTREE"
