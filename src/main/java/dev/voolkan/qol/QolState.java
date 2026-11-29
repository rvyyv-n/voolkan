/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol;

import net.vulkanmod.config.Config;

/**
 * Flat primitive state mirror synchronized from {@link Config} on load and settings apply.
 * <p>
 * v1.6 performance contract (Passes 18–22): all hot rendering, HUD, particle, culling,
 * fog, camera, and audio paths read static primitive fields directly from this class with
 * zero {@code Map} lookups, zero boxing, and zero per-tick Fabric event listeners.
 */
public final class QolState {

    // Pass 18: Compact Mini-HUD & Dynamic FPS+
    public static boolean miniHud = false;
    public static int miniHudCorner = 0;
    public static boolean pauseOnMinimize = false;
    public static int backgroundVolume = 100;

    // Pass 19: Visual Clarity (Fullbright, Granular Fog, Clear Void, Menu Blur)
    public static boolean fullbright = false;
    public static boolean fogTerrain = true;
    public static boolean fogWater = true;
    public static boolean fogLava = true;
    public static boolean fogNether = true;
    public static int fogDistanceScale = 100;
    public static boolean clearVoid = false;
    public static boolean menuBlur = true;

    // Pass 20A: Smooth Zoom, View Bobbing, Low Fire/Shield & Overlay Clutter
    public static boolean zoomSmooth = true;
    public static int zoomFactor = 4;
    public static int viewBobbingMode = 0;
    public static int lowFireOffset = 0;
    public static int lowShieldOffset = 0;
    public static boolean showPumpkinOverlay = true;
    public static boolean showPortalOverlay = true;
    public static boolean showNauseaOverlay = true;
    public static boolean showTotemAnimation = true;

    // Pass 20B: Fast Reload & Loading Suite (all safe universal speed wins default ON per D1)
    public static boolean noOverlayReload = true;
    public static boolean fadeless = true;
    public static boolean fastLanguageReload = true;
    public static boolean forceCloseLoadingScreen = true;
    public static boolean asyncPackScan = true;
    public static boolean skipPackVersionWarnings = true;

    // Pass 21: Pre-Spawn Particle Filters, Particle Frustum Culling, Cull Leaves, Details & Decorative Entity Cutoff
    public static final int PARTICLE_SELF_POTION = 0;
    public static final int PARTICLE_EXPLOSION_SMOKE = 1;
    public static final int PARTICLE_RAIN_SPLASH = 2;
    public static final int PARTICLE_BLOCK_BREAK = 3;
    public static final int PARTICLE_CRIT_FLAME = 4;
    public static final int PARTICLE_FILTER_COUNT = 5;

    public static boolean skipSelfPotionParticles = false;
    public static boolean skipExplosionSmoke = false;
    public static boolean skipRainSplashes = false;
    public static boolean skipBlockBreakParticles = false;
    public static boolean skipCritFlameParticles = false;
    public static final boolean[] particleFilterSkipped = new boolean[PARTICLE_FILTER_COUNT];
    public static boolean anyParticleFilterActive = false;

    public static boolean particleFrustumCulling = false;
    public static volatile boolean cullLeaves = false;

    public static boolean renderWeather = true;
    public static boolean renderSky = true;
    public static boolean renderSunMoon = true;
    public static boolean renderStars = true;
    public static boolean renderBeaconBeams = true;

    public static int decorativeEntityDistance = 64;
    public static double decorativeEntityDistanceSq = 64.0 * 64.0;

    // Pass 22A: Bake-Time Item Model Hairline-Gap Fix (safe universal win, default ON per D1)
    public static boolean modelGapFix = true;

    // Pass 22B: Async Non-Freezing Screenshots & Native OS Clipboard
    public static boolean asyncScreenshots = true;
    public static boolean copyScreenshotToClipboard = false;

    private QolState() {
    }

