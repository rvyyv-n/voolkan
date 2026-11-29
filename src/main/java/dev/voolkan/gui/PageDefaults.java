/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.gui;

import dev.voolkan.compat.RenderPath;
import dev.voolkan.qol.PresentModeOption;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ParticleStatus;
import net.vulkanmod.config.Platform;
import net.vulkanmod.config.option.CyclingOption;
import net.vulkanmod.config.option.Option;
import net.vulkanmod.config.option.OptionPage;
import net.vulkanmod.config.option.SwitchOption;
import net.vulkanmod.config.video.WindowMode;
import net.vulkanmod.render.chunk.build.light.LightMode;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Platform-aware default values for voolkan settings pages (Video, Graphics,
 * Optimizations, Other) and per-option Reset to Default support. Restoring defaults
 * only stages values in the options; the user still presses Apply to commit or Undo to revert.
 * <p>
 * Hardware-specific display options ({@code options.fullscreen.resolution},
 * {@code vulkanmod.options.refreshRate}) and read-only compatibility info rows are
 * intentionally omitted.
 */
public final class PageDefaults {
    private static final String PRESET_KEY = "voolkan.options.preset";

    private static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();

    static {
        // Video — Presets & Display
        DEFAULTS.put("vulkanmod.options.windowMode", WindowMode.WINDOWED);
        DEFAULTS.put("voolkan.options.macNativeFullscreen", false);
        DEFAULTS.put("voolkan.options.macReduceResolution", false);

        // Video — Latency & Sync
        DEFAULTS.put("voolkan.options.presentMode", PresentModeOption.AUTO);
        DEFAULTS.put("options.vsync", true);
        DEFAULTS.put("options.framerateLimit", 120);
        DEFAULTS.put("options.inactivityFpsLimit", InactivityFpsLimit.AFK);
        DEFAULTS.put("vulkanmod.options.lowLatency", false);
        DEFAULTS.put("vulkanmod.options.frameQueue", 2);
        DEFAULTS.put("vulkanmod.options.swapChainImages", 0);
        DEFAULTS.put("voolkan.options.disallowFullscreenExclusive", false);

        // Video — Interface
        DEFAULTS.put("options.guiScale", 0);
        DEFAULTS.put("options.gamma", 50);
        DEFAULTS.put("options.attackIndicator", AttackIndicatorStatus.CROSSHAIR);
        DEFAULTS.put("options.autosaveIndicator", true);

        // Video — Dynamic FPS
        DEFAULTS.put("voolkan.options.backgroundFps", 30);
        DEFAULTS.put("voolkan.options.pauseOnMinimize", false);
        DEFAULTS.put("voolkan.options.backgroundVolume", 100);
        DEFAULTS.put("voolkan.options.batteryFps", 0);

        // Graphics — Distance & Lighting
        DEFAULTS.put("options.renderDistance", 12);
        DEFAULTS.put("options.simulationDistance", 12);
        DEFAULTS.put("options.prioritizeChunkUpdates", PrioritizeChunkUpdates.NONE);
        DEFAULTS.put("options.graphics.preset", GraphicsPreset.FANCY);
        DEFAULTS.put("options.ao", LightMode.SMOOTH);
        DEFAULTS.put("options.biomeBlendRadius", 2);
        DEFAULTS.put("options.mipmapLevels", 4);
        DEFAULTS.put("options.textureFiltering", TextureFilteringMethod.NONE);
        DEFAULTS.put("options.maxAnisotropy", 2);
        DEFAULTS.put("options.entityShadows", true);
        DEFAULTS.put("options.entityDistanceScaling", 4);
        DEFAULTS.put("options.chunkFade", 15);
        DEFAULTS.put("options.cutoutLeaves", true);
        DEFAULTS.put("options.vignette", true);
        DEFAULTS.put("vulkanmod.options.textureAnimations", true);
        DEFAULTS.put("options.particles", ParticleStatus.ALL);

        // Graphics — Sky & Details
        DEFAULTS.put("options.renderClouds", CloudStatus.FANCY);
        DEFAULTS.put("options.renderCloudsDistance", 128);
        DEFAULTS.put("voolkan.options.renderWeather", true);
        DEFAULTS.put("options.weatherRadius", 10);
        DEFAULTS.put("voolkan.options.renderSky", true);
        DEFAULTS.put("voolkan.options.renderSunMoon", true);
        DEFAULTS.put("voolkan.options.renderStars", true);
        DEFAULTS.put("voolkan.options.renderBeaconBeams", true);

        // Performance — Culling & Resolution
        DEFAULTS.put("voolkan.options.worldScale", 100);
        DEFAULTS.put("vulkanmod.options.advCulling", 2);
        DEFAULTS.put("vulkanmod.options.entityCulling", true);
        DEFAULTS.put("vulkanmod.options.backfaceCulling", true);
        DEFAULTS.put("voolkan.options.cullLeaves", false);
        DEFAULTS.put("voolkan.options.blockEntityDistance", 64);
        DEFAULTS.put("voolkan.options.decorativeEntityDistance", 64);

        // Performance — Advanced Engine
        DEFAULTS.put("vulkanmod.options.indirectDraw", !Platform.isMacOS());
        DEFAULTS.put("vulkanmod.options.uniqueOpaqueLayer", !Platform.isMacOS());
        DEFAULTS.put("voolkan.options.chunkUploadBudget", 0);
        DEFAULTS.put("vulkanmod.options.builderThreads", 0);
        DEFAULTS.put("vulkanmod.options.wayland", false);

        // Visuals & QoL — Clarity & Camera
        DEFAULTS.put("voolkan.options.fullbright", false);
        DEFAULTS.put("voolkan.options.zoomSmooth", true);
        DEFAULTS.put("voolkan.options.zoomFactor", 4);
        DEFAULTS.put("voolkan.options.menuBlur", true);
        DEFAULTS.put("voolkan.options.viewBobbingMode", 0);
        DEFAULTS.put("voolkan.options.clearVoid", false);

        // Visuals & QoL — Combat & Reloads
        DEFAULTS.put("voolkan.options.lowFireOffset", 0);
        DEFAULTS.put("voolkan.options.lowShieldOffset", 0);
        DEFAULTS.put("voolkan.options.showPumpkinOverlay", true);
        DEFAULTS.put("voolkan.options.showPortalOverlay", true);
        DEFAULTS.put("voolkan.options.showNauseaOverlay", true);
        DEFAULTS.put("voolkan.options.showTotemAnimation", true);
        DEFAULTS.put("voolkan.options.noOverlayReload", true);
        DEFAULTS.put("voolkan.options.fadeless", true);
        DEFAULTS.put("voolkan.options.fastLanguageReload", true);
        DEFAULTS.put("voolkan.options.forceCloseLoadingScreen", true);
        DEFAULTS.put("voolkan.options.asyncPackScan", true);
        DEFAULTS.put("voolkan.options.skipPackVersionWarnings", true);
        DEFAULTS.put("voolkan.options.modelGapFix", true);

        // Visuals & QoL — Fog Controls
        DEFAULTS.put("voolkan.options.fogTerrain", true);
        DEFAULTS.put("voolkan.options.fogWater", true);
        DEFAULTS.put("voolkan.options.fogLava", true);
        DEFAULTS.put("voolkan.options.fogNether", true);
        DEFAULTS.put("voolkan.options.fogDistanceScale", 100);

        // Visuals & QoL — Particle Filters
        DEFAULTS.put("voolkan.options.skipSelfPotionParticles", false);
        DEFAULTS.put("voolkan.options.skipExplosionSmoke", false);
        DEFAULTS.put("voolkan.options.skipRainSplashes", false);
        DEFAULTS.put("voolkan.options.skipBlockBreakParticles", false);
        DEFAULTS.put("voolkan.options.skipCritFlameParticles", false);
        DEFAULTS.put("voolkan.options.particleFrustumCulling", false);
        DEFAULTS.put("voolkan.options.maxParticles", 0);

        // System — Hardware & Cache
        DEFAULTS.put("vulkanmod.options.deviceSelector", -1);
        DEFAULTS.put("voolkan.options.renderPath", RenderPath.Request.AUTO);
        DEFAULTS.put("voolkan.options.pipelineCache", true);
        DEFAULTS.put("voolkan.options.asyncScreenshots", true);
        DEFAULTS.put("voolkan.options.copyScreenshotToClipboard", false);
        DEFAULTS.put("voolkan.options.miniHud", false);
        DEFAULTS.put("voolkan.options.miniHudCorner", 0);
        DEFAULTS.put("voolkan.options.showFrameTimeF3", true);
    }

