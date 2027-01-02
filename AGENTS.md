# voolkan: agent rules

## Start here
Read `STATUS.md` (open work, one page, local checkout) and `docs/v1-7-roadmap.md` (tracked active roadmap for Phases 1–4, available in worktrees too) first. Use the map in `docs/README.md` to open only the one doc you need. Keep `STATUS.md` and `docs/v1-7-roadmap.md` current when an item opens, closes, or changes owner.

## Goal
voolkan is an unofficial, **LGPL-3.0** fork of [VulkanMod](https://github.com/xCollateral/VulkanMod) by xCollateral. It makes Minecraft **1.21.11** run on an **AMD Radeon R7 350** (GCN1, 2 GB VRAM, Windows driver 23.11.1, Vulkan 1.2.178, no `VK_KHR_dynamic_rendering`) by repairing VulkanMod's legacy `VkRenderPass` path, adds stability, FPS, QoL, and low-latency work, and supports **Apple Silicon macOS** via MoltenVK. PvP features live in a separate mod, not here. The plan is `ROADMAP.md` (phases 0-6, milestone `first-world` = a world renders on the R7).

## Base and upstream
- Base = upstream `7f69043` ("Fix typo", tag `upstream-base`) + the `gradle.properties` version bump. It matches the official VulkanMod 0.6.8+1.21.11 release.
- `upstream` remote is read-only. `git log upstream-base..main` = our changes. Keep upstream history intact. See `docs/upstream.md`, `docs/conventions.md`.
- Upstream code stays in `net.vulkanmod`; new voolkan-only code goes in `dev.voolkan`. Changed upstream files get the LGPL modification notice.

## Build, run, test
Use JDK 21 and the Gradle wrapper only (no global Gradle). `JAVA_HOME` = any JDK 21:
- **Linux server (RTX 3060 / Sway):** `$HOME/.local/jdks/temurin-21` (or set `VOOLKAN_JAVA21`).
- **Windows:** `C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot` on the R7 PC, `jdk-21.0.9.10-hotspot` (already the user `JAVA_HOME`) on WAGAY.

```bash
# Linux (build, repo checks, and bounded RTX 3060 smoke tests)
export JAVA_HOME="${VOOLKAN_JAVA21:-$HOME/.local/jdks/temurin-21}"
./gradlew build --no-daemon
python3 tools/check-repo.py
./tools/run-linux-smoke.sh --seconds 45
./tools/run-linux-smoke.sh --display wayland --world HudTest --seconds 180
python3 -B tools/smoke/test_smoke.py
```

```powershell
# Windows
.\gradlew build
.\gradlew runClient
tools\run-validation.ps1 [-Lavapipe] [-World voolkan-test] [-AutoQuitSeconds N]
tools\run-r7-profile.ps1          # profiles layer on lavapipe: no dynamic rendering, API 1.2.178
tools\run-lavapipe.ps1
tools\summarise-vk-log.ps1 [path] # group validation messages by VUID
tools\make-test-world.ps1 -AcceptEula   # owner accepts the Mojang EULA
```
Checklist: `docs/smoke-test.md`. Setup details: `docs/dev-setup.md`. On the R7 PC (its only GPU), on the base `runClient` fails with `Unsupported extension: [VK_KHR_dynamic_rendering]` by design until Phase 1. WAGAY has an RX 9070 XT, so reproduce the R7's limits there with `tools\run-r7-profile.ps1`.

### Headless & Linux GPU runner policy
- **Linux server with a Vulkan GPU and private display:** Automated agents may run bounded checks using `./tools/run-linux-smoke.sh` with `--seconds` and the wrapper's `--no-daemon`. Use headless Wayland for gameplay measurements and Xvfb for correctness only. See [Linux GPU smoke tests](docs/linux-gpu-smoke.md). Confirm all owned display, game and Gradle processes have exited.
- **No-GPU / CI headless runners:** Runners without a Vulkan-capable GPU or display server stay strictly non-GUI: `./gradlew build --no-daemon` and `python3 tools/check-repo.py`.
- **Target hardware parity:** In-game testing on Windows (R7 350 legacy `VkRenderPass`) is still done manually by the owner; macOS MoltenVK testing (Rounds 1-4) is done manually by the Mac tester with exported jars.

## Git rules
- Commit locally with the repo's configured identity. One commit per logical step.
- Push only your own work branch (never `main`). Changes reach `main` through a pull request: open it against `main` when the work is finished, with a short description and the test results, and let the owner merge it (or merge when told to). Don't create GitHub repos or releases, and don't push tags, unless the owner says so.
- **No AI attribution** anywhere: no Co-Authored-By, no "generated with", no assistant badges or mentions in commits, PRs or files. Commits are authored by `rvyyv-n` only.
- Never commit or push directly to `main`; work on `feat/*`, `fix/*`, `setup/*` branches (`pass-N` for build passes).
- Ask before anything destructive outside your worktree.

## One folder, one chat
Follow the global rule. Dev servers and ports of other chats are not yours.

## Workflow
- Build passes use a `pass-N` branch; anything that decides what ships (versions, merges, tags) requires the owner's approval.
- Never leave `runClient`, a Gradle daemon you started, or any watcher running at the end of a turn.

## Licence rules
- voolkan is LGPL-3.0. Keep `LICENSE` and upstream copyright notices.
- **Never copy code from Sodium** (licence not LGPL-compatible) **or from unlicensed repos** such as Roti-Poulet/VulkanExtended.
- **Don't copy Static-VulkanMod's `initialLayout=UNDEFINED` change**: it wipes `LOAD` passes.
- Cherry-picks from upstream VulkanMod are fine (same licence); use `git cherry-pick -x`.

## Housekeeping
Large downloads, logs and run folders are git-ignored (`logs/`, `run/`, `tools/mesa/`, `tools/bin/`, `test-world/*/`). Lavapipe is never registered system-wide; scripts use `VK_DRIVER_FILES` per process.

## Verify
- **Linux (with JDK 21 at `$HOME/.local/jdks/temurin-21`):** Run `JAVA_HOME="$HOME/.local/jdks/temurin-21" ./gradlew build --no-daemon` and `python3 tools/check-repo.py` from the repo root. When validating rendering or runtime changes on a Linux Vulkan GPU host, also run `./tools/run-linux-smoke.sh --seconds 45` (and confirm no owned client, display or Gradle process remains running).
- **Windows:** Run `.\gradlew build` with JDK 21 `JAVA_HOME`, along with `powershell -File .\tools\check-notices.ps1`, `powershell -File .\tools\check-lang.ps1`, and `powershell -File .\tools\check-linerefs.ps1` (or `python tools/check-repo.py`).