    /**
     * Synchronizes all hot-path primitive fields from {@code config}.
     * Null-safe: passing {@code null} restores out-of-the-box defaults.
     */
    public static void sync(Config config) {
        if (config == null) {
            miniHud = false;
            miniHudCorner = 0;
            pauseOnMinimize = false;
            backgroundVolume = 100;
            fullbright = false;
            fogTerrain = true;
            fogWater = true;
            fogLava = true;
            fogNether = true;
            fogDistanceScale = 100;
            clearVoid = false;
            menuBlur = true;

            zoomSmooth = true;
            zoomFactor = 4;
            viewBobbingMode = 0;
            lowFireOffset = 0;
            lowShieldOffset = 0;
            showPumpkinOverlay = true;
            showPortalOverlay = true;
            showNauseaOverlay = true;
            showTotemAnimation = true;

            noOverlayReload = true;
            fadeless = true;
            fastLanguageReload = true;
            forceCloseLoadingScreen = true;
            asyncPackScan = true;
            skipPackVersionWarnings = true;
            skipSelfPotionParticles = false;
            skipExplosionSmoke = false;
            skipRainSplashes = false;
            skipBlockBreakParticles = false;
            skipCritFlameParticles = false;
            particleFilterSkipped[PARTICLE_SELF_POTION] = false;
            particleFilterSkipped[PARTICLE_EXPLOSION_SMOKE] = false;
            particleFilterSkipped[PARTICLE_RAIN_SPLASH] = false;
            particleFilterSkipped[PARTICLE_BLOCK_BREAK] = false;
            particleFilterSkipped[PARTICLE_CRIT_FLAME] = false;
            anyParticleFilterActive = false;
            particleFrustumCulling = false;
            cullLeaves = false;
            renderWeather = true;
            renderSky = true;
            renderSunMoon = true;
            renderStars = true;
            renderBeaconBeams = true;
            decorativeEntityDistance = 64;
            decorativeEntityDistanceSq = 64.0 * 64.0;
            modelGapFix = true;

            asyncScreenshots = true;
            copyScreenshotToClipboard = false;
            return;
        }

        miniHud = config.miniHud;
        miniHudCorner = Math.max(0, Math.min(3, config.miniHudCorner));
        pauseOnMinimize = config.pauseOnMinimize;
        backgroundVolume = Math.max(0, Math.min(100, config.backgroundVolume));

        fullbright = config.fullbright;
        fogTerrain = config.fogTerrain;
        fogWater = config.fogWater;
        fogLava = config.fogLava;
        fogNether = config.fogNether;
        fogDistanceScale = Math.max(50, Math.min(300, config.fogDistanceScale));
        clearVoid = config.clearVoid;
        menuBlur = config.menuBlur;

        zoomSmooth = config.zoomSmooth;
        zoomFactor = Math.max(2, Math.min(10, config.zoomFactor));
        viewBobbingMode = Math.max(0, Math.min(2, config.viewBobbingMode));
        lowFireOffset = Math.max(0, Math.min(60, config.lowFireOffset));
        lowShieldOffset = Math.max(0, Math.min(60, config.lowShieldOffset));
        showPumpkinOverlay = config.showPumpkinOverlay;
        showPortalOverlay = config.showPortalOverlay;
        showNauseaOverlay = config.showNauseaOverlay;
        showTotemAnimation = config.showTotemAnimation;

        noOverlayReload = config.noOverlayReload;
        fadeless = config.fadeless;
        fastLanguageReload = config.fastLanguageReload;
        forceCloseLoadingScreen = config.forceCloseLoadingScreen;
        asyncPackScan = config.asyncPackScan;
        skipPackVersionWarnings = config.skipPackVersionWarnings;
        skipSelfPotionParticles = config.skipSelfPotionParticles;
        skipExplosionSmoke = config.skipExplosionSmoke;
        skipRainSplashes = config.skipRainSplashes;
        skipBlockBreakParticles = config.skipBlockBreakParticles;
        skipCritFlameParticles = config.skipCritFlameParticles;
        particleFilterSkipped[PARTICLE_SELF_POTION] = skipSelfPotionParticles;
        particleFilterSkipped[PARTICLE_EXPLOSION_SMOKE] = skipExplosionSmoke;
        particleFilterSkipped[PARTICLE_RAIN_SPLASH] = skipRainSplashes;
        particleFilterSkipped[PARTICLE_BLOCK_BREAK] = skipBlockBreakParticles;
        particleFilterSkipped[PARTICLE_CRIT_FLAME] = skipCritFlameParticles;
        anyParticleFilterActive = skipSelfPotionParticles
                || skipExplosionSmoke
                || skipRainSplashes
                || skipBlockBreakParticles
                || skipCritFlameParticles;

        particleFrustumCulling = config.particleFrustumCulling;
        cullLeaves = config.cullLeaves;

        renderWeather = config.renderWeather;
        renderSky = config.renderSky;
        renderSunMoon = config.renderSunMoon;
        renderStars = config.renderStars;
        renderBeaconBeams = config.renderBeaconBeams;

        decorativeEntityDistance = Math.max(16, Math.min(128, config.decorativeEntityDistance));
        decorativeEntityDistanceSq = (double) decorativeEntityDistance * decorativeEntityDistance;

        modelGapFix = config.modelGapFix;

        asyncScreenshots = config.asyncScreenshots;
        copyScreenshotToClipboard = config.copyScreenshotToClipboard;
    }
}
