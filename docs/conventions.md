# Conventions

## Branches

| Branch | Use |
|---|---|
| `main` | newest supported Minecraft version (1.21.11 now) |
| `<mc>/stable` | maintenance line for an older Minecraft version, e.g. `1.21.11/stable`; cut when `main` moves to a newer MC; bug fixes only, cherry-picked from `main` |
| `feat/*` | feature work, e.g. `feat/render-path` |
| `fix/*` | bug fixes, e.g. `fix/framebuffer-mip-level` |
| `setup/*` | tooling, docs, repo setup, e.g. `setup/phase-0` |
| `wip/*` | throwaway worktree branches |

Branches are short-lived and reach `main` through a pull request (CI in `.github/workflows/build.yml` runs on it). Merge with a normal merge or squash, then delete the branch. Pull requests are only for new work: a branch already merged cannot get one. `upstream/*` remote branches are read-only. Tag `upstream-base` marks the upstream commit we are based on.

## Tags and versions

- Release tags: `v<modver>+<mc>`, e.g. `v1.0.0-beta.1+1.21.11`. voolkan numbers its own versions from 1.0 (first public build: 1.0.0-beta.1, published as a GitHub pre-release).
- Don't reuse or move release tags. `upstream-base` is the only tag that moves (see `upstream.md`).

## Commits

- Imperative, short subject (<= 72 chars), no trailing period: `Fix depth-only attachment index in legacy RenderPass`.
- Optional body explains why. One logical change per commit.
- Prefix with an area when helpful: `render:`, `vulkan:`, `config:`, `tools:`, `docs:`, `ci:`.
- Cherry-picks from upstream use `git cherry-pick -x`.
- No AI attribution (no Co-Authored-By, no "generated with").

## Identity

- Mod id: `voolkan`, name "voolkan", `"provides": ["vulkanmod"]` in `fabric.mod.json` (task 1.6). Existing `vulkanmod.*` asset namespaces, mixin config and access widener names stay as upstream for now to keep diffs small.

## Packages

- Upstream code stays in `net.vulkanmod` (keeps rebases and cherry-picks clean).
- New voolkan-only code goes in **`dev.voolkan`**, e.g. `dev.voolkan.compat` (render-path detection), `dev.voolkan.latency`. Small changes to upstream classes stay in their upstream package.

## Config and properties

- System properties: `voolkan.*`, e.g. `-Dvoolkan.renderPath=legacy`, `-Dvoolkan.validation=true`.
- Config keys: `voolkan.*` for new options; existing keys unchanged.
- Env vars for tooling: `VOOLKAN_*` (see `docs/dev-setup.md`).

## LGPL modification notice

Upstream VulkanMod is LGPL-3.0. Every upstream file we change gets this comment directly below the existing header/package line (or at the top if none), once, with the year of the first change:

```java
/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * <one-line summary of the change>.
 */
```

New files under `dev.voolkan` use a standard LGPL-3.0 header naming "voolkan". Don't remove existing copyright notices. `LICENSE` (LGPL-3.0) and `COPYING` (GPL-3.0 text) both stay in the repo root and are bundled in the mod jar.
