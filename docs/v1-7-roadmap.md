# voolkan — Post-v1.6 Roadmap (v1.7 & Minecraft 26.1.2)

Self-contained execution roadmap for autonomous build passes on Linux (RTX 3060 + headless Sway/Vulkan + Temurin JDK 21) and Windows/macOS handoffs.

## Current Baseline & Branching Rules

- **Latest release:** `v1.6.0+1.21.11` shipped.
- **Merged into `main` on 2027-01-02:**
  - **PR #12 (`origin/feat/v1-6-1-perf-fixes`):** Per-frame swapchain depth, valid `shaderc` target env + native-heap includer, in-order `copyImageToBuffer`/`downloadTexture`, mid-frame `flushCmds` pass preservation + main-pass reuse barriers, resource/FBO/view/pipeline leak fixes, `MemoryManager` inter-frame free staging, `DeviceMappableMemory` coherent/flush handling, un-gated draw coalescing & zero-alloc `PipelineState`, `ItemModelGapFix` span merging, `AsyncScreenshotManager` zero-`byte[]` copy + in-place swizzle, `oldSwapchain` recreation, cross-platform persistent `DescriptorSets` caching + lazy/folded clears + direct-write/ringed UBOs, hardware `VK_FILTER_NEAREST` terrain fast path, VMA `AUTO_PREFER_DEVICE` spillover, and VRAM-tiered `StagingBuffer` sizing (16/32/64 MB).
  - **PR #13 (`origin/setup/docs-refresh`):** Docs & Modrinth listing refresh for v1.6.0 (`Fabric Loader 0.17.3+` documented).
- **Branch base rule for Phase 1:**
  - After the testing PR merges, cut `feat/v1-7-phase-1` from updated `origin/main`. The Linux tooling and setup notes ship together.
  - Never commit or push directly to `main`. Follow `AGENTS.md` LGPL-3.0 modification notice rules on every modified file under `src/main/java/net/vulkanmod/` and zero AI attribution in commits/code/PRs.

## Phases at a Glance

| Phase | Target | Focus | Effort | Overnight Linux RTX 3060 E2E? | Status |
|---|---|---|---|---|:---:|
| **Phase 0.5** | Testing infrastructure | Reliable gameplay benchmarks, visual checks and regression reports | M | Yes | Verified on Linux |
| **Phase 1 (Wave 1)** | `v1.6.2` / `v1.7` | Linux `Platform`/Wayland fixes, staging-proportional `ChunkUploadBudget`, scoped `DescriptorSets` epoch, `IndirectBuffer` fixes, JUnit 5 suite + CI, cross-platform test-world & benchmark integration | S–M | **Yes — 100% E2E** | After Phase 0.5 |
| **Phase 2 (Wave 2)** | `v1.7` | Desktop & iGPU perf unlocks (`inlineImageUploads`, offscreen FBO batching, narrow barriers), verified dead-code/mixin/resource sweep, `VkGpuDevice`/`VkSampler`/`copyToBuffer`/`fabric.mod.json` fixes, `CloudRenderer` leak fix, conservative iGPU/shared-memory `AreaBuffer`/`DrawParametersBuffer` trim, generalized Linux Vulkan validation runner | M | **Yes — 100% E2E** | Planned |
| **Phase 3 (Wave 3)** | `v1.7` / `1.21.11` LTS | Chunk-meshing GC/copy cuts (`RenderRegionBuilder`/`BiomeData`/`TerrainBuilder`) for laptop/iGPU 1% lows, Linux/Windows `PowerSource` + `DiagnosticsReport` sync + `-Dvoolkan.debugLabels=true`, post-PR-#12 `VulkanPerfOpts` gate consolidation & hotspot decomposition | M | **Mostly E2E** (Windows power probe verified on Windows) | Planned |
| **Phase 4** | `26.1.2` | Cut `1.21.11/stable` LTS, port `main` to Minecraft 26.1.2 (JDK 25, Gradle 9.4, Loom 1.15, Blaze3D + FRAPI rewrite per `docs/mc-26-plus.md`), verify via carried-over JUnit 5 + RTX 3060 harness | L | **Yes — compile + RTX 3060 smoke** (Windows/iGPU/Mac manual) | Planned |

