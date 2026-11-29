/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Short-circuits {@code GameRenderer#processBlurEffect()} before any offscreen blur render target
 * allocation or {@code PostChain} execution when {@code QolState.menuBlur} is disabled.
 */
@Mixin(GameRenderer.class)
public class MenuBlurSkipMixin {

    @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipProcessBlurEffect(CallbackInfo ci) {
        if (!QolState.menuBlur) {
            ci.cancel();
        }
    }
}
