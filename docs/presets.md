# Settings presets (task 4.3, updated in Pass 17 & Pass 23)

The Video page has a **Preset** row (Custom / Performance / Competitive / Balanced / Quality / Battery). Choosing one only *stages* values in the matching active options across all 5 tabs; nothing changes until the user presses Apply, and Undo drops them. The row returns to Custom after Apply and when the screen opens. Values live in `dev.voolkan.gui.Preset`.

Not touched by any preset: window mode, resolution, refresh rate (except Performance & Competitive in exclusive fullscreen), world resolution, GUI scale, brightness, attack/autosave indicator, inactivity FPS limit, graphics preset (vanilla Fast/Fancy), chunk update priority, zoom, unique opaque layer, indirect draw, builder threads, F3/Mini-HUD toggles, device selector, render path, pipeline cache.

| Option | Performance | Competitive | Balanced | Quality | Battery |
|---|---|---|---|---|---|
| Refresh rate (exclusive fullscreen) | highest offered | highest offered | unchanged | unchanged | unchanged |
| Present mode | Auto | Auto | Auto | Auto | Auto |
| VSync | off | off | on | on | on |
| Max framerate | unlimited (260) | unlimited (260) | 120 | 144 | 60 |
| Background FPS cap | unchanged | unchanged | unchanged | unchanged | 15 |
| Pause render when minimized | unchanged | unchanged | unchanged | unchanged | on |
| Background volume | unchanged | unchanged | unchanged | unchanged | 25% |
| Battery FPS cap (when supported) | unchanged | unchanged | unchanged | unchanged | 60 |
| Low latency mode | on | on | off (default) | off | off |
| Render queue size | 1 | 1 | 2 (default) | 2 | 2 |
| Swapchain images | unchanged | 2 | auto (0) | auto (0) | auto (0) |
| Render distance | 2 (min) | 8 | 12 | 16 | 8 |
| Simulation distance | 5 (min) | 6 | 8 | 10 | 6 |
| Texture filtering | none | none | none | anisotropic | none |
| Max anisotropy | 2x | 2x | 2x | 4x | 2x |
| Particles | minimal | decreased | decreased | all | decreased |
| Particle limit | 500 | 250 | unlimited (0) | unlimited (0) | 500 |
| Clouds | off | off | fast | fancy | off |
| Cloud distance | 2 (min) | 2 | 32 | 64 | unchanged |
| Cutout leaves | off | off | on | on | on |
| Chunk fade | 0 | 0 | 0.5 s | 1 s | 0 |
| Ambient occlusion | off | off | smooth | sub-block | smooth |
| Biome blend | 1x1 | 1x1 | 5x5 | 9x9 | 5x5 |
| Entity shadows | off | off | on | on | off |
| Entity distance | 0.5x (min) | 1.0x | 1.0x | 1.5x | 1.0x |
| Block entity distance | 16 blocks | 48 blocks | 64 blocks | 64 blocks | 32 blocks |
| Item frames & armor stands distance | 24 blocks | 48 blocks | 64 blocks | 64 blocks | 32 blocks |
| Mipmap levels | 0 | 2 | 2 | 4 | 2 |
| Weather (rain & snow) | unchanged | unchanged | on | on | unchanged |
| Weather radius | 3 (min) | 3 | 5 | 8 | 3 (min) |
| Sky / Sun & Moon / Stars / Beacon beams | unchanged | unchanged | on | on | unchanged |
| Vignette | off | off | on | on | on |
| Advanced chunk culling | aggressive | aggressive | normal | conservative | normal |
| Native cull leaves | on | off | off | off | on |
| Chunk upload budget | auto (0) | auto (0) | auto (0) | auto (0) | auto (0) |
| Texture animations | off | on | on | on | on |
| Fullbright | unchanged | unchanged | off | off | unchanged |
| Menu background blur | off | off | on | on | unchanged |
| View bobbing mode | unchanged | unchanged | full (vanilla) | full (vanilla) | unchanged |
| Clear void & even sky | on | on | off | off | unchanged |
| Low fire offset | 35% | 35% | off (0%) | off (0%) | unchanged |
| Low shield offset | 35% | 35% | off (0%) | off (0%) | unchanged |
| Overlays (pumpkin / portal / nausea / totem) | unchanged | unchanged | on (vanilla) | on (vanilla) | unchanged |
| Terrain fog | off | off | on | on | unchanged |
| Water / Lava / Nether fog | unchanged | unchanged | on | on | unchanged |
| Fog distance scale | unchanged | unchanged | 100% | 100% | unchanged |
| Skip self potion swirls | on | on | off | off | unchanged |
| Skip explosion smoke | on | on | off | off | unchanged |
| Skip rain splashes | on | off | off | off | unchanged |
| Skip block break / crit & flame particles | unchanged | unchanged | off | off | unchanged |
| Particle frustum culling | on | on | off | off | on |
| Universal safe speed wins (Model Gap Fix, Async Screenshots, No-Overlay Reload, Fadeless, Fast Language Reload, Force Close Loading Screen, Async Pack Scan, Skip Pack Warnings) | on | on | on | on | unchanged |

Notes:

- **Performance** minimizes rendering cost across distance, lighting, culling, and visual clutter (`menuBlur = false`, `lowFireOffset = 35%`, `lowShieldOffset = 35%`, `fogTerrain = false`, `clearVoid = true`, `cullLeaves = true`, pre-spawn particle skips + frustum culling, `decorativeEntityDistance = 24`).
- **Competitive** prioritizes minimum input latency (VSync off, uncapped FPS, render queue 1, low latency on, swapchain images 2) and clean PvP visibility (`menuBlur = false`, `lowFireOffset = 35%`, `lowShieldOffset = 35%`, `fogTerrain = false`, `clearVoid = true`, self potion swirls & explosion smoke skipped, particle frustum culling on, 48-block block-entity and decorative-entity distances).
- **Balanced** and **Quality** preserve vanilla visuals (all fog, details, menu blur, and vanilla fire/shield offsets restored to vanilla defaults) while keeping universal safe speed wins enabled.
- **Battery** caps framerate at 60 with VSync on, enables Minimized Render Pause, dims background audio to 25%, lowers Background FPS cap to 15, enables Native Cull Leaves and Particle Frustum Culling, lowers decorative-entity distance to 32, and stages Battery FPS cap to 60 when the platform supports battery detection (hidden and skipped otherwise), while preserving the user's visual clarity preferences.
