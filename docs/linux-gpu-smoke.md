# Linux GPU smoke tests

Use JDK 21, the Gradle wrapper, Python 3.10+ with Pillow, Linux procfs and a working Vulkan driver. The RTX 3060 host has the local Sway bundle below. No host display configuration is needed.

```bash
export JAVA_HOME="${VOOLKAN_JAVA21:-$HOME/.local/jdks/temurin-21}"
./tools/run-linux-smoke.sh --seconds 45
./tools/run-linux-smoke.sh --display wayland --world HudTest --seconds 180
./tools/run-linux-smoke.sh --display wayland --world HudTest --resolution 720 --seconds 180
./tools/run-linux-smoke.sh --display xvfb --seconds 45
python3 -B tools/smoke/test_smoke.py
```

The first command after the export checks the menu. Gameplay defaults to 1920×1080. Use 1280×720 only for quick checks. Auto selects Wayland when available and falls back to Xvfb for correctness. Request Wayland explicitly for measurements. The timeout includes the display, Gradle, asset setup, game and normal shutdown. Allow extra time on busy hosts. Timeouts always fail.

The runner prints a fresh, ignored logs directory. It copies test-world/HudTest into the private client directory before launch. The Gradle init script puts a small Fabric test mod on this runClient classpath only. Ordinary launches and release jars have no gameplay controls. The supervisor clears CI to avoid Loom's nested display, creates a private headless output and keeps a virtual keyboard connected. It acts as a Linux child subreaper, saving and signaling only its own unreaped children, including orphaned descendants on timeout.

## Three checks

Use the same snapshot for both builds. The route assumes clear air at Y 140, a normal overworld, and a destination beyond the starting view. Other saves may fail these checks. The runner never creates or downloads a world.

1. **Stationary.** Set clear noon, freeze weather and daylight, disable mob spawning and hover at (13.5, 140, 1.5), yaw 0°, pitch 18°. Wait at least eight seconds, until pipeline warmup ends and the full 16-chunk view (1,057 loaded chunks) settles for two seconds. Measure eight seconds.
2. **Flight.** Move 544 blocks south in 340 client ticks with a 90° turn to the east. The client chunk cache must gain chunk (0, 34). Confirm the integrated server received the final position (13.5, 140, 545.5). Wait for streaming to settle before capturing the new view with a stone support.
3. **Block placement.** Use the client's normal creative interaction against that stone. Measure four seconds including the placement. Check that air at (16, 140, 545) became gold on the client and server and that the new gold face appears in the image.

The client checks focus, screen state, render distance, native world scale, VSync off and the unlimited FPS setting (260). The temporary profile disables tutorials and limits inactivity throttling to minimized windows. GUI scale is 3 at 1080p and 2 at 720p. Every gameplay capture uses the game's framebuffer screenshot path. Captures and the following settling periods lie outside the timed samples. Inspect the Mini HUD for legibility. Its rolling numbers describe a different time window from the report.

## Reading the evidence

Open report.html locally. Choose an interval and counter, move across the plot for values and click a screenshot to see native pixels. result.json contains the raw frames, timestamps, samples, settings and summary. evidence.json is the unprocessed client output. game.log, display.log and outputs.json (Wayland) provide shutdown and display evidence. Failed launches may leave partial artifacts. Only use successful runs with complete evidence.

