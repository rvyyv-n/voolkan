# Linux GPU smoke tests

Run `./tools/run-linux-smoke.sh --display wayland --seconds 75 --world HudTest` on the RTX 3060 server. The world name selects a local directory under `test-world/`. Omit it for a menu-only check. Run with JDK 21 and a working Vulkan driver.

The default selects the local Sway bundle when installed and the render node is accessible. Use explicit `--display wayland` for performance checks so a missing bundle cannot silently switch to Xvfb. Use `--display xvfb` for compatibility checks. The script unsets CI because Loom can otherwise start a second X server.

Each launch uses a fresh directory under `logs/` and copies the test world into it. The profile requests 1280x720, GUI scale 2, 16 chunks, Mini HUD, no VSync and Minecraft's unlimited FPS setting. Sway uses a private headless output and a persistent virtual keyboard for focus. The timer includes Gradle startup. The Wayland runner captures `gameplay.png` before closing Minecraft. Check the image, world join and game log before interpreting results. A HUD reading samples recent frames. It does not measure the whole run or physical monitor refresh.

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
