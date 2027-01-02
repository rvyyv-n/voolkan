package net.vulkanmod.config;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * add the renderPath, lowLatency, swapChainImages, pipelineCache, backgroundFps, batteryFps, worldScale, blockEntityDistance,
 * chunkUploadBudget, maxParticles, presentMode (with adaptiveVsync migration), miniHud, miniHudCorner, pauseOnMinimize,
 * backgroundVolume, visual clarity, camera/overlay QoL, fast reload/loading suite, particle filters/culling, detail toggles,
 * cullLeaves, decorativeEntityDistance, modelGapFix, asyncScreenshots, copyScreenshotToClipboard,
 * macNativeFullscreen, and macReduceResolution options, and apply macOS fresh-config defaults.
 */

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.voolkan.qol.PresentModeOption;
import net.vulkanmod.config.video.VideoModeSet;

import java.io.FileReader;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

public class Config {
    public VideoModeSet.VideoMode videoMode = VideoModeSet.getDummy().getVideoMode();
    public int windowMode = 0;

    public int advCulling = 2;
    public boolean indirectDraw = true;

    /** "auto", "dynamic" or "legacy". See dev.voolkan.compat.RenderPath. */
    public String renderPath = "auto";

    /** Save the Vulkan pipeline cache to disk and reload it at startup. */
    public boolean pipelineCache = true;

    public boolean uniqueOpaqueLayer = true;
    public boolean entityCulling = true;
    public int device = -1;
    public boolean useWayland = false;

