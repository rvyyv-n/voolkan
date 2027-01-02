// SPDX-License-Identifier: LGPL-3.0-only
package dev.voolkan.smoke.mixin;

import dev.voolkan.smoke.Probe;
import dev.voolkan.smoke.Gameplay;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ClientProbe {
    @Inject(method = "doWorldLoad", at = @At("HEAD"))
    private void startLoad(CallbackInfo ci) {
        Probe.worldLoadMs = System.currentTimeMillis();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void move(CallbackInfo ci) {
        Gameplay.tick(Minecraft.getInstance());
    }

    @Inject(method = "runTick", at = @At("TAIL"))
    private void frame(boolean tick, CallbackInfo ci) {
        Probe.frame(Minecraft.getInstance());
    }
}
