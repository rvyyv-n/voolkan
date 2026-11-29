/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * bypass the incompatible pack version ConfirmScreen when Skip Pack Version Warnings is enabled.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TransferableSelectionList.PackEntry.class)
public abstract class SkipPackWarningsMixin {

    @Shadow
    @Final
    private PackSelectionModel.Entry pack;

    @Inject(method = "handlePackSelection", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipIncompatiblePackConfirm(CallbackInfo ci) {
        if (QolState.skipPackVersionWarnings && !this.pack.getCompatibility().isCompatible()) {
            this.pack.select();
            ci.cancel();
        }
    }
}
