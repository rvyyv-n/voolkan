/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.reload;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.world.flag.FeatureFlagSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Thread-safe in-memory and lightweight disk cache for parsed {@link Pack.Metadata}.
 * <p>
 * Entries are keyed by {@code (canonicalPath, packType)} and validated against
 * {@code (fileSize, lastModifiedMillis, gameVersionId)} so any modified zip or folder pack
 * automatically invalidates its cached metadata. Never caches baked models or textures (D4).
 */
public final class PackMetadataCache {

    private static final Logger LOGGER = LoggerFactory.getLogger("voolkan-pack-cache");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int MAX_ENTRIES = 1024;
    private static final String CACHE_DIR_NAME = ".voolkan-cache";
    private static final String CACHE_FILE_NAME = "pack-meta.json";

    private static final ConcurrentHashMap<String, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static volatile boolean diskLoaded = false;
    private static final Object DISK_LOAD_LOCK = new Object();
    private static final AtomicBoolean SAVE_SCHEDULED = new AtomicBoolean(false);
    private static final AtomicBoolean SAVE_DIRTY = new AtomicBoolean(false);
    private static final Object DISK_WRITE_LOCK = new Object();

    private record FileStamp(String canonicalPath, long size, long lastModifiedMillis) {
    }

    private record CacheEntry(
            long size,
            long lastModifiedMillis,
            String gameVersionId,
            Pack.Metadata metadata,
            boolean missingMetadata
    ) {
    }

    private PackMetadataCache() {
    }

    /**
     * Reads {@link Pack.Metadata} from cache if the underlying zip/folder pack is unchanged,
     * otherwise parses it via vanilla {@link Pack#readPackMetadata} and updates the cache.
     */
    public static Pack readMetaAndCreate(
            Path packPath,
            PackLocationInfo locationInfo,
            Pack.ResourcesSupplier resourcesSupplier,
            PackType packType,
            PackSelectionConfig selectionConfig
    ) {
        ensureDiskLoaded();

        FileStamp stamp = statPack(packPath);
        String gameVersionId = SharedConstants.getCurrentVersion().id();
        String key = stamp != null ? buildKey(stamp.canonicalPath(), packType) : null;

        if (key != null) {
            CacheEntry cached = CACHE.get(key);
            if (cached != null
                    && cached.size() == stamp.size()
                    && cached.lastModifiedMillis() == stamp.lastModifiedMillis()
                    && cached.gameVersionId().equals(gameVersionId)) {
                if (cached.missingMetadata() || cached.metadata() == null) {
                    return null;
                }
                return new Pack(locationInfo, resourcesSupplier, cached.metadata(), selectionConfig);
            }
        }

        PackFormat packFormat = SharedConstants.getCurrentVersion().packVersion(packType);
        Pack.Metadata metadata = Pack.readPackMetadata(locationInfo, resourcesSupplier, packFormat, packType);

        if (key != null) {
            if (CACHE.size() >= MAX_ENTRIES) {
                CACHE.clear();
            }
            CACHE.put(key, new CacheEntry(
                    stamp.size(),
                    stamp.lastModifiedMillis(),
                    gameVersionId,
                    metadata,
                    metadata == null
            ));
            scheduleAsyncSave();
        }

        return metadata != null ? new Pack(locationInfo, resourcesSupplier, metadata, selectionConfig) : null;
    }

    private static String buildKey(String canonicalPath, PackType packType) {
        return packType.name() + "|" + canonicalPath;
    }

    private static FileStamp statPack(Path packPath) {
        try {
            Path normalized = packPath.toAbsolutePath().normalize();
            BasicFileAttributes attrs = Files.readAttributes(normalized, BasicFileAttributes.class);
            if (attrs.isDirectory()) {
                Path mcmeta = normalized.resolve("pack.mcmeta");
                if (!Files.isRegularFile(mcmeta)) {
                    return new FileStamp(normalized.toString(), -1L, attrs.lastModifiedTime().toMillis());
                }
                BasicFileAttributes metaAttrs = Files.readAttributes(mcmeta, BasicFileAttributes.class);
                return new FileStamp(normalized.toString(), metaAttrs.size(), metaAttrs.lastModifiedTime().toMillis());
            }
            return new FileStamp(normalized.toString(), attrs.size(), attrs.lastModifiedTime().toMillis());
        } catch (IOException ignored) {
            return null;
        }
    }

