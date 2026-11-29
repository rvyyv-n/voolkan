/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Short-circuits {@code Screen#renderBlurredBackground(GuiGraphics)} at HEAD when
 * {@code QolState.menuBlur} is disabled, preventing stratum blur scheduling and depth clears
 * while keeping {@code renderMenuBackground} / {@code renderTransparentBackground} intact.
 */
@Mixin(Screen.class)
public class MenuBlurScreenMixin {

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipBlurredBackground(GuiGraphics guiGraphics, CallbackInfo ci) {
        if (!QolState.menuBlur) {
            ci.cancel();
        }
    }
}
