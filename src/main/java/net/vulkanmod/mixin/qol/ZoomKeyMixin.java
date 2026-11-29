/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * register the native voolkan Zoom keybinding before Options#load().
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.camera.ZoomController;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

@Mixin(Options.class)
public abstract class ZoomKeyMixin {

    @Shadow
    @Final
    @Mutable
    public KeyMapping[] keyMappings;

    @Inject(
            method = "<init>",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;load()V")
    )
    private void voolkan$registerZoomKey(CallbackInfo ci) {
        KeyMapping zoomKey = ZoomController.getOrCreateKeyMapping();
        KeyMapping[] expanded = Arrays.copyOf(this.keyMappings, this.keyMappings.length + 1);
        expanded[this.keyMappings.length] = zoomKey;
        this.keyMappings = expanded;
    }
}
