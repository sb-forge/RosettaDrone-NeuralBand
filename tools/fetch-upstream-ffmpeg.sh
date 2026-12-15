#!/bin/sh
# Fetch only the revision-matched FFmpeg libraries for a local build.
set -eu

repo=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
rev=805ca9e4525e3ae741877cf912883cd6e85e5478
path=app/src/main/cpp/lib
git lfs version >/dev/null || { echo 'Install Git LFS first.' >&2; exit 1; }
if command -v sha256sum >/dev/null 2>&1; then
    checksum() { sha256sum "$1" | awk '{print $1}'; }
elif command -v shasum >/dev/null 2>&1; then
    checksum() { shasum -a 256 "$1" | awk '{print $1}'; }
else
    echo 'Install sha256sum or shasum first.' >&2; exit 1
fi

work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
trap 'exit 1' HUP INT TERM
git init -q "$work"
git -C "$work" remote add origin https://github.com/RosettaDrone/rosettadrone.git
git -C "$work" fetch -q --depth=1 origin "$rev"
git -C "$work" lfs fetch --include="$path/*/libffmpeg.so" --exclude='' origin "$rev"

for abi in arm64-v8a armeabi-v7a; do
    rel=$path/$abi/libffmpeg.so
    case $abi in
        arm64-v8a) expected=89f3fa5edf9f1ec0779f2e8076cebe188f80f1237d7733e747108d4c08479022 ;;
        armeabi-v7a) expected=c8dd0dc0cce2502d88512f329356c48eb9202fdd057f9d88ddb9751f4e9f4195 ;;
    esac
    git -C "$work" show "$rev:$rel" > "$work/$abi.pointer"
    git -C "$work" lfs smudge -- "$rel" < "$work/$abi.pointer" > "$work/$abi.so"
    [ "$(checksum "$work/$abi.so")" = "$expected" ] || { echo "FFmpeg checksum mismatch for $abi." >&2; exit 1; }
    if [ -e "$repo/$rel" ] && ! cmp -s "$work/$abi.so" "$repo/$rel"; then
        echo "Not replacing an existing different file: $rel" >&2; exit 1
    fi
done

for abi in arm64-v8a armeabi-v7a; do
    dest=$repo/$path/$abi
    mkdir -p "$dest"
    cp "$work/$abi.so" "$dest/libffmpeg.so"
    printf 'Verified FFmpeg for %s\n' "$abi"
done
