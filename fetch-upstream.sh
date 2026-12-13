#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git clone https://github.com/Flowseal/tg-ws-proxy.git "$tmp/upstream"
git -C "$tmp/upstream" checkout --detach "22e3bb111c68856f873bd1514be59afadc07e605"
mkdir -p app/src/main/python
rm -rf app/src/main/python/proxy
cp -R "$tmp/upstream/proxy" app/src/main/python/
cp "$tmp/upstream/LICENSE" LICENSE.upstream
mkdir -p app/src/main/assets
cp LICENSE.upstream app/src/main/assets/LICENSE.upstream
git -C "$tmp/upstream" rev-parse HEAD > UPSTREAM_COMMIT
