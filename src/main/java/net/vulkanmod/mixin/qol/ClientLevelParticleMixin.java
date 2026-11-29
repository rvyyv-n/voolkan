/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public class ClientLevelParticleMixin {

    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipDestroyBlockEffect(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (QolState.particleFilterSkipped[QolState.PARTICLE_BLOCK_BREAK]) {
            ci.cancel();
        }
    }

    @Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipBreakingBlockEffect(BlockPos pos, Direction direction, CallbackInfo ci) {
        if (QolState.particleFilterSkipped[QolState.PARTICLE_BLOCK_BREAK]) {
            ci.cancel();
        }
    }
}