    public int ambientOcclusion = 1;
    public int frameQueueSize = 2;
    /** Wait for the previous frame's fence before input is polled. */
    public boolean lowLatency = false;
    /** Frame-rate cap when the window is unfocused; 0 = off. */
    public int backgroundFps = 30;
    /** Frame-rate cap while running on battery power; 0 = off. */
    public int batteryFps = 0;
    /** World render resolution as a percentage (50..100, step 5); 100 = native (off). */
    public int worldScale = 100;
    /** Maximum render distance for block entities (chests, signs, banners) in blocks (16..128); 64 = vanilla default. */
    public int blockEntityDistance = 64;
    /** Background chunk section upload budget per frame: 0 = Auto, 1..63 = sections/frame, 64 = Unlimited. */
    public int chunkUploadBudget = 0;
    /** Per-frame quad particle limit; 0 = Unlimited (vanilla behavior). */
    public int maxParticles = 0;
    /**
     * Unified Vulkan swapchain present mode: "auto", "immediate", "mailbox", "fifo", or "fifo_relaxed".
     * "auto" follows vanilla VSync and platform/driver capabilities.
     */
    public String presentMode = "auto";
    /** Legacy v1.5 flag retained for backward JSON migration into {@link #presentMode}. */
    public boolean adaptiveVsync = false;
    /** Show rolling average frame time and 1% low FPS readout on the F3 debug screen. */
    public boolean showFrameTimeF3 = true;
    /** Show compact zero-alloc FPS / frametime / 1% low / VRAM Mini-HUD in-game (default off). */
    public boolean miniHud = false;
    /** Screen corner for Mini-HUD: 0=top-left, 1=top-right, 2=bottom-left, 3=bottom-right. */
    public int miniHudCorner = 0;
    /** Pause GPU rendering and chunk uploads while the window is minimized (default off). */
    public boolean pauseOnMinimize = false;
    /** Master audio gain percentage (0..100) while unfocused/minimized; 100 = unchanged/off. */
    public int backgroundVolume = 100;
    /** Lightmap-bypass Fullbright using a static 1x1 white lightmap texture (default off). */
    public boolean fullbright = false;
    /** Enable atmospheric/terrain fog (default true / vanilla). */
    public boolean fogTerrain = true;
    /** Enable underwater fog (default true / vanilla). */
    public boolean fogWater = true;
    /** Enable lava fog (default true / vanilla). */
    public boolean fogLava = true;
    /** Enable Nether dimension fog (default true / vanilla). */
    public boolean fogNether = true;
    /** Fog distance multiplier percentage (50..300; 100 = vanilla). */
    public int fogDistanceScale = 100;
    /** Skip the dark void disc below Y=63 and unify daytime horizon/void sky (default off). */
    public boolean clearVoid = false;
    /** Enable menu background blur post-processing (default true / vanilla). */
    public boolean menuBlur = true;
    /** Smooth exponential transition when zooming in/out (false = instant snap). */
    public boolean zoomSmooth = true;
    /** Default zoom FOV divisor when holding the zoom key (2..10, default 4x). */
    public int zoomFactor = 4;
    /** View bobbing mode: 0 = FULL (vanilla), 1 = HAND_ONLY, 2 = OFF. */
    public int viewBobbingMode = 0;
    /** First-person fire overlay downward Y-offset percentage (0..60; 0 = vanilla). */
    public int lowFireOffset = 0;
    /** First-person shield downward Y-offset percentage (0..60; 0 = vanilla). */
    public int lowShieldOffset = 0;
    /** Show carved pumpkin head overlay (true = vanilla). */
    public boolean showPumpkinOverlay = true;
    /** Show Nether portal swirl HUD overlay (true = vanilla). */
    public boolean showPortalOverlay = true;
    /** Show nausea/confusion overlay and camera spin distortion (true = vanilla). */
    public boolean showNauseaOverlay = true;
    /** Show fullscreen Totem of Undying activation animation (true = vanilla). */
    public boolean showTotemAnimation = true;
    /** Run post-startup resource pack reloads in the background without a blocking fullscreen overlay. */
    public boolean noOverlayReload = true;
    /** Skip artificial fade-in/fade-out animations on the loading splash and title screen. */
    public boolean fadeless = true;
    /** Reload only LanguageManager on language change, skipping full Vulkan atlas/shader reload. */
    public boolean fastLanguageReload = true;
    /** Close the level loading screen as soon as the client player and initial chunk are ready. */
    public boolean forceCloseLoadingScreen = true;
    /** Scan resource pack folders asynchronously with a zip/folder pack.mcmeta metadata cache. */
    public boolean asyncPackScan = true;
    /** Bypass the confirmation prompt when enabling an older/newer resource pack. */
    public boolean skipPackVersionWarnings = true;
    /** Skip potion swirl particles spawned on the local player before allocation (default off). */
    public boolean skipSelfPotionParticles = false;
    /** Skip explosion and poof smoke particles before allocation (default off). */
    public boolean skipExplosionSmoke = false;
    /** Skip rain splash particles before allocation (default off). */
    public boolean skipRainSplashes = false;
    /** Skip block break and crack terrain particles before allocation (default off). */
    public boolean skipBlockBreakParticles = false;
    /** Skip crit, enchanted hit, and flame particles before allocation (default off). */
    public boolean skipCritFlameParticles = false;
    /** Run tight zero-alloc sphere frustum culling on particles before quad/state emission (default off). */
    public boolean particleFrustumCulling = false;
    /** Cull interior hidden leaf faces between adjacent leaves during chunk meshing (default off). */
    public boolean cullLeaves = false;
    /** Render rain and snow precipitation (true = vanilla). */
    public boolean renderWeather = true;
    /** Render sky dome, sunrise/sunset glow, and End sky (true = vanilla). */
    public boolean renderSky = true;
    /** Render Sun and Moon celestial quads (true = vanilla). */
    public boolean renderSunMoon = true;
    /** Render night sky stars (true = vanilla). */
    public boolean renderStars = true;
    /** Render beacon beam geometry (true = vanilla). */
    public boolean renderBeaconBeams = true;
    /** Maximum render distance for Item Frames and Armor Stands in blocks (16..128); 64 = vanilla default. */
    public int decorativeEntityDistance = 64;
    /** Close sub-pixel hairline gaps on generated 2D item models at bake time (zero render cost). */
    public boolean modelGapFix = true;
    /** Capture and encode screenshots asynchronously without stalling the render thread (default on). */
    public boolean asyncScreenshots = true;
    /** Copy saved screenshots to the native OS clipboard (default off). */
    public boolean copyScreenshotToClipboard = false;
    /** Excluded from JSON by Modifier.PRIVATE: true when a v1.5 config with adaptiveVsync=true awaits VSync state. */
    private boolean pendingAdaptiveVsyncMigration = false;
    /** Opt out of Windows fullscreen exclusive / independent flip via VK_EXT_full_screen_exclusive (for capture compatibility). */
    public boolean disallowFullscreenExclusive = false;
    /** Use native macOS fullscreen Spaces instead of borderless fullscreen (macOS only). */
    public boolean macNativeFullscreen = false;
    /** Render at 1x logical resolution instead of full Retina HiDPI on macOS (macOS only). */
    public boolean macReduceResolution = false;
    /** Requested swapchain image count; 0 = driver minimum + 1. Clamped to the surface limits. */
    public int swapChainImages = 0;
    public int builderThreads = 0;

    public boolean backFaceCulling = true;
    public boolean textureAnimations = true;

    public void write() {
        Path parent = CONFIG_PATH.getParent();
        if (parent != null && !Files.exists(parent)) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }

