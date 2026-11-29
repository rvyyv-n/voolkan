/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.clarity.FullbrightKeybinds;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class FullbrightMinecraftMixin {

    @Inject(method = "handleKeybinds", at = @At("TAIL"))
    private void voolkan$handleFullbrightKey(CallbackInfo ci) {
        FullbrightKeybinds.handleKeybinds((Minecraft) (Object) this);
    }
}