### Target Hardware & Strategy Decisions
- **Broad hardware priority:** Optimize across **Intel UHD / laptop iGPUs** (shared RAM, CPU/WDDM-bound), **modern desktop GPUs** (NVIDIA RTX 3060+, AMD RX), **Apple Silicon / MoltenVK**, and keep **legacy Vulkan 1.2 (`VkRenderPass`)** compatibility clean without taking high-risk 2 GB-only hacks.
- **No 1.21.x backports (1.21.1–1.21.8):** 1.21.5 rewrote Blaze3D and 1.21.6–1.21.11 overhauled `GuiRenderer`/`LevelRenderState`/`FogRenderer`; backporting would require >60 mixin rewrites and a separate renderer. Keep `1.21.11` as LTS (`1.21.11/stable`).
- **Land Phases 1–2 (and Phase 3 as desired) before Phase 4 (`26.1.2`):** Avoids porting verified dead code (`MLightTexture`, `VkGlProgram`, `VkGpuDevice` dead GL cache) and carries JUnit 5 + the RTX 3060 benchmark harness into the 26.1.2 port.
- **Parked / low-priority items:**
  - `AreaBuffer` live compaction (`moveUsedSegments`): medium-high visual-corruption risk and mainly useful for 2 GB VRAM fragmentation; parked unless demand warrants it.
  - Rebuilding `tools/profiles/r7-350.json` from `docs/gpu/r7-350/vulkaninfo.json`: optional legacy-regression maintenance only, not blocking Phase 2.
  - Minecraft 26.2+ architecture spike (legacy `VkRenderPass` still differentiates on older GPUs lacking `VK_KHR_dynamic_rendering`/`VK_KHR_push_descriptor`), occlusion culling, and batched section uploads remain parked until after 26.1.2.
- **Owner-confirmed hygiene item (do NOT delete without explicit owner confirmation):** 7 personal Windows Modrinth modpack scripts in `tools/` (`compare-profiles.py`, `find-ht1-slugs.py`, `find-modern-slugs.py`, `mirror-modpack.py`, `package-modpack.py`, `populate-all-mods.py`, `query-missing-mods.py`) contain hardcoded local `C:\Users\rayyan\...` paths and are unreferenced by the build or `docs/README.md`. Delete only when explicitly confirmed by the owner.

---

## Phase 0.5: Testing infrastructure [Verified on Linux]

**Goal:** Establish repeatable evidence before changing renderer performance. Extend the existing [Linux GPU runner](linux-gpu-smoke.md) on the RTX 3060. Keep controls development-only and isolate writes in disposable world copies. The rolling HUD covers at most 512 frames. Use the measured intervals below for comparisons.

### Implementation order and acceptance

1. **Reliable runs.** Default to 1920×1080, with 1280×720 for quick checks only. Keep 16 chunks, 100% world scale, readable Mini HUD, tutorial off, VSync off and FPS uncapped. No other profiles. Verify actual resolution, focus, GPU, active render path and world readiness. Separate Gradle startup, world load and shader warmup from the timed interval. Keep a hard timeout. Fail on hangs, crashes, invalid captures, lost focus or missing evidence, including Xvfb timeouts. Use Xvfb for correctness only. Investigate the Sway DRM warning and document its measured impact or remaining uncertainty. Close cleanly and track owned processes by saved PID.
2. **Three gameplay checks.** Use the same local world snapshot (HudTest is available), spawn, weather, time and camera. Measure a stationary view, then a repeatable flight into new chunks with a camera turn. Finish with a block change and verify the updated scene. Prove movement and interaction happened using game state and screenshots. Keep action, GPU, resolution and render path visible in captions. No broad scenario suite.
3. **Whole-run data.** Record raw frame times for each measured segment, duration, frame count, mean FPS, 1% and 0.1% lows, p95/p99 frame times and stutter counts with definitions. Include CPU, RAM, GC, GPU utilization, clocks, temperature, power, VRAM, chunk and shader activity. Identify unavailable counters explicitly. Save machine-readable data and a self-contained interactive HTML report with timelines and screenshots. Keep capture overhead out of performance samples.
4. **Regression checks.** Compare matched builds of voolkan with three runs per build and medians. Flag provisional changes of −5% average FPS, −10% 1% lows, +100 MB peak VRAM or +10% p99 frame time. Calibrate against repeat variance before enforcing performance thresholds. Flag new Vulkan validation errors when validation is enabled and distinguish missing coverage. Compare fixed camera frames with animated regions and HUD masked, retain originals and difference images, and reject blank or corrupt output. Never silently replace a reference.
5. **Verify and hand off.** Exercise the 1080p flow and 720p quick check, compare repeated runs, test failure detection with controlled fixtures, inspect real captures, run the build and repository checks and verify no owned processes remain. Record results, limitations and reproducible commands here and in STATUS.md. Keep test artifacts out of Git.

