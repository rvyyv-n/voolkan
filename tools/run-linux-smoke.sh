#!/usr/bin/env bash
# Usage: ./tools/run-linux-smoke.sh [--seconds 45] [--world NAME] [--display auto|wayland|xvfb]
# [--mode LOG_LABEL] [-- GAME_ARGS...]. Timeout includes Gradle startup.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
seconds=45
world=
mode=linux-smoke
backend=auto
while (($#)); do
  case $1 in
    --seconds) seconds=$2 ;;
    --world) world=$2 ;;
    --mode) mode=$2 ;;
    --display) backend=$2 ;;
    --) shift; break ;;
    -h|--help) sed -n '2,3p' "$0"; exit ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
  shift 2
done
[[ $seconds =~ ^[1-9][0-9]*$ && $mode =~ ^[[:alnum:]_-]+$ ]] || exit 2
export JAVA_HOME="${VOOLKAN_JAVA21:-${JAVA_HOME:-$HOME/.local/jdks/temurin-21}}"
export PATH="$JAVA_HOME/bin:$PATH"
stack="$root/tools/bin/wayland/usr"
if [[ $backend == auto ]]; then
  backend=xvfb
  if [[ -x $stack/bin/sway && -r /dev/dri/renderD128 ]]; then backend=wayland; fi
fi
case $backend in
  wayland|xvfb) ;;
  *) echo 'Choose auto, wayland or xvfb' >&2; exit 2 ;;
esac

mkdir -p logs
out=$(mktemp -d "$root/logs/$(date +%Y%m%d-%H%M%S)-$mode-XXXX")
echo "Run dir: $out"
export VOOLKAN_RUN="$out/client"
mkdir -p "$VOOLKAN_RUN/config"
args=()
if [[ -n $world ]]; then
  [[ $world =~ ^[[:alnum:]_-]+$ && -d test-world/$world ]] || { echo "Invalid or missing test world: $world" >&2; exit 1; }
  mkdir -p "$VOOLKAN_RUN/saves"
  cp -a "test-world/$world" "$VOOLKAN_RUN/saves/$world"
  args+=(--quickPlaySingleplayer "$world")
fi
args+=("$@")
# Keep gameplay settings, world writes and screenshots separate from the developer's run/.
cat >"$out/client.gradle" <<'GRADLE'
allprojects {
    plugins.withId('fabric-loom') {
        loom.runs.named('client') {
            runDir project.relativePath(System.getenv('VOOLKAN_RUN'))
            vmArg '-Dvoolkan.noStartupDialog=true'
        }
    }
}
GRADLE
python3 - "$backend" <<'PY'
import json, os, sys
from pathlib import Path
dest = Path(os.environ["VOOLKAN_RUN"])
wayland = sys.argv[1] == "wayland"
config = Path("run/config/vulkanmod_settings.json")
settings = json.loads(config.read_text()) if config.exists() else {}
settings.update(useWayland=wayland, miniHud=True, miniHudCorner=0)
(dest / "config/vulkanmod_settings.json").write_text(json.dumps(settings))
options = Path("run/options.txt")
lines = options.read_text().splitlines() if options.exists() else []
values = dict(line.split(":", 1) for line in lines if ":" in line)
values.update(guiScale=2, overrideWidth=1280, overrideHeight=720, fullscreen="false",
              startedCleanly="true", onboardAccessibility="false", tutorialStep="none", enableVsync="false",
              maxFps=260, renderDistance=16, simulationDistance=12)
(dest / "options.txt").write_text("".join(f"{k}:{v}\n" for k,v in values.items()))
debug = Path("run/debug-profile.json")
if debug.exists():
    (dest / debug.name).write_bytes(debug.read_bytes())
PY