    private PageDefaults() {
    }

    /** Returns the platform-aware default value for {@code option}, or {@code null} if unregistered/unoffered. */
    public static Object getDefault(Option<?> option) {
        if (option == null) {
            return null;
        }
        String key = option.getNameKey();
        if (key == null) {
            return null;
        }
        Object defaultVal = DEFAULTS.get(key);
        if (defaultVal == null) {
            return null;
        }
        if (option instanceof CyclingOption<?> cycling && !offersValue(cycling, defaultVal)) {
            return null;
        }
        return defaultVal;
    }

    /** Returns true if this single option supports per-option Reset to Default. */
    public static boolean isResettable(Option<?> option) {
        if (option == null) {
            return false;
        }
        String key = option.getNameKey();
        if (key == null || PRESET_KEY.equals(key)) {
            return false;
        }
        return getDefault(option) != null;
    }

    /** Returns true when {@code option} is active, resettable, and currently differs from its default. */
    public static boolean canReset(Option<?> option) {
        if (!isResettable(option) || !option.isActive()) {
            return false;
        }
        Object defaultVal = getDefault(option);
        return defaultVal != null && !Objects.equals(option.getNewValue(), defaultVal);
    }

    /** Returns true when {@code option} should display the modified-from-default indicator dot. */
    public static boolean isModifiedFromDefault(Option<?> option) {
        if (option == null || option instanceof InfoOption) {
            return false;
        }
        return canReset(option);
    }