### Verification record · 2027-01-02

The [Linux GPU harness](linux-gpu-smoke.md) completed the three checks on HudTest at 1080p and a 720p development check. The 720p run exposed counter initialization inside the first interval. Calibration below uses the corrected 1080p probe with counters initialized before the teleport, all 1,057 chunks loaded and inactivity throttling restricted to minimized windows. The server confirmed the 544-block flight and gold placement. The captures show a readable HUD, the changed view and the stone-to-gold transition.

Six completed 1080p launches alternated between two groups of three on identical compiled voolkan classes (hash prefix 1d3b592eac25), resources, probe and snapshot (d9195f9e9728). NVIDIA RTX 3060, Dynamic, Sway, JDK 21.0.13.1. The 128,363 measured frames exclude startup, warmup, captures and settling. No completed run was discarded. Two interrupted batch launches had no complete evidence and were excluded. Validation was off for the calibration.

| Whole-run median | Reference | Repeat | Change |
|---|---:|---:|---:|
| Mean FPS | 743.72 | 723.24 | −2.75% |
| 1% low FPS | 84.20 | 74.91 | −11.03% |
| p99 frame time | 6.83 ms | 6.87 ms | +0.60% |
| Peak device VRAM | 1,321.14 MB | 1,267.07 MB | −54.07 MB |

The 1% low crossed the review threshold on identical code. Whole-run mean FPS ranged from 502.62 to 969.24 with variable competing host load. Keep thresholds advisory and recalibrate on a quiet host before gating. All nine visual comparisons were below 0.057% changed pixels in the unmasked area. Each completed launch logged one Sway DRM warning before world readiness. Its timing cost remains unknown.

Reproduce with `./tools/run-linux-smoke.sh --display wayland --world HudTest --seconds 180` and repeat with `--resolution 720` for a quick check. Use the explicit three-per-group comparison command in the linked guide. JDK 21 wrapper build, `python3 tools/check-repo.py` and all 11 offline smoke tests passed. The separate optional `--linerefs` audit found 29 pre-existing historical references out of date. Windows and macOS remain manual.

**Concept only, deferred:** A future test could compare vanilla, Sodium, upstream VulkanMod and voolkan on matched workloads. Do not build, download or run competitor integrations in Phase 0.5.

---

## Phase 1 (Wave 1): Linux Correctness, High-ROI Fixes & Automated Verification Harness [After Phase 0.5]

**Goal:** Fix all P0 Linux, 2 GB VRAM staging, descriptor-invalidation, and indirect-buffer bugs, establish a permanent JUnit 5 + CI test suite, and reuse the Phase 0.5 harness so every subsequent phase has hard A/B numbers.

**Suggested lead:** Gemini Neon High (builder) with GPT-6.3 Astra Medium/High or Gemini Neon XHigh pre-PR review.
**Environment:** Linux server with Temurin JDK 21 (`$HOME/.local/jdks/temurin-21`), RTX 3060 (`/dev/nvidia0`, Vulkan 1.4), and headless Sway/Vulkan (see `docs/linux-gpu-smoke.md`). Reserve Xvfb for correctness checks.

### Tasks

