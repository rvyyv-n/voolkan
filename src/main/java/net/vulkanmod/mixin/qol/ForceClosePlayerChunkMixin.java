/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * mark WaitingForPlayerChunk ready as soon as the player and initial chunk are loaded.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.multiplayer.LevelLoadTracker$WaitingForPlayerChunk")
public abstract class ForceClosePlayerChunkMixin {

    @Shadow
    @Final
    private LocalPlayer player;

    @Shadow
    @Final
    private ClientLevel level;

    @Inject(method = "isReady", at = @At("HEAD"), cancellable = true)
    private void voolkan$readyOncePlayerChunkLoaded(CallbackInfoReturnable<Boolean> cir) {
        if (!QolState.forceCloseLoadingScreen) {
            return;
        }
        if (this.player != null && this.level != null) {
            ChunkPos chunkPos = this.player.chunkPosition();
            if (this.level.hasChunk(chunkPos.x, chunkPos.z)) {
                cir.setReturnValue(true);
            }
        }
    }
}
