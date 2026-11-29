/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * support FULL (0), HAND_ONLY (1), and OFF (2) view bobbing modes in GameRenderer.
 */
package net.vulkanmod.mixin.qol;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voolkan.qol.QolState;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
public abstract class ViewBobbingMixin {

    @Shadow
    private void bobView(PoseStack poseStack, float partialTick) {
    }

    @Redirect(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"
            )
    )
    private void voolkan$worldBobView(GameRenderer instance, PoseStack poseStack, float partialTick) {
        if (QolState.viewBobbingMode == 0) {
            this.bobView(poseStack, partialTick);
        }
    }

    @Redirect(
            method = "renderItemInHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"
            )
    )
    private void voolkan$handBobView(GameRenderer instance, PoseStack poseStack, float partialTick) {
        if (QolState.viewBobbingMode != 2) {
            this.bobView(poseStack, partialTick);
        }
    }
}