#### 1.1 Fix Linux `Platform` Android Misdetection, Wayland CSD Regression & Headless Dialog Guard (S)
- **`src/main/java/net/vulkanmod/config/Platform.java` (lines ~32–48, 94–96):**
  - When `XDG_SESSION_TYPE` is `null`/empty (under `Xvfb`, SSH, containers, `startx`, minimal WMs), `determineLinuxDisplayServer()` currently returns `GLFW_ANY_PLATFORM`, causing `Platform.isAndroid()` to return `true` and logging `"Selecting Platform: ANDROID"`.
  - Fix: on Linux when `XDG_SESSION_TYPE` is unset/unknown, inspect `WAYLAND_DISPLAY` (honoring `CONFIG.useWayland`) and `DISPLAY` -> return `GLFW_PLATFORM_X11` when `DISPLAY` is set. Never treat `GLFW_ANY_PLATFORM` as `isAndroid()` without positive Android detection (e.g. `java.vendor` / Android system properties / `/system/build.prop`).
- **`src/main/java/net/vulkanmod/mixin/window/WindowMixin.java` (lines ~89–90, 260):**
  - Preserve the GNOME/Weston/Generic Wayland `GLFW_DECORATED = GLFW_FALSE` workaround when exiting fullscreen back to windowed mode instead of unconditionally setting `GLFW_DECORATED = GLFW_TRUE`.
- **`src/main/java/dev/voolkan/compat/VulkanStartupFailure.java` (lines ~49–65):**
  - Auto-skip blocking `TinyFileDialogs` popups when `CI=true` (in addition to `-Dvoolkan.noStartupDialog=true` and `java.awt.headless=true`).
- **`src/main/java/net/vulkanmod/config/video/VideoModeManager.java` (lines ~101, 148):**
  - Guard `glfwGetVideoMode(monitor) == null` and empty/null `monitors` buffers against `NullPointerException` on virtual/headless outputs.
- **LGPL rule:** Add/preserve the `Modified by the voolkan project` header notice on any modified upstream `net.vulkanmod` file.

