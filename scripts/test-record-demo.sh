#!/usr/bin/env bash
# Exercise conversion without Xcode or a running simulator.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
export DEMO_DIR="$tmp/demo assets" FPS=6
clip="$tmp/test clip.mov"
ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size=320x180:rate=12:duration=2 "$clip"
scripts/record-demo.sh --convert sample "$clip" 160
gif="$DEMO_DIR/sample.gif"
probe() { ffprobe -v error -select_streams v:0 -show_entries "stream=$1" -of csv=p=0 "$gif"; }
[[ $(probe width) == 160 && $(probe height) == 90 && $(probe nb_frames) == 12 ]]

reject() {
    if scripts/record-demo.sh "$@" >/dev/null 2>&1; then
        echo "Expected rejection for $*" >&2
        exit 1
    fi
}
reject --convert sample "$clip" 320
[[ $(probe width) == 160 ]]
reject --convert ../escape "$clip"
reject --convert invalid "$clip" 0
reject --convert missing "$tmp/missing.mov"
reject invalid 0
touch "$tmp/broken.mov"
reject --convert broken "$tmp/broken.mov"
[[ ! -e "$DEMO_DIR/broken.gif" ]]
echo "Recording conversion checks passed."
