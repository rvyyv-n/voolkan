/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * short-circuit carved pumpkin, Nether portal, and nausea HUD overlays when disabled.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class OverlayClutterMixin {

    @Unique
    private static final Identifier VOOLKAN$PUMPKIN_BLUR_LOCATION =
            Identifier.withDefaultNamespace("textures/misc/pumpkinblur.png");

    @Inject(method = "renderTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipPumpkinOverlay(GuiGraphics guiGraphics, Identifier texture, float alpha, CallbackInfo ci) {
        if (!QolState.showPumpkinOverlay && VOOLKAN$PUMPKIN_BLUR_LOCATION.equals(texture)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipPortalOverlay(GuiGraphics guiGraphics, float alpha, CallbackInfo ci) {
        if (!QolState.showPortalOverlay) {
            ci.cancel();
        }
    }

    @Inject(method = "renderConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipNauseaOverlay(GuiGraphics guiGraphics, float alpha, CallbackInfo ci) {
        if (!QolState.showNauseaOverlay) {
            ci.cancel();
        }
    }
}
