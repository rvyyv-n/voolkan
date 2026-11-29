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
            return;
        }

        miniHud = config.miniHud;
        miniHudCorner = Math.max(0, Math.min(3, config.miniHudCorner));
        pauseOnMinimize = config.pauseOnMinimize;
        backgroundVolume = Math.max(0, Math.min(100, config.backgroundVolume));
    }
}
