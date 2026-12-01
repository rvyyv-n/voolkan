package net.vulkanmod.config.option;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * reorganize settings into the 5-tab Settings UI v2 layout (Video, Graphics, Performance, Visuals & QoL, System)
 * with collapsible groups + live summaries, conditional reveal of dependent sub-controls,
 * full wiring of all v1.5 and v1.6 options (including QolState sync, cullLeaves chunk rebuild, modelGapFix reload),
 * read-only Compatibility block on System, Presets row, and platform-specific Windows/macOS/Linux options.
 */

import com.mojang.blaze3d.platform.Window;
import dev.voolkan.compat.CompatInfo;
import dev.voolkan.compat.RenderPath;
import dev.voolkan.gui.BlockSummaries;
import dev.voolkan.gui.InfoOption;
import dev.voolkan.gui.Preset;
import dev.voolkan.power.PowerSources;
import dev.voolkan.qol.PresentModeOption;
import dev.voolkan.qol.QolState;
import dev.voolkan.render.ChunkUploadBudget;
import dev.voolkan.render.ParticleCap;
import dev.voolkan.render.WorldScale;
import net.minecraft.client.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Config;
import net.vulkanmod.config.Platform;
import net.vulkanmod.config.gui.*;
import net.vulkanmod.config.video.*;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.light.LightMode;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.SwapChain;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

public abstract class Options {

    public static boolean fullscreenDirty = false;

    private static final Config config = Initializer.CONFIG;
    private static final Minecraft minecraft = Minecraft.getInstance();
    private static final Window window = minecraft.getWindow();
    private static final net.minecraft.client.Options mcOptions = minecraft.options;

    private static List<OptionPage> currentPages = List.of();

    public static List<OptionPage> getOptionPages() {
        List<OptionPage> optionPages = new ArrayList<>();

        optionPages.add(new OptionPage(
                Component.translatable("vulkanmod.options.pages.video").getString(),
                Options.getVideoOpts()
        ));

        optionPages.add(new OptionPage(
                Component.translatable("vulkanmod.options.pages.graphics").getString(),
                Options.getGraphicsOpts()
        ));

        optionPages.add(new OptionPage(
                Component.translatable("voolkan.options.pages.performance").getString(),
                Options.getPerformanceOpts()
        ));

        optionPages.add(new OptionPage(
                Component.translatable("voolkan.options.pages.visualsQol").getString(),
                Options.getVisualsQolOpts()
        ));

        optionPages.add(new OptionPage(
                Component.translatable("voolkan.options.pages.system").getString(),
                Options.getSystemOpts()
        ));

        currentPages = optionPages;
        return optionPages;
    }

