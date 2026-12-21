#!/usr/bin/env bash
# Record ToastKitDemo on an already running simulator, or convert an existing clip.
set -euo pipefail

usage() {
    cat <<'HELP'
Usage:
  scripts/record-demo.sh NAME [SECONDS [WIDTH [SIMULATOR_UDID]]]
  scripts/record-demo.sh --convert NAME VIDEO [WIDTH]

Defaults: 8 seconds, 360px (720px for --convert), booted simulator, 15 fps.
Set FPS or DEMO_DIR to override the frame rate or docs/public/images/demos.
Use a new name for each take. Ctrl-C during recording finishes the clip early.
HELP
}

fail() { echo "$*" >&2; exit 1; }
case "${1:-}" in
    -h|--help) usage; exit 0 ;;
    --convert)
        [[ $# -ge 3 && $# -le 4 ]] || { usage >&2; exit 64; }
        name=$2
        video=$3
        width=${4:-720}
        [[ -f "$video" ]] || fail "No video at $video"
        ;;
    *)
        [[ $# -ge 1 && $# -le 4 ]] || { usage >&2; exit 64; }
        name=$1
        seconds=${2:-8}
        width=${3:-360}
        simulator=${4:-booted}
        [[ "$seconds" =~ ^[1-9][0-9]*$ ]] || fail "Seconds must be a positive integer."
        ;;
esac

[[ "$name" =~ ^[a-zA-Z0-9][a-zA-Z0-9_-]*$ ]] || fail "Use letters, digits, hyphens and underscores for NAME."
fps=${FPS:-15}
[[ "$width" =~ ^[1-9][0-9]*$ && "$fps" =~ ^[1-9][0-9]*$ ]] || fail "Width and FPS must be positive integers."
command -v ffmpeg >/dev/null || fail "Install FFmpeg with brew install ffmpeg."

root=$(cd "$(dirname "$0")/.." && pwd)
assets=${DEMO_DIR:-"$root/docs/public/images/demos"}
gif="$assets/$name.gif"
[[ ! -e "$gif" && ! -L "$gif" ]] || fail "Refusing to overwrite $gif"

recorder=
stop_recording() {
    if [[ -n "$recorder" ]]; then
        kill -INT "$recorder" 2>/dev/null || true
        wait "$recorder" || true
        recorder=
    fi
}

if [[ $1 != --convert ]]; then
    mkdir -p "$root/.build/recordings"
    video="$root/.build/recordings/$name.mov"
    [[ ! -e "$video" && ! -L "$video" ]] || fail "Refusing to overwrite $video"
    trap stop_recording EXIT
    trap 'exit 143' TERM HUP
    interrupted=0
    trap 'interrupted=1' INT
    xcrun simctl io "$simulator" recordVideo --codec=h264 "$video" &
    recorder=$!
    for ((i=0; i<seconds; i++)); do
        sleep 1 || true
        if (( interrupted )); then break; fi
        kill -0 "$recorder" 2>/dev/null || fail "Recording stopped. Check the booted simulator and UDID."
    done
    stop_recording
    trap - EXIT TERM HUP INT
    [[ -s "$video" ]] || fail "The simulator produced no video."
    echo "Recorded $video"
fi

# Publish only a complete GIF. Keep the original clip for another encoding pass.
mkdir -p "$assets"
work=$(mktemp -d "$assets/.record-demo.XXXXXX")
trap 'rm -rf "$work"' EXIT
filter="fps=$fps,scale=$width:-1:flags=lanczos"
if command -v gifski >/dev/null; then
    ffmpeg -nostdin -loglevel error -i "$video" -vf "$filter" "$work/frame%06d.png"
    gifski --quiet --fps "$fps" --width "$width" --quality 85 -o "$work/demo.gif" "$work"/frame*.png
else
    ffmpeg -nostdin -loglevel error -i "$video" -filter_complex \
        "$filter,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4" \
        "$work/demo.gif"
fi
[[ -s "$work/demo.gif" ]] || fail "No GIF frames were produced."
ln "$work/demo.gif" "$gif"
echo "Wrote $gif ($(du -h "$gif" | cut -f1))"
