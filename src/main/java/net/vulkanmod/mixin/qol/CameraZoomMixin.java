/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * apply single-scalar smooth zoom multiplier to world FOV in GameRenderer#getFov.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.camera.ZoomController;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class CameraZoomMixin {

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void voolkan$applyZoomFov(Camera camera, float partialTick, boolean useFovSetting,
                                      CallbackInfoReturnable<Float> cir) {
        if (useFovSetting) {
            cir.setReturnValue(ZoomController.applyFov(cir.getReturnValueF()));
        }
    }
}
