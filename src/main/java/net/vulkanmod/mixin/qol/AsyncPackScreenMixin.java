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
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.Map;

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
        AsyncPackScanner.prewarmFolderAsync(this.packDir, mc, () -> {
            if (this.voolkan$reloadGeneration != generation || mc.screen != (Object) this) {
                return;
            }
            this.model.findNewPacks();
            this.populateLists(null);
            this.packIcons.clear();
        });
        ci.cancel();
    }
}
