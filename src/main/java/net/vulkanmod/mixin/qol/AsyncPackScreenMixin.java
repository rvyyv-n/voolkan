/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * prewarm PackMetadataCache asynchronously during PackSelectionScreen reloads to avoid UI stalls.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import dev.voolkan.qol.reload.AsyncPackScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

@Mixin(PackSelectionScreen.class)
public abstract class AsyncPackScreenMixin {

    @Shadow
    @Final
    private Path packDir;

    @Shadow
    @Final
    private PackSelectionModel model;

    @Shadow
    private long ticksToReload;

    @Shadow
    @Final
    private Map<String, Identifier> packIcons;

    @Shadow
    private void populateLists(PackSelectionModel.EntryBase entry) {
        throw new AssertionError();
    }

    @Unique
    private int voolkan$reloadGeneration = 0;

    @Unique
    private PackType voolkan$packType = PackType.CLIENT_RESOURCES;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void voolkan$capturePackType(
            PackRepository packRepository,
            Consumer<PackRepository> output,
            Path packDir,
            Component title,
            CallbackInfo ci
    ) {
        this.voolkan$packType = voolkan$resolvePackType(packRepository, packDir);
    }

    @Unique
    private static PackType voolkan$resolvePackType(PackRepository packRepository, Path packDir) {
        if (packRepository != null) {
            Path normalizedDir = packDir != null ? packDir.toAbsolutePath().normalize() : null;
            PackType firstFolderType = null;
            for (RepositorySource source : ((PackRepositoryAccessor) packRepository).voolkan$getSources()) {
                if (source instanceof FolderRepositorySource) {
                    FolderRepositorySourceAccessor acc = (FolderRepositorySourceAccessor) source;
                    PackType type = acc.voolkan$getPackType();
                    if (firstFolderType == null && type != null) {
                        firstFolderType = type;
                    }
                    Path srcFolder = acc.voolkan$getFolder();
                    if (normalizedDir != null && srcFolder != null
                            && normalizedDir.equals(srcFolder.toAbsolutePath().normalize())
                            && type != null) {
                        return type;
                    }
                }
            }
            if (firstFolderType != null) {
                return firstFolderType;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && packRepository != mc.getResourcePackRepository()) {
                return PackType.SERVER_DATA;
            }
        }
        return PackType.CLIENT_RESOURCES;
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true)
    private void voolkan$asyncReloadPackList(CallbackInfo ci) {
        if (!QolState.asyncPackScan) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }

        this.ticksToReload = 0L;
        final int generation = ++this.voolkan$reloadGeneration;
        AsyncPackScanner.prewarmFolderAsync(this.packDir, this.voolkan$packType, mc, () -> {
            if (this.voolkan$reloadGeneration != generation || mc.screen != (Object) this) {
                return;
            }
            this.model.findNewPacks();
            this.packIcons.clear();
            this.populateLists(null);
        });
        ci.cancel();
    }
}
