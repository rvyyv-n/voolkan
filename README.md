# voolkan

<img src="./icon.png" width="125" alt="voolkan logo"/>

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11-brightgreen.svg)](https://minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-blue.svg)](https://fabricmc.net/)
[![Vulkan](https://img.shields.io/badge/Vulkan-1.2%2B-red.svg)](https://www.vulkan.org/)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20macOS-informational.svg)](https://github.com/rvyyv-n/voolkan)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange.svg)](./LICENSE)
[![Release](https://img.shields.io/badge/Release-v1.6.0%2B1.21.11-brightgreen.svg)](https://github.com/rvyyv-n/voolkan/releases/tag/v1.6.0%2B1.21.11)

**voolkan** is an unofficial LGPL-3.0 fork of [VulkanMod](https://github.com/xCollateral/VulkanMod) (based on `0.6.8+1.21.11`, commit `7f69043`) for Minecraft 1.21.11 (Fabric) on **Windows** and **Apple Silicon macOS**. It adds an automatic fallback to a repaired `VkRenderPass` path for older Vulkan 1.2 GPUs without `VK_KHR_dynamic_rendering`, Apple Silicon MoltenVK support, frame-pacing and scaling controls, disk caches, and quality-of-life settings.

## What voolkan solves

- **Driver bottlenecks:** Minecraft's OpenGL renderer is limited by driver overhead and single-threaded draw submission. Building on VulkanMod's Vulkan engine, voolkan replaces it with native Vulkan rendering that reduces CPU draw-call overhead and improves GPU utilization.
- **Older GPUs left behind:** Upstream VulkanMod 0.6.8 requires `VK_KHR_dynamic_rendering` and does not start when that extension is absent. voolkan automatically falls back to a repaired classic `VkRenderPass` path when that extension is missing, so hardware such as **AMD GCN 1 (Radeon R7 350)** and other Vulkan 1.2 devices can run Vulkan rendering instead of failing at startup.
- **Apple Silicon macOS via MoltenVK:** Full Vulkan portability support (`VK_KHR_portability_subset`), tile-based GPU (TBDR) pass optimizations, zero-staging unified-memory direct writes, notch-safe borderless and native macOS fullscreen modes, and a live 1× **Reduce Resolution** toggle. As a single measured reference run on an Apple M3 MacBook Air (75-mod pack, 16-chunk render distance, VSync off), the game ran at **180 FPS** at full 2× Retina (`2940×1846`) and **250 FPS** with Reduce Resolution enabled (`1470×923`); results vary by hardware, world, and modpack.
- **Stutter and input lag:** Configurable per-frame chunk upload budgeting, async chunk uploads, a precise sleep-then-spin frame limiter, disk-cached SPIR-V shaders and pipelines, and incremental world-load pipeline warm-up help reduce first-encounter shader stutter and keep frame pacing steady.

## Highlights

- **Legacy & modern Vulkan paths:** Automatic `VkRenderPass` fallback on Vulkan 1.2 GPUs without `VK_KHR_dynamic_rendering` (or manual Auto / Dynamic / Legacy selection), solid terrain routed to a no-`discard` shader (`terrain_earlyZ` when Unique Opaque Layer is off) so hardware early-Z / HSR works, descriptor/state caching, shared section uniform slab, BAR streaming buffers, and format-capability checks on image blits alongside `copyTextureToTexture`.
- **Apple Silicon tuning:** Tile-GPU attachment folding, unified-memory direct writes, optional **Battery FPS Cap** on MacBooks (off by default; configurable or enabled via the Battery preset), notch-safe borderless or native macOS fullscreen, and live Retina / 1× **Reduce Resolution** switching without restarting.
- **Frame pacing, present modes & Dynamic FPS+:** Unified **Present Mode** selector (`Auto`, `Immediate`, `Mailbox`, `FIFO`, `FIFO Relaxed`), precise frame limiting, configurable render queue and swapchain images, opt-in Windows **Disallow Fullscreen Exclusive** (cherry-picked from upstream VulkanMod PR #874, commit `1141ed4`, and exposed as an opt-in setting), background/battery FPS caps, **Minimized Render Pause**, **Background Volume** dimming, compact **Mini-HUD** (FPS / avg ms / 1% low / VRAM), and **Performance / Competitive / Balanced / Quality / Battery** presets.
- **Scalability & burst control:** World Resolution scaling (50–100% with native-resolution HUD), configurable per-frame chunk upload budget (immediate player edits bypass the cap), per-frame particle limit, pre-spawn particle filters, particle frustum culling, native **Cull Leaves**, sky/weather/beacon toggles, and separate block-entity and decorative-entity render distances.
- **Visual clarity, camera & QoL:** Lightmap-bypass **Fullbright** (with keybind), server-fair **Granular Fog** (always preserves Blindness and Darkness), **Clear Void**, **Menu Background Blur** skip, **Smooth Zoom**, **View Bobbing** modes (`Full`, `Hand Only`, `Off`), **Low Fire / Low Shield**, overlay toggles, bake-time 2D item model hairline-gap fix, and frame-fenced **Async Screenshots** with optional native OS clipboard copy.
- **Fast reloads & diagnostics:** **No-Overlay Pack Reload**, **Fadeless**, **Fast Language Reload**, **Force Close Loading Screen**, **Async Pack Scan**, **Skip Pack Version Warnings**, on-disk shader and pipeline caches, incremental world-load pipeline warm-up, F3 VRAM + rolling average / 1% low frame-time stats, one-click privacy-sanitized **Copy Diagnostics**, and plain-English startup failure guidance.
- **Settings UI v2:** Five organized tabs (**Video**, **Graphics**, **Performance**, **Visuals & QoL**, **System**) with collapsible groups, live active-override summaries, mod-alias search, modified-from-default dots, and per-option / per-page reset to platform defaults.

## Download

Release [v1.6.0+1.21.11](https://github.com/rvyyv-n/voolkan/releases/tag/v1.6.0%2B1.21.11):

| File | What it is |
|---|---|
| [`voolkan-1.6.0+1.21.11.jar`](https://github.com/rvyyv-n/voolkan/releases/download/v1.6.0%2B1.21.11/voolkan-1.6.0%2B1.21.11.jar) | The mod. Drop it into your Fabric `mods` folder. |
| [`voolkan-1.6.0+1.21.11-sources.jar`](https://github.com/rvyyv-n/voolkan/releases/download/v1.6.0%2B1.21.11/voolkan-1.6.0%2B1.21.11-sources.jar) | Corresponding source archive (LGPL-3.0). |

Requirements:
- **Minecraft 1.21.11** and **Fabric Loader** (`0.14.14+`; tested with `0.18.4`). Required Fabric API modules and LWJGL/MoltenVK natives are bundled inside the mod jar.
- **Windows:** 64-bit Windows with a GPU and driver supporting Vulkan 1.2 (works with or without `VK_KHR_dynamic_rendering`).
- **macOS:** Apple Silicon (M1 or later; Intel Macs are untested) using Prism Launcher or the official Minecraft Launcher (for `-XstartOnFirstThread`).

## Tested hardware

- **Windows (legacy `VkRenderPass` path):** AMD Radeon R7 350 (GCN 1, Vulkan 1.2.178)
- **Windows (modern `VK_KHR_dynamic_rendering` path):** NVIDIA GeForce RTX 2060 SUPER, NVIDIA GeForce RTX 3060 Ti
- **macOS (Apple Silicon / MoltenVK):** Apple M3 MacBook Air (macOS Tahoe 26.6.2, MoltenVK 1.2.6 / Vulkan 1.2.261) and Apple M5 MacBook Air

## Compatibility

voolkan replaces Minecraft's OpenGL renderer and declares `provides: vulkanmod`, so mods that replace the renderer, depend on OpenGL/Sodium internals, or hook vanilla window fullscreen management do not work with it:

- **VulkanMod:** incompatible (do not install both; voolkan provides `vulkanmod`).
- **Cubes Without Borders / Borderless Mining:** incompatible. Use voolkan's built-in borderless fullscreen mode instead.
- **Sodium / Embeddium:** incompatible. voolkan has its own chunk mesher and upload budgeting.
- **Iris / Oculus:** incompatible (they depend on OpenGL GLSL pipelines and Sodium).
- **OptiFine / Canvas:** incompatible.
- **Optional companion:** Not Enough Vulkan.

The full list, including mods that break on 1.21.11 and recommended companions, is in [`docs/compatibility.md`](docs/compatibility.md).

## Documentation

- **Build & development setup:** [`docs/dev-setup.md`](docs/dev-setup.md)
- **Mod compatibility:** [`docs/compatibility.md`](docs/compatibility.md)
- **Settings presets:** [`docs/presets.md`](docs/presets.md)
- **Documentation index:** [`docs/README.md`](docs/README.md)
- **Code conventions & contributing:** [`docs/conventions.md`](docs/conventions.md)

## License and credits

voolkan is licensed under **LGPL-3.0** (see [`LICENSE`](LICENSE)). It is an unofficial, independent fork of [VulkanMod](https://github.com/xCollateral/VulkanMod) by **xCollateral and contributors**, whose original copyright notices are preserved. voolkan is not affiliated with or endorsed by the VulkanMod authors, Mojang, Microsoft, or FabricMC. It also bundles Fabric API modules and LWJGL; full third-party notices and licenses are in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`licenses/`](licenses/).