    private static Path resolveCacheFile() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gameDirectory != null) {
                return mc.gameDirectory.toPath().resolve(CACHE_DIR_NAME).resolve(CACHE_FILE_NAME);
            }
        } catch (Throwable ignored) {
            // Fall back to current working directory when Minecraft instance is not yet initialized.
        }
        return Path.of(CACHE_DIR_NAME, CACHE_FILE_NAME);
    }

    private static void ensureDiskLoaded() {
        if (diskLoaded) {
            return;
        }
        synchronized (DISK_LOAD_LOCK) {
            if (diskLoaded) {
                return;
            }
            try {
                loadCacheFromDisk();
            } finally {
                diskLoaded = true;
            }
        }
    }

    private static void loadCacheFromDisk() {
        Path cacheFile = resolveCacheFile();
        if (!Files.isRegularFile(cacheFile)) {
            return;
        }

        String currentVersion = SharedConstants.getCurrentVersion().id();
        try (BufferedReader reader = Files.newBufferedReader(cacheFile, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            JsonObject root = parsed.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                if (CACHE.size() >= MAX_ENTRIES) {
                    break;
                }
                if (!entry.getValue().isJsonObject()) {
                    continue;
                }
                CacheEntry decoded = decodeEntry(entry.getValue().getAsJsonObject(), currentVersion);
                if (decoded != null) {
                    CACHE.putIfAbsent(entry.getKey(), decoded);
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Ignoring unreadable pack metadata cache {}: {}", cacheFile, e.getMessage());
        }
    }

    private static CacheEntry decodeEntry(JsonObject obj, String currentVersion) {
        try {
            if (!obj.has("v") || !currentVersion.equals(obj.get("v").getAsString())) {
                return null;
            }
            long size = obj.get("s").getAsLong();
            long mtime = obj.get("m").getAsLong();
            boolean missing = obj.has("x") && obj.get("x").getAsBoolean();
            if (missing) {
                return new CacheEntry(size, mtime, currentVersion, null, true);
            }

            JsonElement descEl = obj.get("d");
            if (descEl == null) {
                return null;
            }
            Component description = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, descEl)
                    .result()
                    .orElse(null);
            if (description == null) {
                return null;
            }

            PackCompatibility compatibility = PackCompatibility.valueOf(obj.get("c").getAsString());
            List<String> overlays = List.of();
            if (obj.has("o") && obj.get("o").isJsonArray()) {
                JsonArray arr = obj.getAsJsonArray("o");
                if (!arr.isEmpty()) {
                    List<String> parsedOverlays = new ArrayList<>(arr.size());
                    for (JsonElement el : arr) {
                        parsedOverlays.add(el.getAsString());
                    }
                    overlays = List.copyOf(parsedOverlays);
                }
            }

            Pack.Metadata metadata = new Pack.Metadata(description, compatibility, FeatureFlagSet.of(), overlays);
            return new CacheEntry(size, mtime, currentVersion, metadata, false);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void scheduleAsyncSave() {
        SAVE_DIRTY.set(true);
        if (!SAVE_SCHEDULED.compareAndSet(false, true)) {
            return;
        }
        AsyncPackScanner.submitBackgroundTask(() -> {
            try {
                while (SAVE_DIRTY.getAndSet(false)) {
                    writeCacheToDisk();
                }
            } finally {
                SAVE_SCHEDULED.set(false);
                if (SAVE_DIRTY.get()) {
                    scheduleAsyncSave();
                }
            }
        });
    }

    private static void writeCacheToDisk() {
        synchronized (DISK_WRITE_LOCK) {
            Path cacheFile = resolveCacheFile();
            Path tempFile = null;
            try {
                Path parent = cacheFile.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }

                JsonObject root = new JsonObject();
                for (Map.Entry<String, CacheEntry> entry : CACHE.entrySet()) {
                    JsonObject encoded = encodeEntry(entry.getValue());
                    if (encoded != null) {
                        root.add(entry.getKey(), encoded);
                    }
                }

                tempFile = Files.createTempFile(parent != null ? parent : Path.of("."), CACHE_FILE_NAME + ".", ".tmp");
                try (BufferedWriter writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                    GSON.toJson(root, writer);
                }
                try {
                    Files.move(tempFile, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(tempFile, cacheFile, StandardCopyOption.REPLACE_EXISTING);
                }
                tempFile = null;
            } catch (IOException e) {
                LOGGER.debug("Failed to persist pack metadata cache: {}", e.getMessage());
            } finally {
                if (tempFile != null) {
                    try {
                        Files.deleteIfExists(tempFile);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    private static JsonObject encodeEntry(CacheEntry entry) {
        JsonObject obj = new JsonObject();
        obj.addProperty("v", entry.gameVersionId());
        obj.addProperty("s", entry.size());
        obj.addProperty("m", entry.lastModifiedMillis());
        if (entry.missingMetadata() || entry.metadata() == null) {
            obj.addProperty("x", true);
            return obj;
        }

        Pack.Metadata meta = entry.metadata();
        // Keep packs with non-empty experimental feature flags in-memory only for lossless caching.
        if (!meta.requestedFeatures().isEmpty()) {
            return null;
        }

        JsonElement descJson = ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, meta.description())
                .result()
                .orElse(null);
        if (descJson == null) {
            return null;
        }
        obj.add("d", descJson);
        obj.addProperty("c", meta.compatibility().name());
        if (!meta.overlays().isEmpty()) {
            JsonArray arr = new JsonArray(meta.overlays().size());
            for (String overlay : meta.overlays()) {
                arr.add(overlay);
            }
            obj.add("o", arr);
        }
        return obj;
    }
}