        try {
            Files.write(CONFIG_PATH, Collections.singleton(GSON.toJson(this)));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static Path CONFIG_PATH;

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .excludeFieldsWithModifiers(Modifier.PRIVATE)
            .create();

    public static Config load(Path path) {
        Config config;
        Config.CONFIG_PATH = path;

        if (Files.exists(path)) {
            try (FileReader fileReader = new FileReader(path.toFile())) {
                JsonElement root = JsonParser.parseReader(fileReader);
                boolean hasPresentMode = false;
                boolean hadMalformedPresentMode = false;
                if (root != null && root.isJsonObject()) {
                    var obj = root.getAsJsonObject();
                    if (obj.has("presentMode")) {
                        JsonElement pm = obj.get("presentMode");
                        if (pm != null && pm.isJsonPrimitive() && pm.getAsJsonPrimitive().isString()) {
                            hasPresentMode = true;
                        } else {
                            // Strip non-string presentMode (null/object/array/number) before binding so
                            // Gson cannot throw JsonSyntaxException and postLoadMigrate normalizes it cleanly.
                            obj.remove("presentMode");
                            hadMalformedPresentMode = pm != null && !pm.isJsonNull();
                        }
                    }
                }
                config = GSON.fromJson(root, Config.class);
                if (config == null) {
                    config = new Config();
                    config.applyPlatformDefaults();
                    config.write();
                } else {
                    config.postLoadMigrate(hasPresentMode, hadMalformedPresentMode);
                }
            } catch (IOException exception) {
                throw new RuntimeException(exception.getMessage());
            }
        }
        else {
            config = new Config();
            config.applyPlatformDefaults();
            config.write();
        }

        return config;
    }

    private void postLoadMigrate(boolean hasPresentMode, boolean hadMalformedPresentMode) {
        boolean dirty = hadMalformedPresentMode;

        if (!hasPresentMode) {
            if (!hadMalformedPresentMode && this.adaptiveVsync) {
                // Defer final decision until vanilla VSync state is applied via Vulkan.setVsync().
                this.presentMode = "auto";
                this.pendingAdaptiveVsyncMigration = true;
            } else {
                this.presentMode = "auto";
                this.adaptiveVsync = false;
                dirty = true;
            }
        } else {
            String normalized = PresentModeOption.normalizeConfigValue(this.presentMode);
            if (!normalized.equals(this.presentMode)) {
                this.presentMode = normalized;
                dirty = true;
            }
            boolean expectedAdaptive = "fifo_relaxed".equals(this.presentMode);
            if (this.adaptiveVsync != expectedAdaptive) {
                this.adaptiveVsync = expectedAdaptive;
                dirty = true;
            }
        }

        int clampedCorner = Math.max(0, Math.min(3, this.miniHudCorner));
        if (clampedCorner != this.miniHudCorner) {
            this.miniHudCorner = clampedCorner;
            dirty = true;
        }
        int clampedBgVol = Math.max(0, Math.min(100, this.backgroundVolume));
        if (clampedBgVol != this.backgroundVolume) {
            this.backgroundVolume = clampedBgVol;
            dirty = true;
        }
        int clampedFogScale = Math.max(50, Math.min(300, this.fogDistanceScale));
        if (clampedFogScale != this.fogDistanceScale) {
            this.fogDistanceScale = clampedFogScale;
            dirty = true;
        }
        int clampedZoomFactor = Math.max(2, Math.min(10, this.zoomFactor));
        if (clampedZoomFactor != this.zoomFactor) {
            this.zoomFactor = clampedZoomFactor;
            dirty = true;
        }
        int clampedBobbing = Math.max(0, Math.min(2, this.viewBobbingMode));
        if (clampedBobbing != this.viewBobbingMode) {
            this.viewBobbingMode = clampedBobbing;
            dirty = true;
        }
        int clampedLowFire = Math.max(0, Math.min(60, this.lowFireOffset));
        if (clampedLowFire != this.lowFireOffset) {
            this.lowFireOffset = clampedLowFire;
            dirty = true;
        }
        int clampedLowShield = Math.max(0, Math.min(60, this.lowShieldOffset));
        if (clampedLowShield != this.lowShieldOffset) {
            this.lowShieldOffset = clampedLowShield;
            dirty = true;
        }
        int clampedDecoDist = Math.max(16, Math.min(128, this.decorativeEntityDistance));
        if (clampedDecoDist != this.decorativeEntityDistance) {
            this.decorativeEntityDistance = clampedDecoDist;
            dirty = true;
        }

        if (dirty) {
            this.write();
        }
    }

    public boolean isPendingAdaptiveVsyncMigration() {
        return this.pendingAdaptiveVsyncMigration;
    }

    /**
     * Completes v1.5 {@code adaptiveVsync -> presentMode} migration once vanilla VSync state is known.
     * Maps {@code adaptiveVsync == true} with VSync ON to {@code "fifo_relaxed"} and otherwise
     * {@code "auto"}, then persists cleanly.
     *
     * @return {@code true} if {@link #presentMode} changed from {@code "auto"} and requires a swapchain update
     */
    public boolean resolveAdaptiveVsyncMigration(boolean vsyncEnabled) {
        if (!this.pendingAdaptiveVsyncMigration) {
            return false;
        }
        this.pendingAdaptiveVsyncMigration = false;
        this.presentMode = vsyncEnabled ? PresentModeOption.FIFO_RELAXED.configId() : PresentModeOption.AUTO.configId();
        this.adaptiveVsync = vsyncEnabled;
        this.write();
        return vsyncEnabled;
    }

    private void applyPlatformDefaults() {
        if (Platform.isMacOS()) {
            // Overlap CPU/GPU across frameQueueSize=2 (safe with per-frame depth attachments)
            // and split SOLID into the early-Z no-discard shader for Apple TBDR HSR.
            this.lowLatency = false;
            this.uniqueOpaqueLayer = false;
            this.frameQueueSize = 2;
            this.swapChainImages = 0;
            this.macNativeFullscreen = false;
            this.macReduceResolution = false;
            this.presentMode = "auto";
            this.adaptiveVsync = false;
            this.indirectDraw = false;
        }
    }
}
