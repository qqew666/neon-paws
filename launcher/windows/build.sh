#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
    printf 'Usage: %s path/to/neon-paws-launcher.jar\n' "$0" >&2
    exit 2
fi

script_dir=$(cd -- "$(dirname -- "$0")" && pwd)
project=$(cd -- "$script_dir/../.." && pwd)
launcher_jar=$(realpath -- "$1")
output="$project/build/windows"
mkdir -p -- "$output"
cache=${NEON_PAWS_JRE_ARCHIVE:-"$output/temurin-21-windows-x64.zip"}
checksum='e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1'
url='https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip'
staging=$(mktemp -d -- "$output/.package-XXXXXXXX")
trap 'rm -rf -- "$staging"' EXIT

if [[ ! -f "$cache" ]]; then
    curl --fail --location --silent --show-error --retry 2 "$url" -o "$staging/temurin.zip"
    printf '%s  %s\n' "$checksum" "$staging/temurin.zip" | sha256sum --status -c -
    mkdir -p -- "$(dirname -- "$cache")"
    mv -- "$staging/temurin.zip" "$cache"
fi
printf '%s  %s\n' "$checksum" "$cache" | sha256sum -c -

python3 - "$cache" "$launcher_jar" "$staging/payload.zip" <<'PY'
import sys
from pathlib import PurePosixPath
from zipfile import ZIP_DEFLATED, ZipFile

with ZipFile(sys.argv[1]) as runtime, ZipFile(sys.argv[3], 'w', ZIP_DEFLATED, compresslevel=6) as payload:
    for member in sorted(runtime.infolist(), key=lambda item: item.filename):
        path = PurePosixPath(member.filename)
        if member.is_dir() or len(path.parts) < 2:
            continue
        payload.writestr('java/' + '/'.join(path.parts[1:]), runtime.read(member))
    payload.write(sys.argv[2], 'neon-paws-launcher.jar')
PY

cp -- "$script_dir/main.go" "$staging/main.go"
(
    cd -- "$staging"
    CGO_ENABLED=0 GOOS=windows GOARCH=amd64 "${GO_BIN:-go}" build -trimpath \
        -ldflags '-s -w -H windowsgui' -o "$output/Neon-Paws.exe" main.go
)
printf 'Built %s\n' "$output/Neon-Paws.exe"
