package net.vulkanmod.config.option;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * disable the indirect draw option when the device does not support it;
 * frame queue of 1, low-latency and swapchain image-count options;
 * regroup latency controls onto a dedicated Latency block on the Video page, add block titles across all pages,
 * read-only Compatibility block, Presets row (including Competitive & Battery), World Resolution, background/battery FPS caps,
 * block entity distance, chunk upload budget, particle limit, unified Present Mode selector, F3 frame-time and compact Mini-HUD toggles,
 * Dynamic FPS+ controls (pause on minimize, background volume), select the active monitor before validating video modes and sync fallback modes,
 * and macOS fullscreen/swapchain options.
 */

import com.mojang.blaze3d.platform.Window;
import dev.voolkan.compat.CompatInfo;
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

        OptionPage page = new OptionPage(
                Component.translatable("vulkanmod.options.pages.video").getString(),
                Options.getVideoOpts()
        );
        optionPages.add(page);

        page = new OptionPage(
                Component.translatable("vulkanmod.options.pages.graphics").getString(),
                Options.getGraphicsOpts()
        );
        optionPages.add(page);

        page = new OptionPage(
                Component.translatable("vulkanmod.options.pages.optimizations").getString(),
                Options.getOptimizationOpts()
        );
        optionPages.add(page);

        page = new OptionPage(
                Component.translatable("vulkanmod.options.pages.other").getString(),
                Options.getOtherOpts()
        );
        optionPages.add(page);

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

        // Display block
        List<Option<?>> displayOptions = new ArrayList<>();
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
        displayOptions.add(new RangeOption(Component.translatable("voolkan.options.worldScale"),
                WorldScale.MIN_SCALE, WorldScale.MAX_SCALE, WorldScale.STEP,
                value -> Component.literal(value + "%"),
                value -> config.worldScale = value,
                () -> WorldScale.clampScale(config.worldScale))
                .setTooltip(v -> Component.translatable("voolkan.options.worldScale.tooltip"))
                .setImpact(PerformanceImpact.HIGH));

        // Dedicated Latency block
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
                () -> {
                    PresentModeOption current = PresentModeOption.fromConfig(config.presentMode);
                    return SwapChain.isPresentModeSupported(current) ? current : PresentModeOption.AUTO;
                })
                .setTranslator(PresentModeOption::displayName)
                .setTooltip(v -> Component.translatable("voolkan.options.presentMode.tooltip"));
        var vsyncOption = new SwitchOption(Component.translatable("options.vsync"),
                value -> {
                    mcOptions.enableVsync().set(value);
                    window.updateVsync(value);
                },
                () -> mcOptions.enableVsync().get())
                .setActivationFn(() -> presentModeOption.getNewValue() == PresentModeOption.AUTO);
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
        latencyOptions.add(new RangeOption(Component.translatable("voolkan.options.backgroundFps"),
                0, 60, 5,
                value -> value == 0
                        ? Component.translatable("options.off")
                        : Component.literal(String.valueOf(value)),
                value -> config.backgroundFps = value,
                () -> config.backgroundFps)
                .setTooltip(v -> Component.translatable("voolkan.options.backgroundFps.tooltip")));
        latencyOptions.add(new SwitchOption(Component.translatable("voolkan.options.pauseOnMinimize"),
                v -> {
                    config.pauseOnMinimize = v;
                    QolState.sync(config);
                },
                () -> config.pauseOnMinimize)
                .setTooltip(v -> Component.translatable("voolkan.options.pauseOnMinimize.tooltip")));
        latencyOptions.add(new RangeOption(Component.translatable("voolkan.options.backgroundVolume"),
                0, 100, 5,
                value -> Component.literal(value + "%"),
                value -> {
                    config.backgroundVolume = value;
                    QolState.sync(config);
                },
                () -> Mth.clamp(config.backgroundVolume, 0, 100))
                .setTooltip(v -> Component.translatable("voolkan.options.backgroundVolume.tooltip")));
        if (PowerSources.get().isSupported()) {
            latencyOptions.add(new RangeOption(Component.translatable("voolkan.options.batteryFps"),
                    0, 120, 10,
                    value -> value == 0
                            ? Component.translatable("options.off")
                            : Component.literal(String.valueOf(value)),
                    value -> config.batteryFps = value,
                    () -> config.batteryFps)
                    .setTooltip(v -> Component.translatable("voolkan.options.batteryFps.tooltip")));
        }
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

        return new OptionBlock[]{
                new OptionBlock("", new Option<?>[]{
                        presetOption
                }),
                new OptionBlock(Component.translatable("voolkan.options.block.display").getString(),
                        displayOptions.toArray(new Option<?>[0])),
                new OptionBlock(Component.translatable("voolkan.options.block.latency").getString(),
                        latencyOptions.toArray(new Option<?>[0])),
                new OptionBlock(Component.translatable("voolkan.options.block.interface").getString(), new Option<?>[]{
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

    public static OptionBlock[] getGraphicsOpts() {
        var texFilteringOption = new CyclingOption<>(Component.translatable("options.textureFiltering"),
                                                     TextureFilteringMethod.values(),
                                                     value -> {
                                                         var oldValue = mcOptions.textureFiltering()
                                                                                        .get();

                                                         if ((oldValue == TextureFilteringMethod.ANISOTROPIC && value != TextureFilteringMethod.ANISOTROPIC)
                                                             || (value == TextureFilteringMethod.ANISOTROPIC && oldValue != TextureFilteringMethod.ANISOTROPIC)) {
                                                             minecraft.delayTextureReload();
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
                                                          WorldRenderer.getInstance()
                                                                       .resetSampler();
                                                      }

                                                      mcOptions.maxAnisotropyBit()
                                                                      .set(value);
                                                  },
                                                  () -> mcOptions.maxAnisotropyBit()
                                                                        .get())
                .setTranslator((value) -> Component.translatable("options.multiplier", Integer.toString(1 << value)))
                .setTooltip(v -> Component.translatable("options.maxAnisotropy.tooltip"));

        maxAnisotropyOption.setActivationFn(() -> texFilteringOption.getNewValue() == TextureFilteringMethod.ANISOTROPIC);
        texFilteringOption.setOnChange(maxAnisotropyOption::updateActiveState);

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.chunks").getString(), new Option<?>[]{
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
                                .setTranslator(PrioritizeChunkUpdates::caption)
                }),
                new OptionBlock(Component.translatable("voolkan.options.block.visuals").getString(), new Option<?>[]{
                        new CyclingOption<>(Component.translatable("options.graphics.preset"),
                                new GraphicsPreset[]{GraphicsPreset.FAST, GraphicsPreset.FANCY, GraphicsPreset.CUSTOM},
                                value -> mcOptions.graphicsPreset().set(value),
                                () -> mcOptions.graphicsPreset().get())
                                .setTranslator(g -> Component.translatable(g.getKey())),
                        texFilteringOption,
                        maxAnisotropyOption,
                        new CyclingOption<>(Component.translatable("options.particles"),
                                            new ParticleStatus[]{ParticleStatus.MINIMAL, ParticleStatus.DECREASED, ParticleStatus.ALL},
                                            value -> mcOptions.particles().set(value),
                                            () -> mcOptions.particles().get())
                                .setImpact(PerformanceImpact.MEDIUM)
                                .setTranslator(ParticleStatus::caption),
                        new CyclingOption<>(Component.translatable("voolkan.options.maxParticles"),
                                            ParticleCap.OPTION_VALUES,
                                            value -> config.maxParticles = value,
                                            () -> ParticleCap.normalizeOptionValue(config.maxParticles))
                                .setTranslator(v -> v == ParticleCap.UNLIMITED
                                        ? Component.translatable("voolkan.options.maxParticles.unlimited")
                                        : Component.literal(String.valueOf(v)))
                                .setTooltip(v -> Component.translatable("voolkan.options.maxParticles.tooltip"))
                                .setImpact(PerformanceImpact.MEDIUM),
                        new CyclingOption<>(Component.translatable("options.renderClouds"),
                                            CloudStatus.values(),
                                            value -> mcOptions.cloudStatus().set(value),
                                            () -> mcOptions.cloudStatus().get())
                                .setTranslator(CloudStatus::caption),
                        new RangeOption(Component.translatable("options.renderCloudsDistance"),
                                        2, 128, 1,
                                        value -> mcOptions.cloudRange().set(value),
                                        () -> mcOptions.cloudRange().get()),
                        new SwitchOption(Component.translatable("options.cutoutLeaves"),
                                         value -> mcOptions.cutoutLeaves().set(value),
                                         () -> mcOptions.cutoutLeaves().get())
                                .setTooltip(value -> Component.translatable("options.cutoutLeaves.tooltip")),
                        new RangeOption(Component.translatable("options.chunkFade"),
                                        0, 40, 1,
                                        (value) -> mcOptions.chunkSectionFadeInTime().set(value / 20.0),
                                        () -> (int) (mcOptions.chunkSectionFadeInTime().get() * 20))
                                .setTranslator(value -> Component.literal(String.valueOf(value / 20.0f)))
                                .setTooltip(v -> Component.translatable("options.chunkFade.tooltip")),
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
                                () -> mcOptions.biomeBlendRadius().get())
                }),
                new OptionBlock(Component.translatable("voolkan.options.block.entities").getString(), new Option<?>[]{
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
                        new RangeOption(Component.translatable("voolkan.options.blockEntityDistance"),
                                        16, 128, 8,
                                        value -> Component.translatable("voolkan.options.blockEntityDistance.value", value),
                                        value -> config.blockEntityDistance = value,
                                        () -> Mth.clamp(config.blockEntityDistance, 16, 128))
                                        .setTooltip(v -> Component.translatable("voolkan.options.blockEntityDistance.tooltip"))
                                        .setImpact(PerformanceImpact.MEDIUM),
                        new CyclingOption<>(Component.translatable("options.mipmapLevels"),
                                new Integer[]{0,1,2,3,4},
                                value -> {
                                    mcOptions.mipmapLevels().set(value);
                                    minecraft.updateMaxMipLevel(value);
                                    minecraft.delayTextureReload();
                                },
                                () -> mcOptions.mipmapLevels().get())
                                .setTranslator(v -> Component.literal(String.valueOf(v)))
                                .setImpact(PerformanceImpact.LOW),
                        new RangeOption(Component.translatable("options.weatherRadius"),
                                        3, 10, 1,
                                        value -> mcOptions.weatherRadius().set(value),
                                        () -> mcOptions.weatherRadius().get())
                                .setTooltip(value -> Component.translatable("options.weatherRadius.tooltip")),
                        new SwitchOption(Component.translatable("options.vignette"),
                                         value -> mcOptions.vignette().set(value),
                                         () -> mcOptions.vignette().get())
                                .setTooltip(value -> Component.translatable("options.vignette.tooltip")),
                })
        };
    }

    public static OptionBlock[] getOptimizationOpts() {
        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.performance").getString(), new Option<?>[]{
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
                        new SwitchOption(Component.translatable("vulkanmod.options.uniqueOpaqueLayer"),
                                v -> {
                                    config.uniqueOpaqueLayer = v;
                                    TerrainRenderType.updateMapping();
                                    minecraft.levelRenderer.allChanged();
                                },
                                () -> config.uniqueOpaqueLayer)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.uniqueOpaqueLayer.tooltip"))
                                .setImpact(PerformanceImpact.HIGH),
                        new SwitchOption(Component.translatable("vulkanmod.options.backfaceCulling"),
                                v -> {
                                    config.backFaceCulling = v;
                                    minecraft.levelRenderer.allChanged();
                                },
                                () -> config.backFaceCulling)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.backfaceCulling.tooltip"))
                                .setImpact(PerformanceImpact.HIGH),
                        new SwitchOption(Component.translatable("vulkanmod.options.indirectDraw"),
                                v -> config.indirectDraw = v,
                                () -> config.indirectDraw)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.indirectDraw.tooltip"))
                                .setActivationFn(() -> DeviceManager.device.isDrawIndirectSupported())
                                .setImpact(PerformanceImpact.HIGH),
                        new RangeOption(Component.translatable("voolkan.options.chunkUploadBudget"),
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
                                .setImpact(PerformanceImpact.MEDIUM)
                })
        };
    }

    public static OptionBlock[] getOtherOpts() {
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
                .setActivationFn(() -> Boolean.TRUE.equals(miniHudOption.getNewValue()));
        miniHudOption.setOnChange(miniHudCornerOption::updateActiveState);

        return new OptionBlock[]{
                new OptionBlock(Component.translatable("voolkan.options.block.engine").getString(), new Option<?>[]{
                        new RangeOption(Component.translatable("vulkanmod.options.builderThreads"),
                                0, Math.max(0, Runtime.getRuntime().availableProcessors() - 1), 1,
                                value -> {
                                    config.builderThreads = value;
                                    WorldRenderer.getInstance().getTaskDispatcher().createThreads(value);
                                },
                                () -> config.builderThreads)
                                .setTranslator(v -> v == 0
                                        ? Component.translatable("vulkanmod.options.builderThreads.auto")
                                        : Component.literal(String.valueOf(v))),
                        new SwitchOption(Component.translatable("vulkanmod.options.textureAnimations"),
                                v -> config.textureAnimations = v,
                                () -> config.textureAnimations),
                        new SwitchOption(Component.translatable("voolkan.options.showFrameTimeF3"),
                                v -> config.showFrameTimeF3 = v,
                                () -> config.showFrameTimeF3)
                                .setTooltip(v -> Component.translatable("voolkan.options.showFrameTimeF3.tooltip")),
                        miniHudOption,
                        miniHudCornerOption
                }),
                new OptionBlock(Component.translatable("voolkan.options.block.system").getString(), new Option<?>[]{
                        new SwitchOption(Component.translatable("vulkanmod.options.wayland"),
                                         v -> config.useWayland = v,
                                         () -> config.useWayland)
                                .setActivationFn(Platform::isLinux)
                                .setTooltip(v -> Component.translatable("vulkanmod.options.wayland.tooltip")),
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
                                                DeviceManager.device.deviceName))
                })
        };
    }
}
