/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * handle zoom scroll-wheel steps and proportional mouse sensitivity scaling in MouseHandler.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.camera.ZoomController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class ZoomMouseMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void voolkan$onZoomScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (window != this.minecraft.getWindow().handle()) {
            return;
        }
        if (this.minecraft.getOverlay() != null || this.minecraft.screen != null || this.minecraft.player == null) {
            return;
        }
        if (!ZoomController.isZoomKeyDown()) {
            return;
        }

        double delta = yOffset != 0.0 ? yOffset : xOffset;
        if (delta != 0.0) {
            ZoomController.onScroll(delta);
        }
        ci.cancel();
    }

    @Redirect(
            method = "turnPlayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V")
    )
    private void voolkan$scaleZoomSensitivity(LocalPlayer player, double dx, double dy) {
        double scale = ZoomController.getSensitivityScale();
        player.turn(dx * scale, dy * scale);
    }
}
