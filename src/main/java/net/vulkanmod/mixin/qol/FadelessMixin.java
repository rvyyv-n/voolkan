/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * skip artificial fade-in and fade-out delays on LoadingOverlay when Fadeless is enabled.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LoadingOverlay.class)
public abstract class FadelessMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private boolean fadeIn;

    @Shadow
    private long fadeOutStart;

    @Shadow
    private long fadeInStart;

    @Inject(method = "isReadyToFadeOut", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipFadeInWait(CallbackInfoReturnable<Boolean> cir) {
        if (QolState.fadeless) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void voolkan$clearImmediatelyOnFinish(CallbackInfo ci) {
        if (QolState.fadeless && this.fadeOutStart != -1L && this.minecraft.getOverlay() == (Object) this) {
            this.minecraft.setOverlay(null);
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipLoadingFades(
            GuiGraphics guiGraphics,
            int mouseX,
            int mouseY,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!QolState.fadeless) {
            return;
        }
        if (this.fadeOutStart != -1L) {
            if (this.minecraft.getOverlay() == (Object) this) {
                this.minecraft.setOverlay(null);
            }
            ci.cancel();
            return;
        }
        if (this.fadeIn && this.fadeInStart == -1L) {
            this.fadeInStart = 0L;
        }
    }
}