    /** Stages the platform-aware default onto a single active option. Returns true if its staged value changed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean resetOption(Option option) {
        if (!canReset(option)) {
            return false;
        }
        Object defaultVal = getDefault(option);
        if (defaultVal == null) {
            return false;
        }
        option.setNewValue(defaultVal);
        return true;
    }

    /** Formats the option's default value using its own display translator when available. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Component formatDefaultValue(Option option) {
        Object defaultVal = getDefault(option);
        if (defaultVal == null) {
            return null;
        }
        try {
            if (option instanceof SwitchOption && defaultVal instanceof Boolean b) {
                return Component.translatable(b ? "options.on" : "options.off");
            }
            Function translator = option.getTranslator();
            if (translator != null) {
                Object formatted = translator.apply(defaultVal);
                if (formatted instanceof Component comp) {
                    return comp;
                }
            }
            if (defaultVal instanceof Boolean b) {
                return Component.translatable(b ? "options.on" : "options.off");
            }
            return Component.literal(String.valueOf(defaultVal));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Returns true if {@code page} contains at least one registered defaultable option. */
    public static boolean hasDefaults(OptionPage page) {
        if (page == null) {
            return false;
        }

        for (var block : page.optionBlocks) {
            for (Option<?> option : block.options()) {
                if (isResettable(option)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Returns true when every active registered option on {@code page} already holds its default value. */
    public static boolean isAtDefaults(OptionPage page) {
        if (page == null) {
            return true;
        }

        for (var block : page.optionBlocks) {
            for (Option<?> option : block.options()) {
                // Include conditionally hidden child options (!isVisible()) while skipping visible
                // hardware-disabled options (isVisible() && !isActive(), e.g. unsupported indirectDraw).
                boolean eligible = option.isActive() || !option.isVisible();
                if (!isResettable(option) || !eligible) {
                    continue;
                }

                Object defaultVal = getDefault(option);
                if (defaultVal == null) {
                    continue;
                }

                if (!Objects.equals(option.getNewValue(), defaultVal)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Stages default values onto every eligible registered option on {@code page}, including
     * conditionally hidden dependent controls (e.g. Mini-HUD Corner while Mini-HUD is off) so
     * re-enabling the parent reveals a clean default, while still skipping hardware-locked options.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int restore(OptionPage page) {
        if (page == null) {
            return 0;
        }

        Set<Option<?>> initiallyEligible = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var block : page.optionBlocks) {
            for (Option<?> option : block.options()) {
                if (option.isActive() || !option.isVisible()) {
                    initiallyEligible.add(option);
                }
            }
        }

        int count = 0;
        for (int pass = 0; pass < 2; pass++) {
            int passChanges = 0;
            for (var block : page.optionBlocks) {
                for (Option option : block.options()) {
                    if (PRESET_KEY.equals(option.getNameKey())) {
                        option.syncFromSupplier();
                        continue;
                    }
                    boolean eligible = option.isActive()
                            || !option.isVisible()
                            || (pass == 0 && initiallyEligible.contains(option));
                    if (!eligible || !isResettable(option)) {
                        continue;
                    }

                    Object defaultVal = getDefault(option);
                    if (defaultVal == null) {
                        continue;
                    }

                    if (!Objects.equals(option.getNewValue(), defaultVal)) {
                        option.setNewValue(defaultVal);
                        passChanges++;
                    }
                }
            }
            count += passChanges;
            page.updateOptionStates();
            if (passChanges == 0) {
                break;
            }
        }
        return count;
    }

    private static boolean offersValue(CyclingOption<?> option, Object value) {
        Object[] offered = option.getValues();
        return offered != null && Arrays.asList(offered).contains(value);
    }
}
