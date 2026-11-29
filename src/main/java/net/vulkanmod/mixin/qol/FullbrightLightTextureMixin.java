/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import com.mojang.blaze3d.textures.GpuTextureView;
import dev.voolkan.qol.QolState;
import dev.voolkan.qol.clarity.FullbrightController;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightTexture.class)
public class FullbrightLightTextureMixin {

    @Shadow
    private boolean updateLightTexture;

    @Unique
    private boolean voolkan$wasFullbright;

    @Inject(method = "updateLightTexture", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipLightmapWhenFullbright(float partialTicks, CallbackInfo ci) {
        if (QolState.fullbright) {
            this.voolkan$wasFullbright = true;
            FullbrightController.ensureInitialized();
            ci.cancel();
            return;
        }
        if (this.voolkan$wasFullbright) {
            this.voolkan$wasFullbright = false;
            this.updateLightTexture = true;
        }
    }

    @Inject(method = "getTextureView", at = @At("HEAD"), cancellable = true)
    private void voolkan$overrideLightmapView(CallbackInfoReturnable<GpuTextureView> cir) {
        if (QolState.fullbright) {
            GpuTextureView view = FullbrightController.getTextureView();
            if (view != null) {
                cir.setReturnValue(view);
            }
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void voolkan$closeFullbrightTexture(CallbackInfo ci) {
        FullbrightController.close();
    }
}
