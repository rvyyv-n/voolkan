/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * run post-startup resource pack reloads without a blocking fullscreen LoadingOverlay.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import dev.voolkan.qol.reload.ReloadOverlayController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Mixin(Minecraft.class)
public abstract class NoOverlayReloadMixin {

    @Shadow
    private boolean gameLoadFinished;

    @Shadow
    @Nullable
    private CompletableFuture<Void> pendingReload;

    @Inject(method = "setOverlay", at = @At("HEAD"), cancellable = true)
    private void voolkan$interceptPostStartupLoadingOverlay(@Nullable Overlay overlay, CallbackInfo ci) {
        if (!QolState.noOverlayReload || !this.gameLoadFinished) {
            return;
        }
        if (overlay instanceof LoadingOverlay loadingOverlay) {
            LoadingOverlayAccessor accessor = (LoadingOverlayAccessor) loadingOverlay;
            ReloadOverlayController.startBackgroundReload(accessor.voolkan$getReload(), accessor.voolkan$getOnFinish());
            ci.cancel();
        }
    }

    @Inject(
            method = "reloadResourcePacks(ZLnet/minecraft/client/Minecraft$GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void voolkan$queueOverlappingReload(
            boolean isRecovery,
            @Coerce Object cookie,
            CallbackInfoReturnable<CompletableFuture<Void>> cir
    ) {
        if (!isRecovery && this.pendingReload == null && ReloadOverlayController.isReloading()) {
            cir.setReturnValue(ReloadOverlayController.queuePendingReload());
        }
    }

    @Inject(method = "abortResourcePackRecovery", at = @At("HEAD"))
    private void voolkan$clearBackgroundReloadOnAbort(CallbackInfo ci) {
        ReloadOverlayController.clearOnAbort();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void voolkan$tickBackgroundReload(CallbackInfo ci) {
        ReloadOverlayController.tick((Minecraft) (Object) this);
    }
}
