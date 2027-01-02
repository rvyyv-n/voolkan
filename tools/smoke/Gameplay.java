// SPDX-License-Identifier: LGPL-3.0-only
package dev.voolkan.smoke;

import dev.voolkan.cache.PipelineWarmup;
import dev.voolkan.cache.ShaderBinaryCache;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.vulkanmod.vulkan.memory.MemoryManager;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.voolkan.smoke.Probe.*;

public final class Gameplay {
    private enum Stage { SETUP, WARMUP, STILL, DEPART, FLIGHT, ARRIVAL, PLACE, BLOCK, EXIT }
    private static final BlockPos TARGET = new BlockPos(16, 140, 545);
    private static final long SECOND = 1_000_000_000L;
    private static final int STEPS = 340;
    private static final LongArrayList frames = new LongArrayList();
    private static final List<Map<String, Object>> samples = new ArrayList<>();
    private static Stage stage = Stage.SETUP;
    private static long start, last, lastSample, settled;
    private static int steps;
    private static long lastProgress;

    // Drive the normal movement packet path at fixed game ticks, independent of FPS.
    public static void tick(Minecraft mc) {
        if (stage == Stage.WARMUP && mc.player != null && mc.player.isCreative()
                && mc.player.getAbilities().mayfly && !mc.player.getAbilities().flying) {
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
            mc.player.setDeltaMovement(0, 0, 0);
            mc.player.setPos(13.5, 140, 1.5);
        }
        if (stage != Stage.FLIGHT || steps >= STEPS) return;
        steps++;
        mc.player.setDeltaMovement(0, 0, 0);
        mc.player.setPos(13.5, 140, 1.5 + 544.0 * steps / STEPS);
        mc.player.setYRot(-90f * steps / STEPS);
    }