- Startup uses wall-clock milliseconds for wrapper launch, client JVM creation, world-load entry and the first focused in-world frame. Warmup and sampling use monotonic time. Frames are nanoseconds between successive client render-loop completions, including stalls. These measure client throughput. Monitor refresh, presentation latency and GPU execution time are separate quantities.
- Mean FPS divides frames by elapsed seconds. Lows invert the mean duration of the slowest 1% and 0.1% of frames, rounding the count up. p95 and p99 use nearest rank. Count frames strictly over 33⅓ ms and over 50 ms separately. Whole-run metrics concatenate the three measured intervals.
- Roughly twice a second the probe samples process CPU time (100% per core), RSS, heap, cumulative GC count and time, loaded chunks, shader binary cache hits and misses, tracked device allocations and player pose. These samples add some work to measured frames. Counters do not attribute an individual stall to a particular subsystem.
- The launcher reads utilization, clocks, temperature, power and total device VRAM through NVML on a single matching adapter. GPU samples share the Linux monotonic clock with the tested JVM. Peak VRAM is the highest observed device-wide usage in decimal MB inside the measurements. It can include other clients and miss short peaks. Missing counters are listed separately. Vulkan validation is off by default. Use --validation with an available Khronos layer for a separate correctness run. A missing requested layer fails startup.

## Comparing builds

Run three independent launches per build using the same probe, snapshot, JDK, machine, display, active path, validation setting and game arguments. Preserve each printed run directory. To check repeat noise first, use the same build for both groups. Interleave launches when practical. Assign the six directories to the variables below. The output directory must be new.

```bash
python3 -B tools/smoke/compare.py --reference "$A1" "$A2" "$A3" \
  --candidate "$B1" "$B2" "$B3" --out logs/comparison
```

The comparison checks compiled class and resource hashes within each group. It writes comparison.json and a standalone report.html without modifying the references. It rejects duplicate runs, mixed profiles, incomplete evidence and Xvfb. A change in median FPS of −5%, 1% low of −10%, peak VRAM of +100 MB or p99 of +10% prompts review. Spread is the larger of the two within-group ranges, expressed against the reference median except for VRAM. These flags remain advisory until repeat variance across sessions justifies enforcement. When both groups have validation coverage, new error IDs relative to the reference union fail comparison. Disabled validation is reported as missing coverage.

For each pose, the first reference is the anchor. The mask excludes the sky band, HUD, hand, crosshair and pixels that differ by more than 16 channel levels across reference shots relative to the anchor. White pixels in the saved mask are compared. Less than 30% stable coverage fails. A channel delta over 24 on more than 0.5% of compared pixels prompts inspection. Saved differences show maximum channel change amplified fourfold. Inspect original PNGs for issues outside the mask.

## Headless display diagnostics

Sway uses wlroots' headless backend and Vulkan renderer with an explicit render node. The local server exposes /dev/dri/renderD128 without a display card. The warning `Failed to get backend DRM FD` comes from wlroots' Linux DMA-BUF code. In the 1080p calibration it first appeared during startup, before world readiness. During a separate diagnostic run an external grim capture coincided with another warning. The in-game captures avoid that extra display client. The warning did not prevent an active output, GPU telemetry, readable screenshots or a clean exit in the completed runs. No equivalent warning-free accelerated control was available to isolate a timing effect. Xvfb cannot provide that control.

## Recreate the local bundle

On Debian 13 amd64 with the NVIDIA package repository configured, start in the checkout root. Use the allocator version matching the loaded NVIDIA kernel driver. The commands extract packages locally without installing system services.

```bash
set -e
dest="$PWD/tools/bin/wayland"
mkdir -p "$dest"
work=$(mktemp -d)
(
  cd "$work"
  driver=$(awk '/Kernel Module/{for(i=1;i<=NF;i++) if($i~/^[0-9]+[.]/) {print $i; exit}}' /proc/driver/nvidia/version)
  apt-get -s --no-install-recommends install sway grim wtype |
    awk '/^Inst /{print $2}' > packages
  printf '%s\n' sway grim wtype "libnvidia-allocator1=$driver-1" >> packages
  sort -u packages | xargs apt download
  for deb in *.deb; do dpkg-deb -x "$deb" "$dest"; done
)
```

Requires read/write access to `/dev/dri/renderD128` and the NVIDIA devices. If Sway cannot allocate an output, inspect `display.log` and verify the bundle's NVIDIA GBM backend matches the driver. No physical connector or host display login is required.