#### 1.2 Align `ChunkUploadBudget` Byte Ceilings with PR #12's 16/32/64 MB `StagingBuffer` Tiers (S)
- **`src/main/java/dev/voolkan/render/ChunkUploadBudget.java` (lines ~32–34, 67):**
  - Replace hardcoded `AUTO_BYTE_BUDGET = 8 MB`, `AUTO_BACKLOG_BYTE_BUDGET = 16 MB`, and `STAGING_SAFETY_BYTES = 24 MB` (which overflow PR #12's 16 MB `StagingBuffer` on <=2.5 GiB GPUs like the R7 350 and force synchronous `vkWaitForFences` stalls).
  - Scale auto/backlog/safety byte ceilings proportionally from live `StagingBuffer` capacity (e.g., 25% / 50% / 65% of staging buffer size, with sensible floors so 64 MB GPUs stay fast and 16 MB GPUs never exceed staging headroom).
  - Keep a pure-Java helper method (`computeBudgets(long stagingSizeBytes)` or equivalent) so JUnit 5 tests cover 16 MB, 32 MB, and 64 MB tiers deterministically.

#### 1.3 Scope `DescriptorSets.bumpResourceEpoch()` to Descriptor-Bindable Buffers Only (S)
- **`src/main/java/net/vulkanmod/vulkan/memory/MemoryManager.java` (lines ~295, 309, 317) & `Buffer.java` / `BufferInfo`:**
  - Record whether a buffer's Vulkan usage flags include any descriptor-bindable usage (`VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT | VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_UNIFORM_TEXEL_BUFFER_BIT | VK_BUFFER_USAGE_STORAGE_TEXEL_BUFFER_BIT`).
  - Only call `DescriptorSets.bumpResourceEpoch()` when freeing descriptor-bindable buffers, `VulkanImage`s, or swapchain views — NOT when freeing vertex/index `AreaBuffer`s, `StagingBuffer`s, `CloudRenderer` VBOs, or `IndirectBuffer`s.
  - Verify descriptor cache epoch increments on UBO/SSBO/image free and stays unchanged on vertex/index/staging/indirect free.

#### 1.4 Fix `IndirectBuffer` `TRANSLUCENT` Submission, Fence Stall & Non-Coherent Copy (S)
- **`src/main/java/net/vulkanmod/render/chunk/WorldRenderer.java` (line ~436, ~162):**
  - Call `indirectBuffer.submitUploads()` for `TRANSLUCENT` as well as `CUTOUT` (since `TRIPWIRE` remaps to `TRANSLUCENT` and `LevelRendererMixin` invokes `SOLID`, `CUTOUT`, `TRANSLUCENT`).
  - Lower `IndirectBuffer` initial `BAR_MEM` allocation from 1 MB per frame to 128 KB (growing cleanly on demand) to save 256 MB BAR headroom on R7 350.
- **`src/main/java/net/vulkanmod/vulkan/memory/buffer/IndirectBuffer.java` (lines ~53–54, 78–80):**
  - Route `recordCopyCmd(long srcPtr, int size)` through `MemoryType.copyToBuffer` (or explicit VMA flush when non-coherent mappable memory is active).
  - Submit async via semaphore (`submitCommands(commandBuffer, true)` or matching non-blocking path) instead of blocking the CPU fence on `Synchronization.waitFences()` where safe; verify zero Vulkan sync hazards in both dynamic and legacy paths.

#### 1.5 Add Permanent JUnit 5 Suite (`src/test/java`) & Wire CI (S)
- **`build.gradle`:** Add JUnit 5 (`org.junit.jupiter:junit-jupiter`) and `useJUnitPlatform()` so `./gradlew test --no-daemon` runs cleanly on JDK 21.
- **`src/test/java/dev/voolkan/...`:** Add focused unit tests covering:
  - `Platform` Linux display-server & non-Android detection (unset `XDG_SESSION_TYPE` + `DISPLAY`, Wayland vs X11, `useWayland`).
  - `ChunkUploadBudget` dynamic byte ceilings across 16 MB, 32 MB, and 64 MB staging sizes.
  - `DescriptorSets` bindable-usage classification / epoch-bump gating.
  - `IndirectBuffer` initial sizing & render-type upload coverage.
  - Pure-Java core invariants (`RenderPath`, `FrameLimiter`, `DiagnosticSanitizer`, `PipelineState` key equality/hash, `StagingBuffer.selectDefaultSize` tiers if on PR #12 base).
- **`.github/workflows/build.yml`:** Remove the stale "Local-only fork" header comment, run `./gradlew build test --no-daemon` (or `./gradlew check`), and run `python3 tools/check-repo.py`.

#### 1.6 Cross-platform test world and integration (S/M)
Reuse Phase 0.5 instrumentation and reports. Only implement remaining integration gaps below.
- **`tools/make-test-world.py`:** Python 3 stdlib port of `tools/make-test-world.ps1` using the exact same Mojang `server-1.21.11.jar` (SHA1 `64bb6d763bed0a9f1d632ec347938594144943ed`) with `--accept-eula` (never auto-accepting EULA without explicit flag).
- **Opt-in dev benchmark/auto-quit JVM properties (zero runtime overhead when unset):**
  - `-Dvoolkan.autoQuitSeconds=N`: cleanly calls `Minecraft.getInstance().stop()` after N seconds so `Vulkan.cleanUp()` and pipeline/shader cache saves execute normally (instead of SIGTERM/SIGKILL aborts).
  - `-Dvoolkan.benchOut=<path.json>`: on clean shutdown, writes structured JSON with active GPU, render path (`dynamic` vs `legacy`), `FrameTimeTracker` summary (sample count, avg/p95/p99 ms, 1% low FPS), VMA VRAM usage, `ShaderBinaryCache` hits/misses, and `PipelineWarmup` ms.
  - `-Dvoolkan.benchScreenshot=<path.png>`: captures a frame via `AsyncScreenshotManager` before auto-quit so visual output can be inspected directly.
- **In-world evidence for every gameplay test:** Use the local screenshot profile (1920x1080 by default or 1280x720 for quick checks, readable GUI scale, tutorial off, top-left Mini HUD, F2 capture without desktop borders) and verify FPS, frame time, 1% low and memory usage are readable in the saved image. After shader warmup, walk or fly a repeatable route into new chunks, turn the camera and interact with a block. Capture movement and the result of the interaction. Caption each shot with the action, GPU, resolution and render path. Save F3 separately with only FPS, game version and system specs enabled in the debug profile. Report startup separately from warmed-up performance and use the full measured run for comparisons.
- **`tools/run-linux-smoke.sh`:** Support passing `--render-path dynamic|legacy`, `--auto-quit N`, `--bench-out <path>`, `--screenshot <path>`, and `--matrix` (running Dynamic, Legacy, 75% world scale, and warm second launch sequentially on RTX 3060, checking exit code 0, non-zero frames, valid JSON, and zero leaked `KnotClient`/`GradleDaemon`/`Xvfb` processes).
- **Wire `loom.runs.client` / `gradlew` arg passthrough cleanly** so `-Dvoolkan.*` flags passed to `run-linux-smoke.sh` reach the `KnotClient` JVM reliably.

### Phase 1 Autonomous E2E Acceptance Gates (All Must Pass Before Handoff)
1. **Compile & unit tests:**
   ```bash
   JAVA_HOME="$HOME/.local/jdks/temurin-21" ./gradlew build test --no-daemon --console=plain
   ```
   Must pass with 0 errors and all JUnit 5 tests green (0 skipped).
2. **Repo integrity checks:**
   ```bash
   python3 tools/check-repo.py
   ```
   Must pass with 0 missing LGPL notices and 0 missing `en_us.json` keys.
3. **Live Linux RTX 3060 E2E smoke & benchmark verification:**
   - Run `./tools/run-linux-smoke.sh` in **both** `dynamic` and `legacy` render paths with graceful `-Dvoolkan.autoQuitSeconds`, `-Dvoolkan.benchOut`, and `-Dvoolkan.benchScreenshot` (including in-world run if `test-world/HudTest` or `test-world/voolkan-test` exists or `--accept-eula` was approved by the user; otherwise title-screen + warm-launch verification).
   - Confirm:
     - `Platform` reports Wayland on Sway and X11 on Xvfb.
     - Clean shutdown (exit code 0, `Vulkan.cleanUp()` reached, pipeline/shader cache written).
     - Benchmark JSON populated with real GPU (`RTX 3060`), active render path, and frame-time metrics; screenshot PNG visually inspected (not blank/corrupted).
     - Warm second launch shows shader/pipeline cache hits.
     - Zero leaked `KnotClient`, `GradleDaemon`, or `Xvfb` processes after exit.
4. **Independent pre-PR review:** Delegate diff + test output + bench evidence to GPT-6.3 Astra (Medium/High) or Gemini Neon (XHigh). Fix all genuine defects, re-run Gates 1–3, and commit cleanly per logical step on `feat/v1-7-phase-1` (do not push or merge to `main` unless asked).

---

## Phase 2 (Wave 2): Desktop & iGPU Perf, Dead-Code Sweep, Spec/Compat Fixes & Linux Validation [Planned]

*Depends on: Phase 1 (uses the JUnit 5 + RTX 3060 A/B benchmark harness).*

1. **Un-gate desktop & iGPU `inlineImageUploads()`, offscreen FBO batching & narrow fragment barriers (S/M):** Lift Apple-only gates in `MacPerfOpts.java`, `VulkanImage.java`, `SpriteUpdateUtil.java`, `VkCommandEncoder.java`, and `GuiRendererMixin.java` — cuts per-frame `vkQueueSubmit`/semaphore overhead on Windows WDDM, Intel UHD iGPUs, and Linux desktops. A/B benchmark in both Dynamic and Legacy modes on RTX 3060.
2. **Verified dead-code, dead-mixin & unused-resource sweep — zero behavior change (S):** Remove `MLightTexture` (and unregister from `vulkanmod.mixins.json`), dead GL caches in `VkGpuDevice`, `VkGlProgram`, `ManualUBO`, `Page`, `TextureHelper`, `DefaultFluidRenderers`, `AccessChunkRendererRegion`, `Drawer` dead native `memAllocLong(1)` allocations, `Vulkan.immediateCmdBuffer`/`immediateFence`, `DeviceManager.getRequiredExtensions()` + duplicate `sType`, `Device` unused OSHI imports/`getVkVer()`, `Renderer.waitForSwapChain()`, `BuildTask` dead helpers, `VulkanImage.IMAGES` write-only map/`hasStencilComponent()`/`reductionMode`, `Options` legacy wrappers, `WindowMixin.prevWidth/prevHeight`, stale `voolkan.disableShaderOptsMac` in `DiagnosticsReport`, `UpdateChecker` no-op stub, unused `vlogo.png`, `blit.vsh`/`blur.vsh`, `terrain_earlyZ.json`, unused `yarn_mappings` in `gradle.properties`, and verified-unused lang keys.
3. **Blaze3D/Vulkan spec & mod-compat fixes (S):** Implement real `VkGpuDevice.getMaxSupportedAnisotropy()` + `SamplerManager`/`VkSampler` feature/limit clamping, fix `VkSampler` signed-byte `maxLod` & `getMaxLod()` returning `OptionalDouble`, implement `VkCommandEncoder.copyToBuffer()` (fixing `USAGE_COPY_SRC` check), update `fabric.mod.json` `fabricloader` floor to `>=0.17.3` + non-self-conflicting `"breaks"` for incompatible renderers.
4. **`CloudRenderer` leak fix (S):** Close `NativeImage.read(inputStream)` cleanly (`CloudRenderer.java:310-318`) and eliminate double `cloudBuffer.close()` (`CloudRenderer.java:99-103`).
5. **Conservative shared-memory / iGPU efficiency trim (S):** Share render-thread `sectionIndices`/`masks` scratch arrays (`DrawBuffers.java:51-52`), shrink `DrawParametersBuffer` from 4 to 3 active layers (or lazy-allocate for empty sky/void regions), and swap `SOLID`/`CUTOUT` sizing when `uniqueOpaqueLayer == false`. Keep `AreaBuffer` initial sizing conservative and verify on RTX 3060 that fast chunk streaming does not increase reallocation spikes.
6. **Generalized Linux Vulkan validation runner (S/M):** Port `summarise-vk-log.ps1` + `smoke-run.ps1` to Python (`tools/linux-validation-smoke.py`) supporting a git-ignored user-space Linux LunarG Vulkan SDK (`VK_ADD_LAYER_PATH`) for zero-VUID validation across both Dynamic and Legacy render paths on RTX 3060 (keep R7-specific profile refresh optional/parked).

---

## Phase 3 (Wave 3): Stutter Cuts, Laptop Power/Diagnostics & Gate Consolidation [Planned]

*Depends on: Phase 2.*

1. **Main-thread chunk-meshing GC & copy reduction (M):** Move `BiomeData` scratch arrays to worker-owned `BuilderResources`, cut redundant `TerrainBuilder` index/facing allocations for `TRANSLUCENT`/`TRIPWIRE`/`SOLID`, and reduce neighbor full-section copy overhead in `RenderRegionBuilder` (clean-room, zero Sodium code). Benchmark world-load/fly 1% lows — high payoff on laptop CPUs paired with Intel UHD iGPUs.
2. **Cross-platform `PowerSource`, `DiagnosticsReport` v1.6 sync & `-Dvoolkan.debugLabels=true` (S):** Add `LinuxPowerSource` (`/sys/class/power_supply`), `WindowsPowerSource` (`Kernel32` `GetSystemPowerStatus`) to unlock Battery FPS Cap across laptops, bring `DiagnosticsReport` up to date with v1.6 toggles + mod count, and add `-Dvoolkan.debugLabels=true` for RenderDoc captures without full validation layers.
3. **Post-PR-#12 gate consolidation & hotspot decomposition (M):** Collapse now-always-on `TileGpuOpts`/`MacPerfOpts` duplicate branches into `VulkanPerfOpts` (once PR #12 is verified across desktop/iGPU/Mac) and modularize `AsyncScreenshotManager` / `PipelineWarmup`.

---

## Phase 4: Minecraft 26.1.2 Port [Planned]

*Depends on: cutting `1.21.11/stable` LTS after Phases 1–2 (and Phase 3 if desired).*

- Follow `docs/mc-26-plus.md`: install user-scoped JDK 25 on the secondary SSD, upgrade Gradle 9.4 + Loom 1.15 (`net.fabricmc.fabric-loom`, unobfuscated Mojang mappings), port `vulkan`/`config` -> Blaze3D mixins & `render.engine` -> FRAPI -> chunk/light classes, and validate end-to-end with the carried-over JUnit 5 suite and RTX 3060 Linux benchmark harness before R7/Mac hardware rounds.