# Loom can wrap runClient in another Xvfb when CI is set.
unset CI DISPLAY WAYLAND_DISPLAY SWAYSOCK
export ALSOFT_DRIVERS=null
./gradlew downloadAssets --no-daemon --console=plain >"$out/assets.log" 2>&1
XDG_RUNTIME_DIR=$(mktemp -d /tmp/voolkan.XXXXXXXX)
export XDG_RUNTIME_DIR
export VOOLKAN_SMOKE_RUN_ID=$out
cleanup() {
  trap - EXIT INT TERM
  for signal in TERM KILL; do
    for envfile in /proc/[0-9]*/environ; do
      pid=${envfile#/proc/}; pid=${pid%/environ}
      if [[ $pid != $$ ]] && grep -zFxq "VOOLKAN_SMOKE_RUN_ID=$out" "$envfile" 2>/dev/null; then
        kill -"$signal" "$pid" 2>/dev/null || true
      fi
    done
    if [[ $signal == TERM ]]; then sleep 1; fi
  done
  wait || true
  rm -rf -- "$XDG_RUNTIME_DIR"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
export XDG_SESSION_TYPE=$backend
if [[ $backend == wayland ]]; then
  lib=$stack/lib/x86_64-linux-gnu
  export PATH="$stack/bin:$PATH" LD_LIBRARY_PATH="$lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
  export GBM_BACKEND=nvidia-drm GBM_BACKENDS_PATH="$lib/gbm"
  printf 'output * mode 1280x720@240Hz\nxwayland disable\ndefault_border none\n' >"$out/sway.conf"
  WLR_BACKENDS=headless WLR_RENDERER=vulkan WLR_RENDER_DRM_DEVICE=/dev/dri/renderD128 \
    sway --unsupported-gpu -c "$out/sway.conf" >"$out/display.log" 2>&1 &
  display_pid=$!
  for i in {1..100}; do
    [[ -S $XDG_RUNTIME_DIR/wayland-1 ]] && break
    kill -0 "$display_pid" || exit 1
    sleep .1
  done
  export WAYLAND_DISPLAY=wayland-1
  sockets=("$XDG_RUNTIME_DIR"/sway-ipc.*.sock)
  export SWAYSOCK=${sockets[0]}
  swaymsg -t get_outputs -r >"$out/outputs.json"
  python3 -c 'import json,sys; sys.exit(not any(o["active"] for o in json.load(sys.stdin)))' <"$out/outputs.json" || {
    echo "No active GPU output. See $out/display.log" >&2; exit 1;
  }
  # A headless seat without a keyboard can trigger Minecraft's background FPS cap.
  wtype -s "$(((seconds+30)*1000))" &
  keyboard=$!
  sleep .3
  kill -0 "$keyboard"
else
  export XDG_SESSION_TYPE=x11
  Xvfb -displayfd 3 -screen 0 1280x720x24 -nolisten tcp -noreset 3>"$out/display" >"$out/display.log" 2>&1 &
  for i in {1..100}; do [[ -s $out/display ]] && break; sleep .1; done
  [[ -s $out/display ]] || exit 1
  export DISPLAY=":$(cat "$out/display")"
fi
echo "Display: $backend ($XDG_RUNTIME_DIR), timeout: ${seconds}s"
command=(./gradlew runClient -I "$out/client.gradle" --no-daemon --console=plain)
if ((${#args[@]})); then command+=("--args=${args[*]}"); fi
if [[ $backend == wayland ]]; then
  (
    sleep "$seconds"
    kill -0 "$keyboard" || exit 1
    grim "$out/gameplay.png"
    swaymsg '[title="Minecraft.*"] kill'
  ) >"$out/capture.log" 2>&1 &
  capture_pid=$!
  seconds=$((seconds+15))
fi
rc=0
timeout -k 10s "${seconds}s" "${command[@]}" >"$out/game.log" 2>&1 || rc=$?
echo "Client exit $rc. Log: $out/game.log"
if [[ $backend == xvfb && $rc == 124 ]]; then echo 'Xvfb time limit reached'; exit 0; fi
if [[ $backend == wayland && $rc == 0 ]]; then
  [[ -s $out/gameplay.png ]] || { echo 'Missing final capture.' >&2; exit 1; }
  wait "$capture_pid"
  if [[ -n $world ]] && ! grep -q 'joined the game' "$out/game.log"; then
    echo "World did not load. See $out/game.log" >&2
    exit 1
  fi
fi
exit "$rc"
