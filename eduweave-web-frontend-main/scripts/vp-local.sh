#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NODE_BIN_DIR="/home/flow/.local/node-runtimes/node-v22.22.2-linux-x64/bin"

if [ ! -x "$NODE_BIN_DIR/node" ]; then
  printf 'Local Node runtime not found at %s\n' "$NODE_BIN_DIR" >&2
  printf 'Install or move Node v22.22.2 there before using this wrapper.\n' >&2
  exit 1
fi

PATH="$NODE_BIN_DIR:$PATH" "$ROOT_DIR/node_modules/.bin/vp" "$@"
