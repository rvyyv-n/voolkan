/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.sound;

import dev.voolkan.latency.DynamicFpsController;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scales the OpenAL listener master gain while the window is unfocused or minimized without
 * mutating vanilla {@code SoundSource.MASTER} options.
 */
@Mixin(SoundEngine.class)
public class SoundEngineMixin {

    @Shadow
    private boolean loaded;

    @Shadow
    @Final
    private SoundEngineExecutor executor;

    @Unique
    private volatile float voolkan$appliedListenerGain = 1.0f;

    @Unique
    private float voolkan$queuedListenerGain = 1.0f;

    @Inject(method = "loadLibrary", at = @At("RETURN"))
    private void voolkan$onLoadLibrary(CallbackInfo ci) {
        this.voolkan$appliedListenerGain = -1.0f;
        this.voolkan$queuedListenerGain = -1.0f;
        this.voolkan$syncBackgroundGain();
    }

    @Inject(method = "stopAll", at = @At("RETURN"))
    private void voolkan$onStopAll(CallbackInfo ci) {
        // stopAll() flushes and restarts SoundEngineExecutor while keeping the OpenAL context alive;
        // invalidate cached gain so any dropped focus-change update is re-applied immediately.
        this.voolkan$appliedListenerGain = -1.0f;
        this.voolkan$queuedListenerGain = -1.0f;
        this.voolkan$syncBackgroundGain();
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void voolkan$onDestroy(CallbackInfo ci) {
        this.voolkan$appliedListenerGain = 1.0f;
        this.voolkan$queuedListenerGain = 1.0f;
    }

    @Inject(method = "tick(Z)V", at = @At("HEAD"))
    private void voolkan$onTick(boolean isPaused, CallbackInfo ci) {
        this.voolkan$syncBackgroundGain();
    }

    @Inject(method = "updateSource(Lnet/minecraft/client/Camera;)V", at = @At("HEAD"))
    private void voolkan$onUpdateSource(Camera camera, CallbackInfo ci) {
        this.voolkan$syncBackgroundGain();
    }

    @Unique
    private void voolkan$syncBackgroundGain() {
        if (!this.loaded) {
            return;
        }
        float target = DynamicFpsController.desiredListenerGain(Minecraft.getInstance());
        if (Float.compare(target, this.voolkan$queuedListenerGain) == 0) {
            return;
        }
        this.voolkan$queuedListenerGain = target;
        this.executor.execute(() -> {
            if (this.loaded) {
                AL10.alListenerf(AL10.AL_GAIN, target);
                this.voolkan$appliedListenerGain = target;
            }
        });
    }
}
