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
    }
}
