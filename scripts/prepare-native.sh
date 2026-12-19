#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
dest=app/src/main/cpp/libraw
if [[ -e "$dest" ]]; then
  if [[ -f "$dest/libraw/libraw.h" ]]; then
    echo "Using existing LibRaw checkout at $dest"
    exit 0
  fi
  echo "Incomplete LibRaw directory at $dest. Move it aside before retrying." >&2
  exit 1
fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl --fail --location --retry 3 --silent --show-error \
  https://github.com/LibRaw/LibRaw/archive/refs/tags/0.22.3.tar.gz -o "$tmp/source.tar.gz"
echo "7edf96c5b70cff88980a02ab0fc8af125cb6a4a377985573c654439d9d02355c  $tmp/source.tar.gz" | shasum -a 256 -c -
mkdir "$tmp/libraw"
tar -xzf "$tmp/source.tar.gz" --strip-components=1 -C "$tmp/libraw"
test -f "$tmp/libraw/libraw/libraw.h"
mv "$tmp/libraw" "$dest"
