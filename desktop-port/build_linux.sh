#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PORT="$ROOT/desktop-port"
WORKTREE="${TDESKTOP_WORKTREE:-$PORT/.work/tdesktop}"

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker is required. Install Docker Engine and rerun this script." >&2
  exit 2
fi
if ! command -v poetry >/dev/null 2>&1; then
  echo "Poetry is required by Telegram Desktop's Linux dependency preparation." >&2
  exit 2
fi
if [[ -z "${TDESKTOP_API_ID:-}" ]]; then
  read -r -p "Telegram API ID: " TDESKTOP_API_ID
fi
if [[ -z "${TDESKTOP_API_HASH:-}" ]]; then
  read -r -s -p "Telegram API hash (input hidden): " TDESKTOP_API_HASH
  printf '\n'
fi
if [[ ! "$TDESKTOP_API_ID" =~ ^[0-9]+$ || ! "$TDESKTOP_API_HASH" =~ ^[[:xdigit:]]{32}$ ]]; then
  echo "API ID must be numeric and API hash must be 32 hexadecimal characters." >&2
  exit 2
fi

"$PORT/prepare_upstream.sh"

(
  cd "$WORKTREE"
  ./Telegram/build/prepare/linux.sh
  docker run --rm -it \
    -u "$(id -u):$(id -g)" \
    -v "$WORKTREE:/usr/src/tdesktop" \
    -e "CONFIG=${CONFIG:-Release}" \
    tdesktop:centos_env \
    /usr/src/tdesktop/Telegram/build/docker/centos_env/build.sh \
    -D "TDESKTOP_API_ID=$TDESKTOP_API_ID" \
    -D "TDESKTOP_API_HASH=$TDESKTOP_API_HASH" \
    -D DESKTOP_APP_DISABLE_AUTOUPDATE=ON
)

echo "Build completed. See $WORKTREE/out for the Telegram Desktop output."
