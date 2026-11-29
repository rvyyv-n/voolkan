/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * render a compact corner progress indicator on screens during background resource reloads.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.reload.ReloadOverlayController;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class NoOverlayIndicatorScreenMixin {

    @Inject(
            method = "renderWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
            at = @At("TAIL")
    )
    private void voolkan$renderReloadIndicatorOnScreen(
            GuiGraphics guiGraphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (ReloadOverlayController.isReloading()) {
            ReloadOverlayController.renderIndicator(guiGraphics);
        }
    }
}
