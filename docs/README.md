# Docs map

| Path | What |
|---|---|
| `dev-setup.md` | toolchain, versions, install commands |
| `compatibility.md` | mod compatibility, conflicts, and companion recommendations |
| `smoke-test.md` | the manual/automated smoke checklist |
| `mac-test.md` | one-page test checklist for Apple Silicon Mac testers |
| `upstream.md` | how to fetch/rebase/cherry-pick from upstream VulkanMod |
| `conventions.md` | branches, tags, commits, packages, properties, LGPL notice |
| `presets.md` | values of the Video page Presets row |
| `presentmon.md` | how to capture and compare frame times on the R7 |
| `settings-ui-proposal.md` | historical v1.5 settings UI overhaul + QoL scope (implemented in Pass 17; superseded by 5-tab Settings UI v2 in v1.6) |
| `line-refs.txt` | plan file:line references checked by `tools\check-linerefs.ps1` |
| `checklist.md` | steps for a release, including the Modrinth listing |
| `mc-26-plus.md` | notes on Minecraft 26.x (26.1 port facts, 26.2 Vulkan, OpenGL + Sodium) and the owner decisions |
| `v1-7-roadmap.md` | active post-v1.6 roadmap (Phases 1–4: Waves 1–3 + 26.1.2 port) with autonomous Linux E2E acceptance gates |
| `v1-5-plan.md` | v1.5 scope: macOS (MoltenVK) plan, testing without a Mac, QoL ranking, build passes 8-16 |
| `v1-5-candidates.md` | extra v1.5 performance and QoL ideas, not yet approved (backlog) |
| `modrinth.md` | Modrinth project fields, content disclosures, version notes, and Markdown listing (synced with v1.6.0+1.21.11) |
| `gpu/r7-350/` | vulkaninfo snapshot of the target GPU (owner task `vulkaninfo`) |

Elsewhere in the repo:

| Path | What |
|---|---|
| `AGENTS.md` | rules for automated agents working here |
| `STATUS.md` | open work only (local-only, not tracked in git); read this first when present |
| `ROADMAP.md` | phases 0-6 checklist and history (local-only, not tracked in git); grep by tag, do not read in full |
| `tools/` | harness scripts (`run-*.ps1`, `summarise-vk-log.ps1`, `make-test-world.ps1`), `profiles/` |
| `tools/mesa`, `tools/bin` | downloaded tools, git-ignored |
| `test-world/` | test-world notes; the generated world is git-ignored |
| `logs/`, `run/` | run output and the game folder, git-ignored |

## No-AI helper scripts (`tools/`)

| Script | What |
|---|---|
| `smoke-run.ps1` | unattended validation / R7-profile / lavapipe startup runs, VUID diff against `tools/baselines/` (`-SaveBaseline` to record) |
| `upstream-check.ps1` | fetch, list upstream commits since our base, likely conflicts, `-CherryPick <sha>`, `-TrialRebase` |
| `check-notices.ps1` | fail if a changed upstream Java file lacks the LGPL modification notice |
| `check-lang.ps1` | fail if a `vulkanmod.*` / `voolkan.*` string key used in the code is missing from `en_us.json` |
| `check-linerefs.ps1` | verify `docs/line-refs.txt` (plan file:line refs); `-Report` shows where drifted lines moved |
| `check-repo.py` | cross-platform Python 3 equivalent of `check-notices`, `check-lang`, and `check-linerefs` |
| `run-linux-smoke.sh` | bounded unattended `runClient` smoke run on [headless Wayland or Xvfb](linux-gpu-smoke.md) |
| `presentmon-summary.ps1` | `-Capture -Seconds N` or `-Csv file`: avg/p95/p99/1%-low frame times and latency columns |
