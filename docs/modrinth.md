# Modrinth listing

Mirrors the live Modrinth project configuration and Markdown description for `voolkan` (`1.6.0+1.21.11`, as of 2026-12-27).

## Project fields

| Field | Value |
|---|---|
| Name | voolkan |
| Slug | `voolkan` |
| Summary (max 256 chars) | Vulkan renderer with Apple Silicon Mac support, performance improvements, quality-of-life features and older GPU support. Based on VulkanMod. |
| Categories | Optimization, Utility |
| Environment | Client (`client_side: required`, `server_side: unsupported`) |
| Loader | Fabric (`0.17.3+`; tested on `0.18.4`) |
| Game version | `1.21.11` |
| Licence | `LGPL-3.0-only` (`https://github.com/rvyyv-n/voolkan/blob/main/LICENSE`) |
| Source | `https://github.com/rvyyv-n/voolkan` |
| Issues | `https://github.com/rvyyv-n/voolkan/issues` |
| Wiki / Discord / donations | empty (no voolkan Discord or donation page; do not link VulkanMod's) |
| Icon | `icon.png` in the repo root |
| Featured gallery banner | `docs/gallery/voolkan-banner.png` (regenerable via `python tools/build-banner.py`) |
| Target visibility | Public (`requested_status: approved`) |
| Featured release | `1.6.0+1.21.11` (`voolkan-1.6.0+1.21.11.jar`) |
| Version relations | Incompatible: VulkanMod, Sodium, Iris, Cubes Without Borders, Borderless Mining. Optional: Not Enough Vulkan. |

## Content disclosures

| Disclosure | Setting | Details |
|---|---|---|
| Contains AI-generated content | On | `Code` and `Text` ticked; `Assets` not ticked; explanation currently empty. |
| Contains derivative content | On | Name: `VulkanMod` · Link: `https://modrinth.com/mod/vulkanmod` |
| All other disclosures | Off | External system interactions deliberately off: battery check and clipboard copy are expected feature behaviour per Modrinth's disclosure FAQ. |

Derivative content explanation (verbatim):

> Fork of VulkanMod 0.6.8+1.21.11 (LGPL-3.0) by xCollateral and contributors, which provides the Vulkan renderer itself. voolkan adds an automatic fallback to a repaired VkRenderPass path for Vulkan 1.2 GPUs without VK_KHR_dynamic_rendering (such as the AMD Radeon R7 350), Apple Silicon macOS support through MoltenVK, frame pacing and present mode options, a chunk upload budget, shader and pipeline caches, visual and quality-of-life settings, and a reorganised settings screen.

## Versions on Modrinth

| Version | Notes |
|---|---|
| `1.0.0+1.21.11` | Initial public release on Modrinth. |
| `1.5.0+1.21.11` | Changelog edited on Modrinth: heading `"Telemetry, diagnostics & crash guidance"` became `"Diagnostics & crash guidance"`, and `"frame-pacing and telemetry tools"` became `"frame-pacing and diagnostics tools"`. |
| `1.6.0+1.21.11` | Uploaded 2026-12-27 with the same version relations as `1.5.0+1.21.11`. |

## Description (Markdown)

```markdown
<p align="center"><img src="https://cdn.modrinth.com/data/K8M1fo7I/images/24393f4f8676a3aed60077f5220e5e7d16bc5af2.png" alt="voolkan banner" width="100%"/></p>

voolkan is an unofficial LGPL-3.0 fork of [VulkanMod](https://modrinth.com/mod/vulkanmod) ([GitHub](https://github.com/xCollateral/VulkanMod)) for Minecraft 1.21.11 on Fabric. It is not affiliated with or endorsed by the VulkanMod authors, Mojang, Microsoft, or FabricMC.

## What VulkanMod already provides

VulkanMod (by xCollateral and contributors) provides the core Vulkan rendering engine that replaces Minecraft's OpenGL renderer, along with its multi-threaded chunk builder, culling options, and settings screen. voolkan is based on VulkanMod 0.6.8+1.21.11 (commit `7f69043`).

## What voolkan adds (as of v1.6.0+1.21.11)

### Older Windows GPUs
- Automatic legacy render path: falls back to a repaired `VkRenderPass` path on Vulkan 1.2 GPUs that lack `VK_KHR_dynamic_rendering` (such as AMD GCN 1 cards), which upstream VulkanMod 0.6.8 does not start on. You can also choose Auto, Dynamic, or Legacy manually in settings.

### Apple Silicon macOS (MoltenVK)
- Full Vulkan portability setup (`VK_KHR_portability_subset`) with macOS-specific renderer and unified-memory tuning.
- Notch-safe borderless fullscreen by default, plus an optional native macOS fullscreen Space mode.
- Live Reduce Resolution toggle that switches between full Retina and 1x logical resolution without restarting.
- Optional Battery FPS Cap on MacBooks that limits framerate when running on battery power (off by default, or enabled via the Battery preset).

### Frame pacing, scaling, and caches
- Present Mode selector (Auto, Immediate, Mailbox, FIFO, FIFO Relaxed) alongside a precise frame-rate limiter, configurable render queue size, and swapchain image count.
- Dynamic FPS controls: background FPS cap, Minimized Render Pause (skips GPU rendering while keeping game ticks and networking active), and Background Volume dimming.
- World Resolution scaling (50% to 100% for the 3D world while keeping menus and HUD at native resolution) and a configurable per-frame chunk upload budget (player block edits still upload immediately).
- On-disk shader and pipeline caches plus incremental world-load pipeline warm-up to reduce first-encounter shader stutters.

### Visual clarity, culling, and quality of life
- Fullbright toggle (with keybind), granular fog controls (terrain, water, lava, Nether, and distance scale; Blindness and Darkness effects are always preserved), Clear Void, and a Menu Background Blur toggle.
- Smooth Zoom (hold key and scroll wheel), View Bobbing modes (Full, Hand Only, Off), Low Fire and Low Shield offsets, and toggles for pumpkin, portal, nausea, and totem overlays.
- Particle Limit, pre-spawn particle filters (self potion swirls, explosion smoke, rain splashes, block break, crit/flame), particle frustum culling, native leaf culling, sky/weather/beacon toggles, and separate distance sliders for block entities and item frames/armor stands.
- 2D item model hairline-gap fix applied during model baking, asynchronous F2 screenshots with optional OS clipboard copy, and faster reloads (background pack reload without the fullscreen overlay, skip splash/title fades, fast language reload, early loading-screen close, async pack scanning, and skip pack version warnings).

### Settings menu and diagnostics
- Five-tab settings screen (Video, Graphics, Performance, Visuals & QoL, System) with collapsible groups, live override summaries, presets (Performance, Competitive, Balanced, Quality, Battery), mod-alias search, and per-option or per-page reset to platform defaults.
- Optional compact Mini-HUD and F3 frame-time readout (average FPS/ms, 1% low, VRAM), one-click privacy-sanitized Copy Diagnostics button, and plain-English startup failure dialogs.

## Requirements

- Minecraft: 1.21.11
- Loader: Fabric Loader 0.17.3 or newer (tested on 0.18.4). Required Fabric API modules and LWJGL/MoltenVK natives are bundled in the mod jar.
- Windows: 64-bit Windows with a GPU and driver supporting Vulkan 1.2 (works with or without `VK_KHR_dynamic_rendering`).
- macOS: Apple Silicon (M1 or later; Intel Macs are untested). Launchers must pass `-XstartOnFirstThread` (Prism Launcher and the official Minecraft Launcher add this automatically).

## Compatibility

Because voolkan replaces Minecraft's OpenGL renderer and declares `provides: vulkanmod`, mods that replace the renderer, depend on OpenGL/Sodium internals, or hook vanilla window fullscreen management are incompatible:

- Incompatible: VulkanMod (do not install both; voolkan provides `vulkanmod`), Sodium / Embeddium, Iris / Oculus, OptiFine, Canvas, Cubes Without Borders, Borderless Mining (use voolkan's built-in borderless fullscreen mode instead).
- Optional companion: Not Enough Vulkan.

See the full [Compatibility Guide](https://github.com/rvyyv-n/voolkan/blob/main/docs/compatibility.md) for details and known 1.21.11 mod notes.

## Tested hardware

- Windows (legacy `VkRenderPass` path): AMD Radeon R7 350 (GCN 1, Vulkan 1.2.178)
- Windows (modern `VK_KHR_dynamic_rendering` path): NVIDIA GeForce RTX 2060 SUPER, NVIDIA GeForce RTX 3060 Ti
- macOS (MoltenVK): Apple M3 MacBook Air, Apple M5 MacBook Air

As a single measured reference run on an Apple M3 MacBook Air (75-mod pack, 16-chunk render distance, VSync off), the game ran at 180 FPS at full Retina (2940x1846) and 250 FPS with Reduce Resolution enabled (1470x923). Results vary by hardware, world, and modpack.

## Bug reports

Report issues on the [GitHub issue tracker](https://github.com/rvyyv-n/voolkan/issues) and include your Copy Diagnostics output (from the settings screen) or `latest.log`.

## License and credits

voolkan is licensed under the [GNU LGPL-3.0](https://github.com/rvyyv-n/voolkan/blob/main/LICENSE). All credit for the base Vulkan renderer goes to xCollateral and the [VulkanMod](https://github.com/xCollateral/VulkanMod) contributors. Upstream copyright notices are preserved, every modified upstream file carries an LGPL modification notice, and the full source code and commit history are available on [GitHub](https://github.com/rvyyv-n/voolkan).

See [THIRD_PARTY_NOTICES.md](https://github.com/rvyyv-n/voolkan/blob/main/THIRD_PARTY_NOTICES.md) (and `licenses/` inside the repository and mod jar) for third-party attributions, including code adapted from Fabric API (Apache-2.0) and early-2024 LGPL-3.0 Sodium light code via VulkanMod, as well as bundled Fabric API modules (Apache-2.0), LWJGL (BSD-3-Clause), MoltenVK (Apache-2.0), Vulkan Memory Allocator (MIT), and Shaderc (Apache-2.0).
```
