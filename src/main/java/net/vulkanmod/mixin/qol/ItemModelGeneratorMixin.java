/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * apply bake-time side-element recess and UV clamping to generated 2D item models when modelGapFix is enabled.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import dev.voolkan.qol.model.ItemModelGapFix;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ItemModelGenerator.class)
public abstract class ItemModelGeneratorMixin {

    @Inject(method = "createSideElements", at = @At("HEAD"), cancellable = true)
    private static void voolkan$createGapFreeSideElements(
            SpriteContents spriteContents,
            String texture,
            int layerIndex,
            CallbackInfoReturnable<List<BlockElement>> cir
    ) {
        if (QolState.modelGapFix) {
            cir.setReturnValue(ItemModelGapFix.createSideElements(spriteContents, texture, layerIndex));
        }
    }
}
