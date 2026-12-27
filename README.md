# voolkan

<img src="./icon.png" width="125" alt="voolkan logo"/>

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11-brightgreen.svg)](https://minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-blue.svg)](https://fabricmc.net/)
[![Vulkan](https://img.shields.io/badge/Vulkan-1.2%2B-red.svg)](https://www.vulkan.org/)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20macOS-informational.svg)](https://github.com/rvyyv-n/voolkan)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange.svg)](./LICENSE)
[![Release](https://img.shields.io/badge/Release-v1.6.0%2B1.21.11-brightgreen.svg)](https://github.com/rvyyv-n/voolkan/releases/tag/v1.6.0%2B1.21.11)

**voolkan** is an unofficial LGPL-3.0 fork of [VulkanMod](https://github.com/xCollateral/VulkanMod) (based on `0.6.8+1.21.11`, commit `7f69043`) for Minecraft 1.21.11 on Fabric. It adds Apple Silicon macOS support, an automatic legacy render path for older Vulkan 1.2 Windows GPUs, frame-pacing and caching controls, and built-in quality-of-life settings.

Not affiliated with or endorsed by the VulkanMod authors, Mojang, Microsoft, or FabricMC.

## What voolkan adds

VulkanMod (by xCollateral and contributors) provides the core Vulkan rendering engine, multi-threaded chunk builder, and base culling. On top of that, voolkan adds:

- **Older Windows GPUs:** Automatic fallback to a repaired `VkRenderPass` path on Vulkan 1.2 GPUs without `VK_KHR_dynamic_rendering` (such as AMD GCN 1 / Radeon R7 350), plus manual Auto / Dynamic / Legacy selection. Also exposes the opt-in Windows Disallow Fullscreen Exclusive setting (cherry-picked from upstream VulkanMod PR #874, commit `1141ed4`).
- **Apple Silicon macOS (MoltenVK):** Full `VK_KHR_portability_subset` support with unified-memory tuning, notch-safe borderless or native macOS fullscreen, a live 1× Reduce Resolution toggle (no restart), and an optional MacBook Battery FPS Cap (off by default, or enabled via the Battery preset).
- **Frame pacing, scaling & caches:** Unified Present Mode selector (`Auto`, `Immediate`, `Mailbox`, `FIFO`, `FIFO Relaxed`), precise frame limiter, render queue and swapchain controls, Dynamic FPS (background cap, Minimized Render Pause, Background Volume dimming), World Resolution scaling (50–100% with native HUD), per-frame chunk upload budget, on-disk shader/pipeline caches, and incremental world-load warm-up.
- **Visuals, culling & QoL:** Fullbright with keybind, granular fog controls (Blindness and Darkness always preserved), Clear Void, Smooth Zoom, view bobbing and low fire/shield options, particle limits/filters and frustum culling, native Cull Leaves, bake-time 2D item model gap fix, async F2 screenshots with optional OS clipboard copy, and faster pack/language reloads.
- **Settings UI & diagnostics:** Five-tab settings screen with presets (Performance, Competitive, Balanced, Quality, Battery), mod-alias search, per-option/page reset, optional Mini-HUD and F3 frame-time/VRAM stats, one-click privacy-sanitized Copy Diagnostics, and plain-English startup failure dialogs.

## Download & installation

Download [v1.6.0+1.21.11](https://github.com/rvyyv-n/voolkan/releases/tag/v1.6.0%2B1.21.11) and drop the mod jar into your Fabric `mods` folder:

| File | Description |
|---|---|
| [`voolkan-1.6.0+1.21.11.jar`](https://github.com/rvyyv-n/voolkan/releases/download/v1.6.0%2B1.21.11/voolkan-1.6.0%2B1.21.11.jar) | Client mod jar (Fabric 1.21.11). |
| [`voolkan-1.6.0+1.21.11-sources.jar`](https://github.com/rvyyv-n/voolkan/releases/download/v1.6.0%2B1.21.11/voolkan-1.6.0%2B1.21.11-sources.jar) | Corresponding source archive (LGPL-3.0). |

### Requirements

- **Minecraft & Loader:** Minecraft `1.21.11` with Fabric Loader `0.14.14+` (tested on `0.18.4`). Required Fabric API modules and LWJGL/MoltenVK natives are bundled in the jar.
- **Windows:** 64-bit Windows with a Vulkan 1.2 GPU and driver (with or without `VK_KHR_dynamic_rendering`).
- **macOS:** Apple Silicon (M1 or later; Intel Macs untested) via Prism Launcher or the official Minecraft Launcher (`-XstartOnFirstThread`).
- **Linux:** Untested. Upstream VulkanMod's Linux natives remain bundled, but voolkan's changes are not currently tested on Linux.

## Tested hardware

- **Windows (legacy `VkRenderPass` path):** AMD Radeon R7 350 (GCN 1, Vulkan 1.2.178)
- **Windows (modern `VK_KHR_dynamic_rendering` path):** NVIDIA GeForce RTX 2060 SUPER, NVIDIA GeForce RTX 3060 Ti
- **macOS (Apple Silicon / MoltenVK):** Apple M3 MacBook Air (macOS Tahoe 26.6.2, MoltenVK 1.2.6 / Vulkan 1.2.261), Apple M5 MacBook Air

As a single measured reference run on an Apple M3 MacBook Air (75-mod pack, 16-chunk render distance, VSync off), the game ran at **180 FPS** at full 2× Retina (`2940×1846`) and **250 FPS** with Reduce Resolution enabled (`1470×923`). Results vary by hardware, world, and modpack.

## Compatibility

voolkan replaces Minecraft's OpenGL renderer and declares `provides: vulkanmod`, so mods that replace the renderer, rely on OpenGL/Sodium internals, or hook vanilla fullscreen management will not work:

- **Incompatible:** VulkanMod (do not install both), Sodium / Embeddium, Iris / Oculus, OptiFine / Canvas, Cubes Without Borders / Borderless Mining (use voolkan's built-in Windowed Fullscreen mode instead).
- **Optional companion:** [Not Enough Vulkan](https://modrinth.com/mod/not-enough-vulkan).

See [`docs/compatibility.md`](docs/compatibility.md) for full mod notes and 1.21.11-specific conflicts.

### What about shaders?

voolkan does not support Iris or OptiFine GLSL shaderpacks. VulkanMod and voolkan use compiled SPIR-V pipelines rather than OpenGL GLSL.

## Reporting issues

Open an issue on the [GitHub issue tracker](https://github.com/rvyyv-n/voolkan/issues) and attach your **Copy Diagnostics** output (from the settings screen; local paths and usernames are stripped automatically) or `logs/latest.log`.

## Building from source

Requires **JDK 21** (such as Eclipse Temurin) and the included Gradle wrapper:

```bash
./gradlew build
```

On Windows PowerShell, run `.\gradlew build`. Output jars are written to `build/libs/`. See [`docs/dev-setup.md`](docs/dev-setup.md) for validation layers, test profiles, and development setup.

## Documentation

- [`docs/dev-setup.md`](docs/dev-setup.md) — build, validation layers, and test profiles
- [`docs/compatibility.md`](docs/compatibility.md) — mod compatibility and known 1.21.11 conflicts
- [`docs/presets.md`](docs/presets.md) — exact settings applied by each preset
- [`docs/conventions.md`](docs/conventions.md) — branches, commits, packages, and LGPL notices
- [`docs/README.md`](docs/README.md) — full documentation index

## License and credits

voolkan is licensed under the **[GNU LGPL-3.0](LICENSE)**. All credit for the base Vulkan renderer goes to **xCollateral** and the [VulkanMod](https://github.com/xCollateral/VulkanMod) contributors, whose original copyright notices are preserved and whose modified files carry LGPL modification notices.

See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`licenses/`](licenses/) for third-party attributions, including code adapted from Fabric API (Apache-2.0) and early-2024 LGPL-3.0 Sodium light code via VulkanMod, as well as bundled Fabric API modules (Apache-2.0), LWJGL (BSD-3-Clause), Vulkan Memory Allocator (MIT), and Shaderc (Apache-2.0).
