/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * add Low Fire Y-offset and Totem activation animation toggle in ScreenEffectRenderer.
 */
package net.vulkanmod.mixin.qol;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voolkan.qol.QolState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectMixin {

    @Inject(
            method = "renderFire",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",
                    shift = At.Shift.AFTER
            )
    )
    private static void voolkan$applyLowFireOffset(PoseStack poseStack, MultiBufferSource bufferSource,
                                                   TextureAtlasSprite sprite, CallbackInfo ci) {
        int offset = QolState.lowFireOffset;
        if (offset > 0) {
            poseStack.translate(0.0f, -(offset / 100.0f) * 0.65f, 0.0f);
        }
    }

    @Inject(method = "displayItemActivation", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipTotemDisplay(ItemStack stack, RandomSource random, CallbackInfo ci) {
        if (!QolState.showTotemAnimation) {
            ci.cancel();
        }
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipTotemRender(PoseStack poseStack, float partialTick,
                                         SubmitNodeCollector submitNodeCollector, CallbackInfo ci) {
        if (!QolState.showTotemAnimation) {
            ci.cancel();
        }
    }
}
