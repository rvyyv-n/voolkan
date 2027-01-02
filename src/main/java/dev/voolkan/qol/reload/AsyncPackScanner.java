/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.reload;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Parallel pack folder scanner backed by a bounded daemon worker pool and {@link PackMetadataCache}.
 * <p>
 * All {@code PackRepository} mutations remain strictly on the calling/main thread: worker threads
 * only inspect files and parse immutable {@link Pack.Metadata} records.
 */
public final class AsyncPackScanner {

    private static final Logger LOGGER = LoggerFactory.getLogger("voolkan-pack-scan");
    private static final int WORKER_COUNT = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    private static final AtomicInteger THREAD_ID = new AtomicInteger(1);
    private static final PackSelectionConfig PREWARM_SELECTION_CONFIG =
            new PackSelectionConfig(false, Pack.Position.TOP, false);

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(WORKER_COUNT, runnable -> {
        Thread thread = new Thread(runnable, "voolkan-pack-scan-" + THREAD_ID.getAndIncrement());
        thread.setDaemon(true);
        thread.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        return thread;
    });

    private record DiscoveredPack(Path path, Pack.ResourcesSupplier supplier) {
    }

    private AsyncPackScanner() {
    }

    public static void submitBackgroundTask(Runnable task) {
        EXECUTOR.execute(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                LOGGER.debug("Background pack cache task failed: {}", t.getMessage());
            }
        });
    }

    /**
     * Discovers packs in {@code folder} and parses uncached {@code pack.mcmeta} metadata in parallel
     * across the bounded daemon pool, then delivers all valid {@link Pack} instances to {@code consumer}
     * on the calling thread in deterministic discovery order.
     */
    public static void loadFolderPacksParallel(
            Path folder,
            DirectoryValidator validator,
            PackType packType,
            PackSelectionConfig selectionConfig,
            Function<Path, PackLocationInfo> infoFactory,
            Consumer<Pack> consumer
    ) throws IOException {
        FileUtil.createDirectoriesSafe(folder);
        List<DiscoveredPack> discovered = new ArrayList<>();
        FolderRepositorySource.discoverPacks(folder, validator, (path, supplier) ->
                discovered.add(new DiscoveredPack(path, supplier))
        );

        if (discovered.isEmpty()) {
            return;
        }

        if (discovered.size() == 1) {
            DiscoveredPack single = discovered.get(0);
            Pack pack = PackMetadataCache.readMetaAndCreate(
                    single.path(),
                    infoFactory.apply(single.path()),
                    single.supplier(),
                    packType,
                    selectionConfig
            );
            if (pack != null) {
                consumer.accept(pack);
            }
            return;
        }

        List<CompletableFuture<Pack>> futures = new ArrayList<>(discovered.size());
        for (DiscoveredPack entry : discovered) {
            PackLocationInfo info = infoFactory.apply(entry.path());
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    return PackMetadataCache.readMetaAndCreate(
                            entry.path(),
                            info,
                            entry.supplier(),
                            packType,
                            selectionConfig
                    );
                } catch (Throwable t) {
                    LOGGER.warn("Failed to read pack metadata for {}: {}", entry.path(), t.getMessage());
                    return null;
                }
            }, EXECUTOR));
        }

        for (CompletableFuture<Pack> future : futures) {
            Pack pack = future.join();
            if (pack != null) {
                consumer.accept(pack);
            }
        }
    }

    /**
     * Warms {@link PackMetadataCache} for {@code packDir} completely off the main thread without
     * blocking any worker thread on sub-tasks, then invokes {@code onMainThreadComplete} on the
     * client main thread so {@code PackSelectionScreen} can refresh its {@code PackRepository}
     * without stalling the UI thread.
     */
    public static void prewarmFolderAsync(Path packDir, Minecraft mc, Runnable onMainThreadComplete) {
        prewarmFolderAsync(packDir, PackType.CLIENT_RESOURCES, mc, onMainThreadComplete);
    }

    public static void prewarmFolderAsync(Path packDir, PackType packType, Minecraft mc, Runnable onMainThreadComplete) {
        PackType effectiveType = packType != null ? packType : PackType.CLIENT_RESOURCES;
        DirectoryValidator validator = mc.directoryValidator();
        CompletableFuture.supplyAsync(() -> {
            List<DiscoveredPack> discovered = new ArrayList<>();
            try {
                FileUtil.createDirectoriesSafe(packDir);
                FolderRepositorySource.discoverPacks(packDir, validator, (path, supplier) ->
                        discovered.add(new DiscoveredPack(path, supplier))
                );
            } catch (Throwable t) {
                LOGGER.debug("Async pack folder discovery failed for {}: {}", packDir, t.getMessage());
            }
            return discovered;
        }, EXECUTOR).thenCompose(discovered -> {
            if (discovered.isEmpty()) {
                return CompletableFuture.completedFuture(null);
            }
            CompletableFuture<?>[] tasks = new CompletableFuture<?>[discovered.size()];
            for (int i = 0; i < discovered.size(); i++) {
                DiscoveredPack entry = discovered.get(i);
                tasks[i] = CompletableFuture.runAsync(() -> {
                    try {
                        String name = entry.path().getFileName().toString();
                        PackLocationInfo info = new PackLocationInfo(
                                "file/" + name,
                                Component.literal(name),
                                PackSource.DEFAULT,
                                Optional.empty()
                        );
                        PackMetadataCache.readMetaAndCreate(
                                entry.path(),
                                info,
                                entry.supplier(),
                                effectiveType,
                                PREWARM_SELECTION_CONFIG
                        );
                    } catch (Throwable t) {
                        LOGGER.debug("Async pack metadata prewarm failed for {}: {}", entry.path(), t.getMessage());
                    }
                }, EXECUTOR);
            }
            return CompletableFuture.allOf(tasks);
        }).whenComplete((ignored, error) -> mc.execute(onMainThreadComplete));
    }
}