    public static OptionBlock[] getVideoOpts() {
        VideoModeManager.selectBestMonitor(window);
        VideoModeManager.checkConfigVideoMode(config);
        var resolutions = VideoModeManager.getVideoResolutions();
        if (resolutions == null || resolutions.length == 0) {
            resolutions = new VideoModeSet[]{VideoModeSet.getDummy()};
        }

        var videoMode = config.videoMode;
        var videoModeSet = VideoModeManager.getVideoModeSet(videoMode);

        if (videoModeSet == null) {
            videoModeSet = resolutions[resolutions.length - 1];
            videoMode = videoModeSet.getVideoMode();
            config.videoMode = videoMode;
        } else if (!videoModeSet.hasRefreshRate(videoMode.refreshRate)) {
            videoMode = videoModeSet.getVideoMode();
            config.videoMode = videoMode;
        }

        VideoModeManager.selectedVideoMode = videoMode;
        var refreshRates = videoModeSet.getRefreshRates();

        // Preset is a staging trigger: committed value stays CUSTOM so Undo never re-applies an earlier preset.
        CyclingOption<Preset> presetOption = new CyclingOption<>(
                Component.translatable("voolkan.options.preset"),
                Preset.values(),
                value -> {},
                () -> Preset.CUSTOM
        ) {
            @Override
            public boolean isChanged() {
                return false;
            }

            @Override
            public void apply() {
                this.syncFromSupplier();
            }

            @Override
            public void onPostApply() {
                this.syncFromSupplier();
            }
        };
        presetOption
                .setTranslator(Preset::displayName)
                .setTooltip(value -> Component.translatable("voolkan.options.preset.tooltip"));
        presetOption.setOnChange(() -> presetOption.getNewValue().stage(currentPages));

        var windowModeOption = new CyclingOption<>(Component.translatable("vulkanmod.options.windowMode"),
                                                   WindowMode.values(),
                                                   value -> {
                                                       if (!Platform.isMacOS()) {
                                                           boolean exclusiveFullscreen = value == WindowMode.EXCLUSIVE_FULLSCREEN;
                                                           mcOptions.fullscreen()
                                                                           .set(exclusiveFullscreen);
                                                       }

                                                       config.windowMode = value.mode;
                                                       fullscreenDirty = true;
                                                   },
                                                   () -> WindowMode.fromValue(config.windowMode))
                .setTranslator(value -> Component.translatable(WindowMode.getComponentName(value)));

        CyclingOption<Integer> refreshRateOption = (CyclingOption<Integer>) new CyclingOption<>(
                Component.translatable("vulkanmod.options.refreshRate"),
                refreshRates.toArray(new Integer[0]),
                (value) -> {
                    VideoModeManager.selectedVideoMode.refreshRate = value;
                    VideoModeManager.applySelectedVideoMode();

                    if (!Platform.isMacOS() && (mcOptions.fullscreen().get() || config.windowMode == WindowMode.EXCLUSIVE_FULLSCREEN.mode)) {
                        fullscreenDirty = true;
                    }
                },
                () -> VideoModeManager.selectedVideoMode.refreshRate)
                .setTranslator(refreshRate -> Component.nullToEmpty(refreshRate.toString()))
                .setActivationFn(() -> !Platform.isMacOS() && windowModeOption.getNewValue() == WindowMode.EXCLUSIVE_FULLSCREEN);

        Option<VideoModeSet> resolutionOption = new CyclingOption<>(
                Component.translatable("options.fullscreen.resolution"),
                resolutions,
                (value) -> {
                    VideoModeManager.selectedVideoMode = value.getVideoMode(refreshRateOption.getNewValue());
                    VideoModeManager.applySelectedVideoMode();

                    if (!Platform.isMacOS() && (mcOptions.fullscreen().get() || config.windowMode == WindowMode.EXCLUSIVE_FULLSCREEN.mode)) {
                        fullscreenDirty = true;
                    }
                },
                () -> {
                    var selectedVideoMode = VideoModeManager.selectedVideoMode;
                    var selectedVideoModeSet = VideoModeManager.getVideoModeSet(selectedVideoMode);

                    return selectedVideoModeSet != null ? selectedVideoModeSet : VideoModeSet.getDummy();
                })
                .setTranslator(resolution -> Component.nullToEmpty(resolution.toString()))
                .setActivationFn(() -> !Platform.isMacOS() && windowModeOption.getNewValue() == WindowMode.EXCLUSIVE_FULLSCREEN);

        resolutionOption.setOnChange(() -> {
            VideoModeSet newSet = resolutionOption.getNewValue();
            Integer[] rates = newSet.getRefreshRates().toArray(new Integer[0]);
            refreshRateOption.setValues(rates);
            refreshRateOption.setNewValue(rates[rates.length - 1]);
        });

        windowModeOption.setOnChange(() -> {
            resolutionOption.updateActiveState();
            refreshRateOption.updateActiveState();
        });

        // Open block 1: Presets & Display
        List<Option<?>> displayOptions = new ArrayList<>();
        displayOptions.add(presetOption);
        displayOptions.add(windowModeOption);
        if (Platform.isMacOS()) {
            displayOptions.add(new SwitchOption(Component.translatable("voolkan.options.macNativeFullscreen"),
                    value -> {
                        config.macNativeFullscreen = value;
                        if (config.windowMode != WindowMode.WINDOWED.mode) {
                            if (value) {
                                config.windowMode = WindowMode.EXCLUSIVE_FULLSCREEN.mode;
                            } else if (config.windowMode == WindowMode.EXCLUSIVE_FULLSCREEN.mode) {
                                config.windowMode = WindowMode.WINDOWED_FULLSCREEN.mode;
                            }
                            windowModeOption.syncFromSupplier();
                            fullscreenDirty = true;
                        }
                    },
                    () -> config.macNativeFullscreen)
                    .setTooltip(v -> Component.translatable("voolkan.options.macNativeFullscreen.tooltip")));
            displayOptions.add(new SwitchOption(Component.translatable("voolkan.options.macReduceResolution"),
                    value -> {
                        if (config.macReduceResolution != value) {
                            config.macReduceResolution = value;
                            Renderer.scheduleSwapChainUpdate();
                        }
                    },
                    () -> config.macReduceResolution)
                    .setTooltip(v -> Component.translatable("voolkan.options.macReduceResolution.tooltip"))
                    .setImpact(PerformanceImpact.HIGH));
        }
        displayOptions.add(resolutionOption);
        displayOptions.add(refreshRateOption);

        // Open block 2: Latency & Sync
        int maxSwapChainImages = Platform.isMacOS() ? 3 : 6;
        List<Option<?>> latencyOptions = new ArrayList<>();
        var presentModeOption = new CyclingOption<>(Component.translatable("voolkan.options.presentMode"),
                SwapChain.getSupportedPresentModes(),
                value -> {
                    String nextId = value.configId();
                    if (!nextId.equals(config.presentMode)) {
                        config.presentMode = nextId;
                        config.adaptiveVsync = (value == PresentModeOption.FIFO_RELAXED);
                        Renderer.scheduleSwapChainUpdate();
                    }
                },
                () -> SwapChain.resolveConfiguredPresentMode(config.presentMode))
                .setTranslator(PresentModeOption::displayName)
                .setTooltip(v -> Component.translatable("voolkan.options.presentMode.tooltip"));
        var vsyncOption = new SwitchOption(Component.translatable("options.vsync"),
                value -> {
                    mcOptions.enableVsync().set(value);
                    window.updateVsync(value);
                },
                () -> mcOptions.enableVsync().get())
                .setVisibilityFn(() -> presentModeOption.getNewValue() == PresentModeOption.AUTO);
        presentModeOption.setOnChange(vsyncOption::updateActiveState);

        latencyOptions.add(presentModeOption);
        latencyOptions.add(vsyncOption);
        latencyOptions.add(new RangeOption(Component.translatable("options.framerateLimit"),
                10, 260, 10,
                value -> Component.nullToEmpty(value == 260
                        ? Component.translatable("options.framerateLimit.max").getString()
                        : String.valueOf(value)),
                value -> {
                    mcOptions.framerateLimit().set(value);
                    minecraft.getFramerateLimitTracker().setFramerateLimit(value);
                },
                () -> mcOptions.framerateLimit().get()));
        latencyOptions.add(new CyclingOption<>(Component.translatable("options.inactivityFpsLimit"),
                InactivityFpsLimit.values(),
                value -> mcOptions.inactivityFpsLimit().set(value),
                () -> mcOptions.inactivityFpsLimit().get())
                .setTranslator(InactivityFpsLimit::caption));
        latencyOptions.add(new SwitchOption(Component.translatable("vulkanmod.options.lowLatency"),
                v -> config.lowLatency = v,
                () -> config.lowLatency)
                .setTooltip(v -> Component.translatable("vulkanmod.options.lowLatency.tooltip")));
        latencyOptions.add(new RangeOption(Component.translatable("vulkanmod.options.frameQueue"),
                1, 5, 1,
                value -> {
                    config.frameQueueSize = value;
                    Renderer.scheduleSwapChainUpdate();
                },
                () -> config.frameQueueSize)
                .setTooltip(v -> Component.translatable("vulkanmod.options.frameQueue.tooltip")));
        latencyOptions.add(new RangeOption(Component.translatable("vulkanmod.options.swapChainImages"),
                0, maxSwapChainImages, 1,
                value -> {
                    config.swapChainImages = value;
                    Renderer.scheduleSwapChainUpdate();
                },
                () -> Math.max(0, Math.min(config.swapChainImages, maxSwapChainImages)))
                .setTranslator(v -> v == 0
                        ? Component.translatable("vulkanmod.options.swapChainImages.auto")
                        : Component.literal(String.valueOf(v)))
                .setTooltip(v -> Component.translatable("vulkanmod.options.swapChainImages.tooltip")));
        if (Platform.isWindows()) {
            latencyOptions.add(new SwitchOption(Component.translatable("voolkan.options.disallowFullscreenExclusive"),
                    v -> config.disallowFullscreenExclusive = v,
                    () -> config.disallowFullscreenExclusive)
                    .setTooltip(v -> Component.translatable("voolkan.options.disallowFullscreenExclusive.tooltip")));
        }

        // Open block 3: Interface (vanilla display/HUD options preserved from v1.5)
        Option<?>[] interfaceOptions = new Option<?>[]{
                new RangeOption(Component.translatable("options.guiScale"),
                        0, Math.max(window.calculateScale(0, minecraft.isEnforceUnicode()), mcOptions.guiScale().get()), 1,
                        value -> Component.translatable(value == 0 ? "options.guiScale.auto" : String.valueOf(value)),
                        value -> {
                            mcOptions.guiScale().set(value);
                            minecraft.resizeDisplay();
                        },
                        () -> mcOptions.guiScale().get()),
                new RangeOption(Component.translatable("options.gamma"),
                        0, 100, 1,
                        value -> Component.translatable(switch (value) {
                            case 0 -> "options.gamma.min";
                            case 50 -> "options.gamma.default";
                            case 100 -> "options.gamma.max";
                            default -> String.valueOf(value);
                        }),
                        value -> mcOptions.gamma().set(value * 0.01),
                        () -> (int) (mcOptions.gamma().get() * 100.0)),
                new CyclingOption<>(Component.translatable("options.attackIndicator"),
                                    AttackIndicatorStatus.values(),
                                    value -> mcOptions.attackIndicator().set(value),
                                    () -> mcOptions.attackIndicator().get())
                        .setTranslator(AttackIndicatorStatus::caption),
                new SwitchOption(Component.translatable("options.autosaveIndicator"),
                        value -> mcOptions.showAutosaveIndicator().set(value),
                        () -> mcOptions.showAutosaveIndicator().get())
        };

        // Collapsed block 4: Dynamic FPS
        Option<Integer> bgFpsOption = new RangeOption(Component.translatable("voolkan.options.backgroundFps"),
                0, 60, 5,
                value -> value == 0
                        ? Component.translatable("options.off")
                        : Component.literal(String.valueOf(value)),
                value -> config.backgroundFps = value,
                () -> config.backgroundFps)
                .setTooltip(v -> Component.translatable("voolkan.options.backgroundFps.tooltip"));
        Option<Boolean> pauseOnMinimizeOption = new SwitchOption(Component.translatable("voolkan.options.pauseOnMinimize"),
                v -> {
                    config.pauseOnMinimize = v;
                    QolState.sync(config);
                },
                () -> config.pauseOnMinimize)
                .setTooltip(v -> Component.translatable("voolkan.options.pauseOnMinimize.tooltip"));
        Option<Integer> bgVolumeOption = new RangeOption(Component.translatable("voolkan.options.backgroundVolume"),
                0, 100, 5,
                value -> Component.literal(value + "%"),
                value -> {
                    config.backgroundVolume = value;
                    QolState.sync(config);
                },
                () -> Mth.clamp(config.backgroundVolume, 0, 100))
                .setTooltip(v -> Component.translatable("voolkan.options.backgroundVolume.tooltip"));
        Option<Integer> batteryFpsOption = null;

        List<Option<?>> dynamicFpsOptions = new ArrayList<>();
        dynamicFpsOptions.add(bgFpsOption);
        dynamicFpsOptions.add(pauseOnMinimizeOption);
        dynamicFpsOptions.add(bgVolumeOption);
        if (PowerSources.get().isSupported()) {
            batteryFpsOption = new RangeOption(Component.translatable("voolkan.options.batteryFps"),
                    0, 120, 10,
                    value -> value == 0
                            ? Component.translatable("options.off")
                            : Component.literal(String.valueOf(value)),
                    value -> config.batteryFps = value,
                    () -> config.batteryFps)
                    .setTooltip(v -> Component.translatable("voolkan.options.batteryFps.tooltip"));
            dynamicFpsOptions.add(batteryFpsOption);
        }

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.presetsDisplay").getString(),
                        displayOptions.toArray(new Option<?>[0])),
                new OptionBlock(Component.translatable("voolkan.options.block.latencySync").getString(),
                        latencyOptions.toArray(new Option<?>[0])),
                new OptionBlock(Component.translatable("voolkan.options.block.interface").getString(),
                        interfaceOptions),
                OptionBlock.collapsible(
                        Component.translatable("voolkan.options.block.dynamicFps").getString(),
                        true,
                        BlockSummaries.dynamicFps(bgFpsOption, pauseOnMinimizeOption, bgVolumeOption, batteryFpsOption),
                        dynamicFpsOptions.toArray(new Option<?>[0])
                )
        };
    }

    public static OptionBlock[] getGraphicsOpts() {
        var texFilteringOption = new CyclingOption<>(Component.translatable("options.textureFiltering"),
                                                     TextureFilteringMethod.values(),
                                                     value -> {
                                                         var oldValue = mcOptions.textureFiltering()
                                                                                        .get();

                                                         if ((oldValue == TextureFilteringMethod.ANISOTROPIC && value != TextureFilteringMethod.ANISOTROPIC)
                                                             || (value == TextureFilteringMethod.ANISOTROPIC && oldValue != TextureFilteringMethod.ANISOTROPIC)) {
                                                             minecraft.delayTextureReload();
                                                         }

                                                         if (oldValue != value && WorldRenderer.getInstance() != null) {
                                                             WorldRenderer.getInstance()
                                                                          .resetSampler();
                                                         }

                                                         mcOptions.textureFiltering()
                                                                         .set(value);
                                                     },
                                                     () -> mcOptions.textureFiltering()
                                                                           .get())
                .setTranslator(TextureFilteringMethod::caption)
                .setTooltip(value -> switch (value) {
                    case NONE -> Component.translatable("options.textureFiltering.none.tooltip");
                    case RGSS -> Component.translatable("options.textureFiltering.rgss.tooltip");
                    case ANISOTROPIC -> Component.translatable("options.textureFiltering.anisotropic.tooltip");
                })
                .setImpact(PerformanceImpact.MEDIUM);

        var maxAnisotropyOption = new RangeOption(Component.translatable("options.maxAnisotropy"),
                                                  1, 3, 1,
                                                  value -> {
                                                      var oldValue = mcOptions.maxAnisotropyBit()
                                                                                     .get();

                                                      if (mcOptions.textureFiltering().get() == TextureFilteringMethod.ANISOTROPIC
                                                          && !oldValue.equals(value)) {
                                                          minecraft.delayTextureReload();
                                                          if (WorldRenderer.getInstance() != null) {
                                                              WorldRenderer.getInstance()
                                                                           .resetSampler();
                                                          }
                                                      }

                                                      mcOptions.maxAnisotropyBit()
                                                                      .set(value);
                                                  },
                                                  () -> mcOptions.maxAnisotropyBit()
                                                                        .get())
                .setTranslator((value) -> Component.translatable("options.multiplier", Integer.toString(1 << value)))
                .setTooltip(v -> Component.translatable("options.maxAnisotropy.tooltip"))
                .setVisibilityFn(() -> texFilteringOption.getNewValue() == TextureFilteringMethod.ANISOTROPIC);
        texFilteringOption.setOnChange(maxAnisotropyOption::updateActiveState);

        // Collapsed block 2: Sky & Details
        Option<CloudStatus> cloudsOption = new CyclingOption<>(Component.translatable("options.renderClouds"),
                CloudStatus.values(),
                value -> mcOptions.cloudStatus().set(value),
                () -> mcOptions.cloudStatus().get())
                .setTranslator(CloudStatus::caption);
        Option<Integer> cloudDistanceOption = new RangeOption(Component.translatable("options.renderCloudsDistance"),
                2, 128, 1,
                value -> mcOptions.cloudRange().set(value),
                () -> mcOptions.cloudRange().get())
                .setVisibilityFn(() -> cloudsOption.getNewValue() != CloudStatus.OFF);
        cloudsOption.setOnChange(cloudDistanceOption::updateActiveState);

        Option<Boolean> renderWeatherOption = new SwitchOption(Component.translatable("voolkan.options.renderWeather"),
                v -> {
                    config.renderWeather = v;
                    QolState.sync(config);
                },
                () -> config.renderWeather)
                .setTooltip(v -> Component.translatable("voolkan.options.renderWeather.tooltip"));
        Option<Integer> weatherRadiusOption = new RangeOption(Component.translatable("options.weatherRadius"),
                3, 10, 1,
                value -> mcOptions.weatherRadius().set(value),
                () -> mcOptions.weatherRadius().get())
                .setTooltip(value -> Component.translatable("options.weatherRadius.tooltip"))
                .setVisibilityFn(() -> Boolean.TRUE.equals(renderWeatherOption.getNewValue()));
        renderWeatherOption.setOnChange(weatherRadiusOption::updateActiveState);

        Option<Boolean> renderSkyOption = new SwitchOption(Component.translatable("voolkan.options.renderSky"),
                v -> {
                    config.renderSky = v;
                    QolState.sync(config);
                },
                () -> config.renderSky)
                .setTooltip(v -> Component.translatable("voolkan.options.renderSky.tooltip"));
        Option<Boolean> renderSunMoonOption = new SwitchOption(Component.translatable("voolkan.options.renderSunMoon"),
                v -> {
                    config.renderSunMoon = v;
                    QolState.sync(config);
                },
                () -> config.renderSunMoon)
                .setTooltip(v -> Component.translatable("voolkan.options.renderSunMoon.tooltip"));
        Option<Boolean> renderStarsOption = new SwitchOption(Component.translatable("voolkan.options.renderStars"),
                v -> {
                    config.renderStars = v;
                    QolState.sync(config);
                },
                () -> config.renderStars)
                .setTooltip(v -> Component.translatable("voolkan.options.renderStars.tooltip"));
        Option<Boolean> renderBeaconBeamsOption = new SwitchOption(Component.translatable("voolkan.options.renderBeaconBeams"),
                v -> {
                    config.renderBeaconBeams = v;
                    QolState.sync(config);
                },
                () -> config.renderBeaconBeams)
                .setTooltip(v -> Component.translatable("voolkan.options.renderBeaconBeams.tooltip"));

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.distanceLighting").getString(), new Option<?>[]{
                        new RangeOption(Component.translatable("options.renderDistance"),
                                2, 32, 1,
                                value -> mcOptions.renderDistance().set(value),
                                () -> mcOptions.renderDistance().get())
                                .setTooltip(v -> Component.literal("Chunk render distance"))
                                .setImpact(PerformanceImpact.HIGH),
                        new RangeOption(Component.translatable("options.simulationDistance"),
                                5, 32, 1,
                                value -> mcOptions.simulationDistance().set(value),
                                () -> mcOptions.simulationDistance().get()),
                        new CyclingOption<>(Component.translatable("options.prioritizeChunkUpdates"),
                                PrioritizeChunkUpdates.values(),
                                value -> mcOptions.prioritizeChunkUpdates().set(value),
                                () -> mcOptions.prioritizeChunkUpdates().get())
                                .setTranslator(PrioritizeChunkUpdates::caption),
                        new CyclingOption<>(Component.translatable("options.graphics.preset"),
                                new GraphicsPreset[]{GraphicsPreset.FAST, GraphicsPreset.FANCY, GraphicsPreset.CUSTOM},
                                value -> mcOptions.graphicsPreset().set(value),
                                () -> mcOptions.graphicsPreset().get())
                                .setTranslator(g -> Component.translatable(g.getKey())),
                        new CyclingOption<>(Component.translatable("options.ao"),
                                new Integer[]{LightMode.FLAT, LightMode.SMOOTH, LightMode.SUB_BLOCK},
                                value -> {
                                    mcOptions.ambientOcclusion().set(value > LightMode.FLAT);
                                    config.ambientOcclusion = value;
                                    minecraft.levelRenderer.allChanged();
                                },
                                () -> config.ambientOcclusion)
                                .setTranslator(value -> Component.translatable(switch (value) {
                                    case LightMode.FLAT -> "options.off";
                                    case LightMode.SMOOTH -> "options.on";
                                    case LightMode.SUB_BLOCK -> "vulkanmod.options.ao.subBlock";
                                    default -> "vulkanmod.options.unknown";
                                }))
                                .setTooltip(value -> value == LightMode.SUB_BLOCK
                                        ? Component.translatable("vulkanmod.options.ao.subBlock.tooltip")
                                        : Component.empty())
                                .setImpact(PerformanceImpact.LOW),
                        new RangeOption(Component.translatable("options.biomeBlendRadius"),
                                0, 7, 1,
                                value -> Component.nullToEmpty("%d x %d".formatted(value * 2 + 1, value * 2 + 1)),
                                value -> {
                                    mcOptions.biomeBlendRadius().set(value);
                                    minecraft.levelRenderer.allChanged();
                                },
                                () -> mcOptions.biomeBlendRadius().get()),
                        new CyclingOption<>(Component.translatable("options.mipmapLevels"),
                                new Integer[]{0, 1, 2, 3, 4},
                                value -> {
                                    mcOptions.mipmapLevels().set(value);
                                    minecraft.updateMaxMipLevel(value);
                                    minecraft.delayTextureReload();
                                    if (WorldRenderer.getInstance() != null) {
                                        WorldRenderer.getInstance().resetSampler();
                                    }
                                },
                                () -> mcOptions.mipmapLevels().get())
                                .setTranslator(v -> Component.literal(String.valueOf(v)))
                                .setImpact(PerformanceImpact.LOW),
                        texFilteringOption,
                        maxAnisotropyOption,
                        new SwitchOption(Component.translatable("options.entityShadows"),
                                value -> mcOptions.entityShadows().set(value),
                                () -> mcOptions.entityShadows().get())
                                .setImpact(PerformanceImpact.LOW),
                        new RangeOption(Component.translatable("options.entityDistanceScaling"),
                                2, 20, 1,
                                value -> mcOptions.entityDistanceScaling().set(value / 4.0),
                                () -> (int) (mcOptions.entityDistanceScaling().get() * 4.0))
                                .setImpact(PerformanceImpact.HIGH)
                                .setTranslator(value -> Component.literal(String.valueOf(value / 4.0))),
                        new RangeOption(Component.translatable("options.chunkFade"),
                                0, 40, 1,
                                (value) -> mcOptions.chunkSectionFadeInTime().set(value / 20.0),
                                () -> (int) (mcOptions.chunkSectionFadeInTime().get() * 20))
                                .setTranslator(value -> Component.literal(String.valueOf(value / 20.0f)))
                                .setTooltip(v -> Component.translatable("options.chunkFade.tooltip")),
                        new SwitchOption(Component.translatable("options.cutoutLeaves"),
                                value -> mcOptions.cutoutLeaves().set(value),
                                () -> mcOptions.cutoutLeaves().get())
                                .setTooltip(value -> Component.translatable("options.cutoutLeaves.tooltip")),
                        new SwitchOption(Component.translatable("options.vignette"),
                                value -> mcOptions.vignette().set(value),
                                () -> mcOptions.vignette().get())
                                .setTooltip(value -> Component.translatable("options.vignette.tooltip")),
                        new SwitchOption(Component.translatable("vulkanmod.options.textureAnimations"),
                                v -> config.textureAnimations = v,
                                () -> config.textureAnimations),
                        new CyclingOption<>(Component.translatable("options.particles"),
                                new ParticleStatus[]{ParticleStatus.MINIMAL, ParticleStatus.DECREASED, ParticleStatus.ALL},
                                value -> mcOptions.particles().set(value),
                                () -> mcOptions.particles().get())
                                .setImpact(PerformanceImpact.MEDIUM)
                                .setTranslator(ParticleStatus::caption)
                }),
                OptionBlock.collapsible(
                        Component.translatable("voolkan.options.block.skyDetails").getString(),
                        true,
                        BlockSummaries.skyDetails(cloudsOption, renderWeatherOption, renderSkyOption,
                                renderSunMoonOption, renderStarsOption, renderBeaconBeamsOption),
                        new Option<?>[]{
                                cloudsOption,
                                cloudDistanceOption,
                                renderWeatherOption,
                                weatherRadiusOption,
                                renderSkyOption,
                                renderSunMoonOption,
                                renderStarsOption,
                                renderBeaconBeamsOption
                        }
                )
        };
    }

    public static OptionBlock[] getPerformanceOpts() {
        Option<Boolean> indirectDrawOption = new SwitchOption(Component.translatable("vulkanmod.options.indirectDraw"),
                v -> config.indirectDraw = v,
                () -> config.indirectDraw)
                .setTooltip(v -> Component.translatable("vulkanmod.options.indirectDraw.tooltip"))
                .setActivationFn(() -> DeviceManager.device.isDrawIndirectSupported())
                .setImpact(PerformanceImpact.HIGH);
        Option<Boolean> uniqueOpaqueLayerOption = new SwitchOption(Component.translatable("vulkanmod.options.uniqueOpaqueLayer"),
                v -> {
                    config.uniqueOpaqueLayer = v;
                    TerrainRenderType.updateMapping();
                    minecraft.levelRenderer.allChanged();
                },
                () -> config.uniqueOpaqueLayer)
                .setTooltip(v -> Component.translatable("vulkanmod.options.uniqueOpaqueLayer.tooltip"))
                .setImpact(PerformanceImpact.HIGH);
        Option<Integer> uploadBudgetOption = new RangeOption(Component.translatable("voolkan.options.chunkUploadBudget"),
                ChunkUploadBudget.AUTO, ChunkUploadBudget.UNLIMITED, ChunkUploadBudget.STEP,
                value -> {
                    if (value == ChunkUploadBudget.AUTO) {
                        return Component.translatable("voolkan.options.chunkUploadBudget.auto");
                    }
                    if (value >= ChunkUploadBudget.UNLIMITED) {
                        return Component.translatable("voolkan.options.chunkUploadBudget.unlimited");
                    }
                    return Component.translatable("voolkan.options.chunkUploadBudget.value", value);
                },
                value -> config.chunkUploadBudget = value,
                () -> ChunkUploadBudget.normalizeOptionValue(config.chunkUploadBudget))
                .setTooltip(v -> Component.translatable("voolkan.options.chunkUploadBudget.tooltip"))
                .setImpact(PerformanceImpact.MEDIUM);
        Option<Integer> builderThreadsOption = new RangeOption(Component.translatable("vulkanmod.options.builderThreads"),
                0, Math.max(0, Runtime.getRuntime().availableProcessors() - 1), 1,
                value -> {
                    config.builderThreads = value;
                    WorldRenderer.getInstance().getTaskDispatcher().createThreads(value);
                },
                () -> config.builderThreads)
                .setTranslator(v -> v == 0
                        ? Component.translatable("vulkanmod.options.builderThreads.auto")
                        : Component.literal(String.valueOf(v)));

        List<Option<?>> advancedEngineOptions = new ArrayList<>();
        advancedEngineOptions.add(indirectDrawOption);
        advancedEngineOptions.add(uniqueOpaqueLayerOption);
        advancedEngineOptions.add(uploadBudgetOption);
        advancedEngineOptions.add(builderThreadsOption);
        if (Platform.isLinux()) {
            advancedEngineOptions.add(new SwitchOption(Component.translatable("vulkanmod.options.wayland"),
                    v -> config.useWayland = v,
                    () -> config.useWayland)
                    .setTooltip(v -> Component.translatable("vulkanmod.options.wayland.tooltip")));
        }

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.cullingResolution").getString(), new Option<?>[]{
                        new RangeOption(Component.translatable("voolkan.options.worldScale"),
                                WorldScale.MIN_SCALE, WorldScale.MAX_SCALE, WorldScale.STEP,
                                value -> Component.literal(value + "%"),
                                value -> config.worldScale = value,
                                () -> WorldScale.clampScale(config.worldScale))
                                .setTooltip(v -> Component.translatable("voolkan.options.worldScale.tooltip"))
                                .setImpact(PerformanceImpact.HIGH),
                        new CyclingOption<>(Component.translatable("vulkanmod.options.advCulling"),
                                new Integer[]{1, 2, 3, 10},
                                value -> config.advCulling = value,
                                () -> config.advCulling)
                                .setTranslator(v -> Component.translatable(switch (v) {
                                    case 1 -> "vulkanmod.options.advCulling.aggressive";
                                    case 2 -> "vulkanmod.options.advCulling.normal";
                                    case 3 -> "vulkanmod.options.advCulling.conservative";
                                    case 10 -> "options.off";
                                    default -> "vulkanmod.options.unknown";
                                }))
                                .setTooltip(v -> v <= 3 ? Component.translatable("vulkanmod.options.advCulling.tooltip") : Component.empty())
                                .setImpact(PerformanceImpact.HIGH),
                        new SwitchOption(Component.translatable("vulkanmod.options.entityCulling"),
                                v -> config.entityCulling = v,
                                () -> config.entityCulling)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.entityCulling.tooltip"))
                                .setImpact(PerformanceImpact.HIGH),
                        new SwitchOption(Component.translatable("vulkanmod.options.backfaceCulling"),
                                v -> {
                                    config.backFaceCulling = v;
                                    minecraft.levelRenderer.allChanged();
                                },
                                () -> config.backFaceCulling)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.backfaceCulling.tooltip"))
                                .setImpact(PerformanceImpact.HIGH),
                        new SwitchOption(Component.translatable("voolkan.options.cullLeaves"),
                                v -> {
                                    boolean changed = config.cullLeaves != v;
                                    config.cullLeaves = v;
                                    QolState.sync(config);
                                    if (changed) {
                                        WorldRenderer.getInstance().allChanged();
                                    }
                                },
                                () -> config.cullLeaves)
                                .setTooltip(v -> Component.translatable("voolkan.options.cullLeaves.tooltip"))
                                .setImpact(PerformanceImpact.MEDIUM),
                        new RangeOption(Component.translatable("voolkan.options.blockEntityDistance"),
                                16, 128, 8,
                                value -> Component.translatable("voolkan.options.blockEntityDistance.value", value),
                                value -> config.blockEntityDistance = value,
                                () -> Mth.clamp(config.blockEntityDistance, 16, 128))
                                .setTooltip(v -> Component.translatable("voolkan.options.blockEntityDistance.tooltip"))
                                .setImpact(PerformanceImpact.MEDIUM),
                        new RangeOption(Component.translatable("voolkan.options.decorativeEntityDistance"),
                                16, 128, 8,
                                value -> Component.translatable("voolkan.options.decorativeEntityDistance.value", value),
                                value -> {
                                    config.decorativeEntityDistance = value;
                                    QolState.sync(config);
                                },
                                () -> Mth.clamp(config.decorativeEntityDistance, 16, 128))
                                .setTooltip(v -> Component.translatable("voolkan.options.decorativeEntityDistance.tooltip"))
                                .setImpact(PerformanceImpact.MEDIUM)
                }),
                OptionBlock.collapsible(
                        Component.translatable("voolkan.options.block.advancedEngine").getString(),
                        true,
                        BlockSummaries.advancedEngine(indirectDrawOption, uniqueOpaqueLayerOption,
                                uploadBudgetOption, builderThreadsOption),
                        advancedEngineOptions.toArray(new Option<?>[0])
                )
        };
    }

    public static OptionBlock[] getVisualsQolOpts() {
        // Collapsed block 3: Fog Controls
        Option<Boolean> fogTerrainOption = new SwitchOption(Component.translatable("voolkan.options.fogTerrain"),
                v -> {
                    config.fogTerrain = v;
                    QolState.sync(config);
                },
                () -> config.fogTerrain)
                .setTooltip(v -> Component.translatable("voolkan.options.fogTerrain.tooltip"));
        Option<Boolean> fogWaterOption = new SwitchOption(Component.translatable("voolkan.options.fogWater"),
                v -> {
                    config.fogWater = v;
                    QolState.sync(config);
                },
                () -> config.fogWater)
                .setTooltip(v -> Component.translatable("voolkan.options.fogWater.tooltip"));
        Option<Boolean> fogLavaOption = new SwitchOption(Component.translatable("voolkan.options.fogLava"),
                v -> {
                    config.fogLava = v;
                    QolState.sync(config);
                },
                () -> config.fogLava)
                .setTooltip(v -> Component.translatable("voolkan.options.fogLava.tooltip"));
        Option<Boolean> fogNetherOption = new SwitchOption(Component.translatable("voolkan.options.fogNether"),
                v -> {
                    config.fogNether = v;
                    QolState.sync(config);
                },
                () -> config.fogNether)
                .setTooltip(v -> Component.translatable("voolkan.options.fogNether.tooltip"));
        Option<Integer> fogScaleOption = new RangeOption(Component.translatable("voolkan.options.fogDistanceScale"),
                50, 300, 10,
                value -> Component.literal(value + "%"),
                value -> {
                    config.fogDistanceScale = value;
                    QolState.sync(config);
                },
                () -> Mth.clamp(config.fogDistanceScale, 50, 300))
                .setTooltip(v -> Component.translatable("voolkan.options.fogDistanceScale.tooltip"))
                .setVisibilityFn(() -> Boolean.TRUE.equals(fogTerrainOption.getNewValue())
                        || Boolean.TRUE.equals(fogWaterOption.getNewValue())
                        || Boolean.TRUE.equals(fogLavaOption.getNewValue())
                        || Boolean.TRUE.equals(fogNetherOption.getNewValue()));

        Runnable updateFogScaleVis = fogScaleOption::updateActiveState;
        fogTerrainOption.setOnChange(updateFogScaleVis);
        fogWaterOption.setOnChange(updateFogScaleVis);
        fogLavaOption.setOnChange(updateFogScaleVis);
        fogNetherOption.setOnChange(updateFogScaleVis);

        // Collapsed block 4: Particle Filters
        Option<Boolean> skipSelfPotionOption = new SwitchOption(Component.translatable("voolkan.options.skipSelfPotionParticles"),
                v -> {
                    config.skipSelfPotionParticles = v;
                    QolState.sync(config);
                },
                () -> config.skipSelfPotionParticles)
                .setTooltip(v -> Component.translatable("voolkan.options.skipSelfPotionParticles.tooltip"));
        Option<Boolean> skipExplosionOption = new SwitchOption(Component.translatable("voolkan.options.skipExplosionSmoke"),
                v -> {
                    config.skipExplosionSmoke = v;
                    QolState.sync(config);
                },
                () -> config.skipExplosionSmoke)
                .setTooltip(v -> Component.translatable("voolkan.options.skipExplosionSmoke.tooltip"));
        Option<Boolean> skipRainSplashOption = new SwitchOption(Component.translatable("voolkan.options.skipRainSplashes"),
                v -> {
                    config.skipRainSplashes = v;
                    QolState.sync(config);
                },
                () -> config.skipRainSplashes)
                .setTooltip(v -> Component.translatable("voolkan.options.skipRainSplashes.tooltip"));
        Option<Boolean> skipBlockBreakOption = new SwitchOption(Component.translatable("voolkan.options.skipBlockBreakParticles"),
                v -> {
                    config.skipBlockBreakParticles = v;
                    QolState.sync(config);
                },
                () -> config.skipBlockBreakParticles)
                .setTooltip(v -> Component.translatable("voolkan.options.skipBlockBreakParticles.tooltip"));
        Option<Boolean> skipCritFlameOption = new SwitchOption(Component.translatable("voolkan.options.skipCritFlameParticles"),
                v -> {
                    config.skipCritFlameParticles = v;
                    QolState.sync(config);
                },
                () -> config.skipCritFlameParticles)
                .setTooltip(v -> Component.translatable("voolkan.options.skipCritFlameParticles.tooltip"));
        Option<Boolean> particleFrustumOption = new SwitchOption(Component.translatable("voolkan.options.particleFrustumCulling"),
                v -> {
                    config.particleFrustumCulling = v;
                    QolState.sync(config);
                },
                () -> config.particleFrustumCulling)
                .setTooltip(v -> Component.translatable("voolkan.options.particleFrustumCulling.tooltip"))
                .setImpact(PerformanceImpact.MEDIUM);
        Option<Integer> maxParticlesOption = new CyclingOption<>(Component.translatable("voolkan.options.maxParticles"),
                ParticleCap.OPTION_VALUES,
                value -> config.maxParticles = value,
                () -> ParticleCap.normalizeOptionValue(config.maxParticles))
                .setTranslator(v -> v == ParticleCap.UNLIMITED
                        ? Component.translatable("voolkan.options.maxParticles.unlimited")
                        : Component.literal(String.valueOf(v)))
                .setTooltip(v -> Component.translatable("voolkan.options.maxParticles.tooltip"))
                .setImpact(PerformanceImpact.MEDIUM);

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.clarityCamera").getString(), new Option<?>[]{
                        new SwitchOption(Component.translatable("voolkan.options.fullbright"),
                                v -> {
                                    config.fullbright = v;
                                    QolState.sync(config);
                                },
                                () -> config.fullbright)
                                .setTooltip(v -> Component.translatable("voolkan.options.fullbright.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.zoomSmooth"),
                                v -> {
                                    config.zoomSmooth = v;
                                    QolState.sync(config);
                                },
                                () -> config.zoomSmooth)
                                .setTooltip(v -> Component.translatable("voolkan.options.zoomSmooth.tooltip")),
                        new RangeOption(Component.translatable("voolkan.options.zoomFactor"),
                                2, 10, 1,
                                value -> Component.literal(value + "x"),
                                value -> {
                                    config.zoomFactor = value;
                                    QolState.sync(config);
                                },
                                () -> Mth.clamp(config.zoomFactor, 2, 10))
                                .setTooltip(v -> Component.translatable("voolkan.options.zoomFactor.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.menuBlur"),
                                v -> {
                                    config.menuBlur = v;
                                    QolState.sync(config);
                                },
                                () -> config.menuBlur)
                                .setTooltip(v -> Component.translatable("voolkan.options.menuBlur.tooltip"))
                                .setImpact(PerformanceImpact.LOW),
                        new CyclingOption<>(Component.translatable("voolkan.options.viewBobbingMode"),
                                new Integer[]{0, 1, 2},
                                value -> {
                                    config.viewBobbingMode = value;
                                    QolState.sync(config);
                                },
                                () -> Mth.clamp(config.viewBobbingMode, 0, 2))
                                .setTranslator(v -> Component.translatable(switch (v) {
                                    case 1 -> "voolkan.options.viewBobbingMode.handOnly";
                                    case 2 -> "options.off";
                                    default -> "voolkan.options.viewBobbingMode.full";
                                }))
                                .setTooltip(v -> Component.translatable("voolkan.options.viewBobbingMode.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.clearVoid"),
                                v -> {
                                    config.clearVoid = v;
                                    QolState.sync(config);
                                },
                                () -> config.clearVoid)
                                .setTooltip(v -> Component.translatable("voolkan.options.clearVoid.tooltip"))
                }),
                new OptionBlock(Component.translatable("voolkan.options.block.combatReloads").getString(), new Option<?>[]{
                        new RangeOption(Component.translatable("voolkan.options.lowFireOffset"),
                                0, 60, 5,
                                value -> value == 0
                                        ? Component.translatable("options.off")
                                        : Component.literal(value + "%"),
                                value -> {
                                    config.lowFireOffset = value;
                                    QolState.sync(config);
                                },
                                () -> Mth.clamp(config.lowFireOffset, 0, 60))
                                .setTooltip(v -> Component.translatable("voolkan.options.lowFireOffset.tooltip")),
                        new RangeOption(Component.translatable("voolkan.options.lowShieldOffset"),
                                0, 60, 5,
                                value -> value == 0
                                        ? Component.translatable("options.off")
                                        : Component.literal(value + "%"),
                                value -> {
                                    config.lowShieldOffset = value;
                                    QolState.sync(config);
                                },
                                () -> Mth.clamp(config.lowShieldOffset, 0, 60))
                                .setTooltip(v -> Component.translatable("voolkan.options.lowShieldOffset.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.showPumpkinOverlay"),
                                v -> {
                                    config.showPumpkinOverlay = v;
                                    QolState.sync(config);
                                },
                                () -> config.showPumpkinOverlay)
                                .setTooltip(v -> Component.translatable("voolkan.options.showPumpkinOverlay.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.showPortalOverlay"),
                                v -> {
                                    config.showPortalOverlay = v;
                                    QolState.sync(config);
                                },
                                () -> config.showPortalOverlay)
                                .setTooltip(v -> Component.translatable("voolkan.options.showPortalOverlay.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.showNauseaOverlay"),
                                v -> {
                                    config.showNauseaOverlay = v;
                                    QolState.sync(config);
                                },
                                () -> config.showNauseaOverlay)
                                .setTooltip(v -> Component.translatable("voolkan.options.showNauseaOverlay.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.showTotemAnimation"),
                                v -> {
                                    config.showTotemAnimation = v;
                                    QolState.sync(config);
                                },
                                () -> config.showTotemAnimation)
                                .setTooltip(v -> Component.translatable("voolkan.options.showTotemAnimation.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.noOverlayReload"),
                                v -> {
                                    config.noOverlayReload = v;
                                    QolState.sync(config);
                                },
                                () -> config.noOverlayReload)
                                .setTooltip(v -> Component.translatable("voolkan.options.noOverlayReload.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.fadeless"),
                                v -> {
                                    config.fadeless = v;
                                    QolState.sync(config);
                                },
                                () -> config.fadeless)
                                .setTooltip(v -> Component.translatable("voolkan.options.fadeless.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.fastLanguageReload"),
                                v -> {
                                    config.fastLanguageReload = v;
                                    QolState.sync(config);
                                },
                                () -> config.fastLanguageReload)
                                .setTooltip(v -> Component.translatable("voolkan.options.fastLanguageReload.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.forceCloseLoadingScreen"),
                                v -> {
                                    config.forceCloseLoadingScreen = v;
                                    QolState.sync(config);
                                },
                                () -> config.forceCloseLoadingScreen)
                                .setTooltip(v -> Component.translatable("voolkan.options.forceCloseLoadingScreen.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.asyncPackScan"),
                                v -> {
                                    config.asyncPackScan = v;
                                    QolState.sync(config);
                                },
                                () -> config.asyncPackScan)
                                .setTooltip(v -> Component.translatable("voolkan.options.asyncPackScan.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.skipPackVersionWarnings"),
                                v -> {
                                    config.skipPackVersionWarnings = v;
                                    QolState.sync(config);
                                },
                                () -> config.skipPackVersionWarnings)
                                .setTooltip(v -> Component.translatable("voolkan.options.skipPackVersionWarnings.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.modelGapFix"),
                                v -> {
                                    boolean changed = config.modelGapFix != v;
                                    config.modelGapFix = v;
                                    QolState.sync(config);
                                    if (changed) {
                                        minecraft.reloadResourcePacks();
                                    }
                                },
                                () -> config.modelGapFix)
                                .setTooltip(v -> Component.translatable("voolkan.options.modelGapFix.tooltip"))
                }),
                OptionBlock.collapsible(
                        Component.translatable("voolkan.options.block.fogControls").getString(),
                        true,
                        BlockSummaries.fogControls(fogTerrainOption, fogWaterOption, fogLavaOption,
                                fogNetherOption, fogScaleOption),
                        new Option<?>[]{
                                fogTerrainOption,
                                fogWaterOption,
                                fogLavaOption,
                                fogNetherOption,
                                fogScaleOption
                        }
                ),
                OptionBlock.collapsible(
                        Component.translatable("voolkan.options.block.particleFilters").getString(),
                        true,
                        BlockSummaries.particleFilters(skipSelfPotionOption, skipExplosionOption,
                                skipRainSplashOption, skipBlockBreakOption, skipCritFlameOption,
                                particleFrustumOption, maxParticlesOption),
                        new Option<?>[]{
                                skipSelfPotionOption,
                                skipExplosionOption,
                                skipRainSplashOption,
                                skipBlockBreakOption,
                                skipCritFlameOption,
                                particleFrustumOption,
                                maxParticlesOption
                        }
                )
        };
    }

    public static OptionBlock[] getSystemOpts() {
        var miniHudOption = new SwitchOption(Component.translatable("voolkan.options.miniHud"),
                v -> {
                    config.miniHud = v;
                    QolState.sync(config);
                },
                () -> config.miniHud)
                .setTooltip(v -> Component.translatable("voolkan.options.miniHud.tooltip"));
        var miniHudCornerOption = new CyclingOption<>(Component.translatable("voolkan.options.miniHudCorner"),
                new Integer[]{0, 1, 2, 3},
                value -> {
                    config.miniHudCorner = value;
                    QolState.sync(config);
                },
                () -> Mth.clamp(config.miniHudCorner, 0, 3))
                .setTranslator(v -> Component.translatable(switch (v) {
                    case 1 -> "voolkan.options.miniHudCorner.topRight";
                    case 2 -> "voolkan.options.miniHudCorner.bottomLeft";
                    case 3 -> "voolkan.options.miniHudCorner.bottomRight";
                    default -> "voolkan.options.miniHudCorner.topLeft";
                }))
                .setTooltip(v -> Component.translatable("voolkan.options.miniHudCorner.tooltip"))
                .setVisibilityFn(() -> Boolean.TRUE.equals(miniHudOption.getNewValue()));
        miniHudOption.setOnChange(miniHudCornerOption::updateActiveState);

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.hardwareCache").getString(), new Option<?>[]{
                        new CyclingOption<>(Component.translatable("vulkanmod.options.deviceSelector"),
                                IntStream.range(-1, DeviceManager.suitableDevices.size())
                                        .boxed()
                                        .toArray(Integer[]::new),
                                value -> config.device = value,
                                () -> config.device)
                                .setTranslator(v -> Component.translatable(
                                        v == -1 ? "vulkanmod.options.deviceSelector.auto"
                                                : DeviceManager.suitableDevices.get(v).deviceName))
                                .setTooltip(v -> Component.literal(
                                        Component.translatable("vulkanmod.options.deviceSelector.tooltip").getString() + ": " +
                                                DeviceManager.device.deviceName)),
                        new CyclingOption<>(Component.translatable("voolkan.options.renderPath"),
                                RenderPath.Request.values(),
                                value -> config.renderPath = value.name().toLowerCase(java.util.Locale.ROOT),
                                () -> RenderPath.Request.parse(config.renderPath))
                                .setTranslator(v -> Component.translatable(switch (v) {
                                    case DYNAMIC -> "voolkan.options.renderPath.dynamic";
                                    case LEGACY -> "voolkan.options.renderPath.legacy";
                                    default -> "voolkan.options.renderPath.auto";
                                }))
                                .setTooltip(v -> Component.translatable("voolkan.options.renderPath.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.pipelineCache"),
                                v -> config.pipelineCache = v,
                                () -> config.pipelineCache)
                                .setTooltip(v -> Component.translatable("voolkan.options.pipelineCache.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.asyncScreenshots"),
                                v -> {
                                    config.asyncScreenshots = v;
                                    QolState.sync(config);
                                },
                                () -> config.asyncScreenshots)
                                .setTooltip(v -> Component.translatable("voolkan.options.asyncScreenshots.tooltip")),
                        new SwitchOption(Component.translatable("voolkan.options.copyScreenshotToClipboard"),
                                v -> {
                                    config.copyScreenshotToClipboard = v;
                                    QolState.sync(config);
                                },
                                () -> config.copyScreenshotToClipboard)
                                .setTooltip(v -> Component.translatable("voolkan.options.copyScreenshotToClipboard.tooltip")),
                        miniHudOption,
                        miniHudCornerOption,
                        new SwitchOption(Component.translatable("voolkan.options.showFrameTimeF3"),
                                v -> config.showFrameTimeF3 = v,
                                () -> config.showFrameTimeF3)
                                .setTooltip(v -> Component.translatable("voolkan.options.showFrameTimeF3.tooltip"))
                }),
                new OptionBlock(Component.translatable("voolkan.options.compat").getString(), new Option<?>[]{
                        new InfoOption(Component.translatable("voolkan.options.compat.renderPath"), CompatInfo::renderPath)
                                .setTooltip(v -> Component.translatable("voolkan.options.compat.renderPath.tooltip")),
                        new InfoOption(Component.translatable("voolkan.options.compat.gpu"), CompatInfo::gpu),
                        new InfoOption(Component.translatable("voolkan.options.compat.api"), CompatInfo::apiVersion),
                        new InfoOption(Component.translatable("voolkan.options.compat.dynamicRendering"), CompatInfo::dynamicRendering),
                        new InfoOption(Component.translatable("voolkan.options.compat.swapchainFormat"), CompatInfo::swapchainFormat)
                })
        };
    }

    /** Legacy alias kept for source compatibility with external callers. */
    public static OptionBlock[] getOptimizationOpts() {
        return getPerformanceOpts();
    }

    /** Legacy alias kept for source compatibility with external callers. */
    public static OptionBlock[] getOtherOpts() {
        return getSystemOpts();
    }
}