    private static void setup(Minecraft mc) {
        // Prime management beans before scheduling the server teleport.
        sample(mc, System.nanoTime());
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var level = server.overworld();
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            level.setDayTime(6000);
            level.setWeatherParameters(100000, 0, false, false);
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, 13.5, 140, 1.5, Set.of(), 0, 18, true);
            player.getInventory().setSelectedItem(new ItemStack(Blocks.GOLD_BLOCK));
        });
        stage = Stage.WARMUP;
    }

    private static void begin(Minecraft mc, Stage next, long now) {
        stage = next;
        start = last = now;
        frames.clear();
        samples.clear();
        sample(mc, now);
        System.out.println("Measuring " + stage);
    }

    private static void sample(Minecraft mc, long now) {
        var row = new LinkedHashMap<String, Object>();
        var runtime = Runtime.getRuntime();
        var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        long count = 0, ms = 0;
        for (var gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            count += gc.getCollectionCount();
            ms += gc.getCollectionTime();
        }
        row.put("ms", (now - start) / 1e6);
        row.put("cpuNs", os.getProcessCpuTime());
        row.put("heapMiB", (runtime.totalMemory() - runtime.freeMemory()) >> 20);
        try {
            for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (line.startsWith("VmRSS:")) row.put("rssMiB", Long.parseLong(line.split("\\s+")[1]) / 1024.0);
            }
        } catch (IOException ignored) {
            // Report missing process RSS separately from JVM heap usage.
        }
        row.put("gcCount", count);
        row.put("gcMs", ms);
        row.put("trackedMiB", MemoryManager.getInstance().getAllocatedDeviceMemoryMB());
        row.put("chunks", mc.level.getChunkSource().getLoadedChunksCount());
        row.put("hits", ShaderBinaryCache.getHits());
        row.put("misses", ShaderBinaryCache.getMisses());
        row.put("xyz", List.of(mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        row.put("yaw", mc.player.getYRot());
        row.put("pitch", mc.player.getXRot());
        samples.add(row);
        lastSample = now;
    }

    private static void end(Minecraft mc, long now, String name, Stage next) {
        if (lastSample != now) sample(mc, now);
        data.put(name, Map.of("startNs", start, "framesNs", frames.toLongArray(),
                "samples", List.copyOf(samples)));
        stage = next;
        start = now;
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    public static void frame(Minecraft mc, long now) {
        if (capturing) return;
        var p = mc.player;
        var level = mc.level;
        var server = mc.getSingleplayerServer();
        long elapsed = now - start;
        if (stage == Stage.STILL || stage == Stage.FLIGHT || stage == Stage.BLOCK) {
            frames.add(now - last);
            last = now;
            if (now - lastSample >= SECOND / 2) sample(mc, now);
            require(p.getAbilities().flying && level.getDayTime() == 6000 && !level.isRaining(),
                    "Unexpected flight, time or weather");
            require(mc.getFramerateLimitTracker().getFramerateLimit() == 260, "FPS throttled");
        }
        switch (stage) {
            case SETUP -> setup(mc);
            case WARMUP -> {
                var warm = PipelineWarmup.getProgress();
                if (now - lastProgress > 5 * SECOND) {
                    lastProgress = now;
                    System.out.printf("Warmup %s, chunks=%d, flying=%s, position=%s, time=%d%n",
                            warm, level.getChunkSource().getLoadedChunksCount(), p.getAbilities().flying,
                            p.position(), level.getDayTime());
                }
                if (now - ready < 8 * SECOND || warm.active() || level.getChunkSource().getLoadedChunksCount() < 1057
                        || !p.getAbilities().flying || level.getDayTime() != 6000 || level.isRaining()) {
                    settled = 0;
                    return;
                }
                if (settled == 0) settled = now;
                if (now - settled < 2 * SECOND) return;
                require(!level.getChunkSource().hasChunk(0, 34), "Destination already loaded");
                data.put("warmupMs", (now - ready) / 1e6);
                data.put("pipelines", warm.completed());
                data.put("dayTime", level.getDayTime());
                data.put("rain", level.isRaining());
                begin(mc, Stage.STILL, now);
            }
            case STILL -> {
                if (elapsed < 8 * SECOND) return;
                end(mc, now, "stationary", Stage.DEPART);
                capture(mc, "stationary");
            }
            case DEPART -> {
                if (elapsed >= SECOND) begin(mc, Stage.FLIGHT, now);
            }
            case FLIGHT -> {
                if (steps < STEPS) return;
                end(mc, now, "flight", Stage.ARRIVAL);
            }
            case ARRIVAL -> {
                if (elapsed < 4 * SECOND || !level.getChunkSource().hasChunk(0, 34)
                        || level.getChunkSource().getLoadedChunksCount() < 1057) return;
                var id = p.getUUID();
                var position = server.submit(() -> {
                    var world = server.overworld();
                    require(world.getBlockState(TARGET).isAir(), "Placement obstructed");
                    world.setBlockAndUpdate(TARGET.east(), Blocks.STONE.defaultBlockState());
                    return server.getPlayerList().getPlayer(id).position();
                }).join();
                data.put("serverArrival", List.of(position.x, position.y, position.z));
                data.put("newChunk", level.getChunkSource().hasChunk(0, 34));
                data.put("steps", steps);
                stage = Stage.PLACE;
                start = now;
            }
            case PLACE -> {
                if (elapsed < SECOND || !level.getBlockState(TARGET.east()).is(Blocks.STONE)) return;
                if (!data.containsKey("before")) {
                    require(level.getBlockState(TARGET).isAir(), "Expected air");
                    data.put("before", "air");
                    capture(mc, "flight");
                    start = now;
                    return;
                }
                if (!(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(TARGET.east())))
                    throw new IllegalStateException("Camera missed backing stone: " + mc.hitResult);
                require(p.getMainHandItem().is(Blocks.GOLD_BLOCK.asItem()), "No gold in hand");
                begin(mc, Stage.BLOCK, now);
                require(mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit).consumesAction(), "Place failed");
            }
            case BLOCK -> {
                if (elapsed < 4 * SECOND) return;
                end(mc, now, "block", Stage.EXIT);
                require(level.getBlockState(TARGET).is(Blocks.GOLD_BLOCK)
                        && server.submit(() -> server.overworld().getBlockState(TARGET).is(Blocks.GOLD_BLOCK)).join(),
                        "Gold missing on client or server");
                data.put("after", "gold_block");
                capture(mc, "block");
            }
            case EXIT -> finish(mc);
        }
    }
}
