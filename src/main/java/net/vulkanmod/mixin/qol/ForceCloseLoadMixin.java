/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * eliminate the artificial 500ms post-ready close delay in LevelLoadTracker.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelLoadTracker.class)
public abstract class ForceCloseLoadMixin {

    @Redirect(
            method = "isLevelReady",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/multiplayer/LevelLoadTracker;closeDelayMs:J",
                    opcode = Opcodes.GETFIELD
            )
    )
    private long voolkan$skipCloseDelay(LevelLoadTracker instance) {
        return QolState.forceCloseLoadingScreen ? 0L : this.voolkan$readCloseDelayMs(instance);
    }

    @org.spongepowered.asm.mixin.Shadow
    @org.spongepowered.asm.mixin.Final
    private long closeDelayMs;

    @org.spongepowered.asm.mixin.Unique
    private long voolkan$readCloseDelayMs(LevelLoadTracker instance) {
        return this.closeDelayMs;
    }
}
