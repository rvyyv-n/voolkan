/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * parallelize FolderRepositorySource pack metadata inspection using PackMetadataCache.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import dev.voolkan.qol.reload.AsyncPackScanner;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

@Mixin(FolderRepositorySource.class)
public abstract class AsyncPackScanMixin {

    @Shadow
    @Final
    static Logger LOGGER;

    @Shadow
    @Final
    private static PackSelectionConfig DISCOVERED_PACK_SELECTION_CONFIG;

    @Shadow
    @Final
    private Path folder;

    @Shadow
    @Final
    private PackType packType;

    @Shadow
    @Final
    private DirectoryValidator validator;

    @Shadow
    private PackLocationInfo createDiscoveredFilePackInfo(Path path) {
        throw new AssertionError();
    }

    @Inject(method = "loadPacks", at = @At("HEAD"), cancellable = true)
    private void voolkan$loadPacksParallelCached(Consumer<Pack> consumer, CallbackInfo ci) {
        if (!QolState.asyncPackScan) {
            return;
        }
        try {
            AsyncPackScanner.loadFolderPacksParallel(
                    this.folder,
                    this.validator,
                    this.packType,
                    DISCOVERED_PACK_SELECTION_CONFIG,
                    this::createDiscoveredFilePackInfo,
                    consumer
            );
        } catch (IOException e) {
            LOGGER.warn("Failed to list packs in {}", this.folder, e);
        }
        ci.cancel();
    }
}
