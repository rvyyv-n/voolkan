/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SkyRenderer.class)
public class ClearVoidSkyRendererMixin {

    @Inject(method = "shouldRenderDarkDisc", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipDarkDiscCheck(float partialTicks, ClientLevel level, CallbackInfoReturnable<Boolean> cir) {
        if (QolState.clearVoid) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "renderDarkDisc", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipDarkDiscRender(CallbackInfo ci) {
        if (QolState.clearVoid) {
            ci.cancel();
        }
    }
}
