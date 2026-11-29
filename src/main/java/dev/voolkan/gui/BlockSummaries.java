/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.gui;

import dev.voolkan.render.ChunkUploadBudget;
import net.minecraft.client.CloudStatus;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.option.Option;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Live active-override summary builders for collapsed {@code OptionBlock} headers.
 * Reads staged values ({@link Option#getNewValue()}) so summaries reflect presets and
 * pending edits immediately before Apply.
 */
public final class BlockSummaries {

    private BlockSummaries() {
    }

    public static Supplier<Component> dynamicFps(
            Option<Integer> backgroundFps,
            Option<Boolean> pauseOnMinimize,
            Option<Integer> backgroundVolume,
            Option<Integer> batteryFps
    ) {
        return () -> {
            List<String> parts = new ArrayList<>(4);
            int bgFps = backgroundFps.getNewValue();
            if (bgFps > 0) {
                parts.add(bgFps + " FPS");
            }
            if (Boolean.TRUE.equals(pauseOnMinimize.getNewValue())) {
                parts.add("Pause");
            }
            int vol = backgroundVolume.getNewValue();
            if (vol < 100) {
                parts.add(vol + "% vol");
            }
            if (batteryFps != null && batteryFps.getNewValue() > 0) {
                parts.add("Bat " + batteryFps.getNewValue());
            }
            if (parts.isEmpty()) {
                return Component.literal("Off");
            }
            return Component.literal(String.join(", ", parts));
        };
    }

    public static Supplier<Component> skyDetails(
            Option<CloudStatus> clouds,
            Option<Boolean> weather,
            Option<Boolean> sky,
            Option<Boolean> sunMoon,
            Option<Boolean> stars,
            Option<Boolean> beacons
    ) {
        return () -> {
            List<String> off = new ArrayList<>(6);
            if (clouds.getNewValue() == CloudStatus.OFF) {
                off.add("Clouds Off");
            }
            if (!Boolean.TRUE.equals(weather.getNewValue())) {
                off.add("Weather Off");
            }
            if (!Boolean.TRUE.equals(sky.getNewValue())) {
                off.add("Sky Off");
            }
            if (!Boolean.TRUE.equals(sunMoon.getNewValue())) {
                off.add("Sun/Moon Off");
            }
            if (!Boolean.TRUE.equals(stars.getNewValue())) {
                off.add("Stars Off");
            }
            if (!Boolean.TRUE.equals(beacons.getNewValue())) {
                off.add("Beacons Off");
            }
            if (off.isEmpty()) {
                return Component.literal("All On");
            }
            if (off.size() > 2) {
                return Component.literal(off.size() + " Off");
            }
            return Component.literal(String.join(", ", off));
        };
    }

    public static Supplier<Component> advancedEngine(
            Option<Boolean> indirectDraw,
            Option<Boolean> uniqueOpaqueLayer,
            Option<Integer> uploadBudget,
            Option<Integer> builderThreads
    ) {
        return () -> {
            List<String> parts = new ArrayList<>(3);
            int budget = uploadBudget.getNewValue();
            if (budget == ChunkUploadBudget.AUTO) {
                parts.add("Auto upload");
            } else if (budget >= ChunkUploadBudget.UNLIMITED) {
                parts.add("Unlimited upload");
            } else {
                parts.add(budget + "/frame");
            }
            parts.add(Boolean.TRUE.equals(indirectDraw.getNewValue()) ? "Indirect On" : "Indirect Off");
            int threads = builderThreads.getNewValue();
            if (threads > 0) {
                parts.add(threads + " threads");
            }
            return Component.literal(String.join(", ", parts));
        };
    }

    public static Supplier<Component> fogControls(
            Option<Boolean> terrain,
            Option<Boolean> water,
            Option<Boolean> lava,
            Option<Boolean> nether,
            Option<Integer> distanceScale
    ) {
        return () -> {
            boolean t = Boolean.TRUE.equals(terrain.getNewValue());
            boolean w = Boolean.TRUE.equals(water.getNewValue());
            boolean l = Boolean.TRUE.equals(lava.getNewValue());
            boolean n = Boolean.TRUE.equals(nether.getNewValue());
            int scale = distanceScale.getNewValue();

            if (!t && !w && !l && !n) {
                return Component.literal("All Off");
            }
            List<String> parts = new ArrayList<>(5);
            if (!t) parts.add("Terrain Off");
            if (!w) parts.add("Water Off");
            if (!l) parts.add("Lava Off");
            if (!n) parts.add("Nether Off");
            if (scale != 100) {
                parts.add(scale + "%");
            }
            if (parts.isEmpty()) {
                return Component.literal("Default");
            }
            if (parts.size() > 3) {
                int offCount = (t ? 0 : 1) + (w ? 0 : 1) + (l ? 0 : 1) + (n ? 0 : 1);
                return Component.literal(scale != 100 ? (offCount + " Off, " + scale + "%") : (offCount + " Off"));
            }
            return Component.literal(String.join(", ", parts));
        };
    }

    public static Supplier<Component> particleFilters(
            Option<Boolean> selfPotion,
            Option<Boolean> explosionSmoke,
            Option<Boolean> rainSplashes,
            Option<Boolean> blockBreak,
            Option<Boolean> critFlame,
            Option<Boolean> frustumCulling,
            Option<Integer> maxParticles
    ) {
        return () -> {
            int skipped = 0;
            if (Boolean.TRUE.equals(selfPotion.getNewValue())) skipped++;
            if (Boolean.TRUE.equals(explosionSmoke.getNewValue())) skipped++;
            if (Boolean.TRUE.equals(rainSplashes.getNewValue())) skipped++;
            if (Boolean.TRUE.equals(blockBreak.getNewValue())) skipped++;
            if (Boolean.TRUE.equals(critFlame.getNewValue())) skipped++;

            List<String> parts = new ArrayList<>(3);
            if (skipped > 0) {
                parts.add(skipped + " skipped");
            }
            if (Boolean.TRUE.equals(frustumCulling.getNewValue())) {
                parts.add("Frustum");
            }
            int cap = maxParticles.getNewValue();
            if (cap > 0) {
                parts.add("Max " + cap);
            }
            if (parts.isEmpty()) {
                return Component.literal("Default");
            }
            return Component.literal(String.join(", ", parts));
        };
    }
}
