/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.gui;

import net.vulkanmod.config.option.Option;

import java.util.HashMap;
import java.util.Map;

/**
 * Community micro-mod and synonym search aliases for voolkan settings.
 * Lets users type familiar mod names (e.g. {@code nofog}, {@code okzoomer}, {@code sodium extra},
 * {@code dynamicfps}, {@code rrls}, {@code modelfix}, {@code cleanview}, {@code particle core})
 * in the Settings search bar to immediately locate the corresponding native voolkan controls.
 */
public final class SearchAliases {

    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        // Fog Controls (nofog, fog, sodium extra)
        String fogAliases = "nofog no fog fog sodium extra details";
        put("voolkan.options.fogTerrain", fogAliases + " terrain overworld atmospheric");
        put("voolkan.options.fogWater", fogAliases + " water underwater");
        put("voolkan.options.fogLava", fogAliases + " lava");
        put("voolkan.options.fogNether", fogAliases + " nether");
        put("voolkan.options.fogDistanceScale", fogAliases + " fog scale distance");

        // Fullbright (gamma, fullbright)
        put("voolkan.options.fullbright", "gamma fullbright bright nightvision lightmap");
        put("options.gamma", "gamma brightness fullbright");

        // Menu Blur (blur, nomenublur)
        put("voolkan.options.menuBlur", "blur nomenublur no menu blur background blur");

        // Zoom (zoom, okzoomer, wi zoom)
        put("voolkan.options.zoomSmooth", "zoom okzoomer wi zoom optifine smooth zoom");
        put("voolkan.options.zoomFactor", "zoom okzoomer wi zoom optifine zoom factor fov");

        // View Bobbing
        put("voolkan.options.viewBobbingMode", "bobbing view bobbing hand only camera");

        // Clear Void (clearvoid, clear void, skybox)
        put("voolkan.options.clearVoid", "clearvoid clear void skybox horizon void fog");

        // Combat & Overlays (lowfire, lowshield, overlays)
        put("voolkan.options.lowFireOffset", "lowfire low fire pvp overlay");
        put("voolkan.options.lowShieldOffset", "lowshield low shield pvp overlay");
        put("voolkan.options.showPumpkinOverlay", "pumpkin overlay blur hud");
        put("voolkan.options.showPortalOverlay", "portal overlay nausea hud");
        put("voolkan.options.showNauseaOverlay", "nausea confusion overlay hud");
        put("voolkan.options.showTotemAnimation", "totem animation overlay hud");

        // Fast Reload & Loading Suite (rrls, fadeless, languagereload, forceclose, pack)
        put("voolkan.options.noOverlayReload", "rrls remove reloading screen overlay reload pack");
        put("voolkan.options.fadeless", "fadeless fade splash loading transition");
        put("voolkan.options.fastLanguageReload", "languagereload language reload lang");
        put("voolkan.options.forceCloseLoadingScreen", "forceclose force close loading screen join");
        put("voolkan.options.asyncPackScan", "pack resource pack scan cache async");
        put("voolkan.options.skipPackVersionWarnings", "pack resource pack warning incompatible version");

        // Item Model Gap Fix (modelfix, gap)
        put("voolkan.options.modelGapFix", "modelfix model fix gap hairline item stitching");

        // Particle Filters & Culling (cleanview, particle core, particles, sodium extra)
        String particleAliases = "particle core particles sodium extra details";
        put("voolkan.options.skipSelfPotionParticles", "cleanview clean view potion swirls " + particleAliases);
        put("voolkan.options.skipExplosionSmoke", "explosion smoke tnt " + particleAliases);
        put("voolkan.options.skipRainSplashes", "rain splash weather " + particleAliases);
        put("voolkan.options.skipBlockBreakParticles", "block break crack digging " + particleAliases);
        put("voolkan.options.skipCritFlameParticles", "crit flame enchanted hit " + particleAliases);
        put("voolkan.options.particleFrustumCulling", "frustum culling " + particleAliases);
        put("voolkan.options.maxParticles", "particle limit cap " + particleAliases);
        put("options.particles", particleAliases);

        // Sky & Details (sodium extra, details)
        String detailAliases = "sodium extra details";
        put("options.renderClouds", "clouds " + detailAliases);
        put("options.renderCloudsDistance", "clouds distance " + detailAliases);
        put("voolkan.options.renderWeather", "weather rain snow " + detailAliases);
        put("options.weatherRadius", "weather rain snow radius " + detailAliases);
        put("voolkan.options.renderSky", "sky skybox " + detailAliases);
        put("voolkan.options.renderSunMoon", "sun moon celestial " + detailAliases);
        put("voolkan.options.renderStars", "stars night sky " + detailAliases);
        put("voolkan.options.renderBeaconBeams", "beacon beams " + detailAliases);

        // Dynamic FPS (dynamicfps, dynamic fps)
        String dynamicFpsAliases = "dynamicfps dynamic fps background unfocused";
        put("voolkan.options.backgroundFps", dynamicFpsAliases + " cap limit");
        put("voolkan.options.pauseOnMinimize", dynamicFpsAliases + " minimize pause");
        put("voolkan.options.backgroundVolume", dynamicFpsAliases + " audio volume mute dim");
        put("voolkan.options.batteryFps", dynamicFpsAliases + " battery laptop power");

        // Culling (cullleaves, cull leaves, decorative entities)
        put("voolkan.options.cullLeaves", "cullleaves cull leaves leaf moreculling");
        put("voolkan.options.decorativeEntityDistance", "item frame armor stand entity distance culling");
        put("voolkan.options.blockEntityDistance", "chest sign banner tile block entity distance culling");

        // Present Mode & Sync (fastsync, mailbox, vsync)
        put("voolkan.options.presentMode", "fastsync mailbox vsync immediate fifo adaptive tearing sync");
        put("options.vsync", "vsync fastsync mailbox sync");
        put("voolkan.options.disallowFullscreenExclusive", "fse fullscreen exclusive capture obs");

        // Telemetry & HUD (fps, hud)
        put("voolkan.options.miniHud", "fps hud overlay frametime vram counter");
        put("voolkan.options.miniHudCorner", "fps hud corner position");
        put("voolkan.options.showFrameTimeF3", "fps f3 frametime 1% low telemetry");

        // Screenshots (screenshot, clipboard)
        put("voolkan.options.asyncScreenshots", "screenshot async f2 png");
        put("voolkan.options.copyScreenshotToClipboard", "screenshot clipboard copy f2");

        // Hardware & Cache
        put("voolkan.options.renderPath", "render path dynamic legacy renderpass");
        put("voolkan.options.pipelineCache", "pipeline shader spirv cache disk");
    }

    private SearchAliases() {
    }

    private static void put(String key, String aliases) {
        ALIASES.put(key, aliases);
    }

    /** Returns the lowercase alias string for {@code option}, or {@code ""} if none registered. */
    public static String getAliases(Option<?> option) {
        if (option == null) {
            return "";
        }
        String key = option.getNameKey();
        if (key == null) {
            return "";
        }
        return ALIASES.getOrDefault(key, "");
    }
}
