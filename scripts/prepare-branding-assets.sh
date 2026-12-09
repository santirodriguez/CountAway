#!/usr/bin/env bash
# Stage Android wordmarks for review. Requires ImageMagick with WebP support.
set -euo pipefail

if [[ $# != 2 ]]; then
    echo "Usage: $0 <master-directory> <new-output-directory>" >&2
    exit 2
fi
masters=$1
destination=$2
locales=(en es ca zh ja)

for locale in "${locales[@]}"; do
    master="$masters/countaway-wordmark-$locale.png"
    description=$(magick identify -format '%m %wx%h %[opaque]' "$master")
    if [[ "$description" != "PNG 1600x1000 False" ]]; then
        echo "Expected a transparent 1600x1000 PNG: $master ($description)" >&2
        exit 1
    fi
done

# A fresh directory prevents replacing a reviewed candidate by accident.
mkdir -- "$destination"
for locale in "${locales[@]}"; do
    master="$masters/countaway-wordmark-$locale.png"
    output="$destination/countaway-wordmark-$locale.webp"
    magick "$master" -alpha on -filter Lanczos -resize 800x500 \
        -quality 90 -define webp:method=6 "$output"
    description=$(magick identify -format '%m %wx%h %[opaque]' "$output")
    if [[ "$description" != "WEBP 800x500 False" ]]; then
        echo "Invalid derived wordmark: $output ($description)" >&2
        exit 1
    fi
done

# Record the toolchain and hashes without depending on the caller's directory layout.
{
    magick -version
    magick -list format | awk '$1 == "WEBP*" || $1 == "WEBP"'
    for locale in "${locales[@]}"; do
        sha256sum "$masters/countaway-wordmark-$locale.png"
    done
} > "$destination/provenance.txt"
(
    cd "$destination"
    sha256sum countaway-wordmark-*.webp > SHA256SUMS
    sha256sum -c SHA256SUMS
)
