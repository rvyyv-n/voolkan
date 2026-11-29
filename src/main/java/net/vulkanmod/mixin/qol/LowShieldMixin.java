/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * apply configurable Low Shield downward Y-offset in ItemInHandRenderer#renderArmWithItem.
 */
package net.vulkanmod.mixin.qol;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voolkan.qol.QolState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class LowShieldMixin {

    @Inject(
            method = "renderArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"
            )
    )
    private void voolkan$applyLowShieldOffset(AbstractClientPlayer player, float partialTicks, float pitch,
                                              InteractionHand hand, float swingProgress, ItemStack stack,
                                              float equipProgress, PoseStack poseStack,
                                              SubmitNodeCollector submitNodeCollector, int combinedLight,
                                              CallbackInfo ci) {
        int offset = QolState.lowShieldOffset;
        if (offset <= 0) {
            return;
        }
        if (!stack.is(Items.SHIELD) && !stack.has(DataComponents.BLOCKS_ATTACKS)) {
            return;
        }

        boolean blocking = player.isUsingItem() && player.getUsedItemHand() == hand;
        float factor = blocking ? 0.28f : 0.45f;
        poseStack.translate(0.0f, -(offset / 100.0f) * factor, 0.0f);
    }
}
