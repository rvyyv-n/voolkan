/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.render.particle;

import dev.voolkan.qol.culling.ParticleFilter;
import dev.voolkan.render.ParticleCap;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.ParticlesRenderState;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public class ParticleEngineMixin {

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void voolkan$filterCreateParticle(
            ParticleOptions options,
            double x,
            double y,
            double z,
            double xSpeed,
            double ySpeed,
            double zSpeed,
            CallbackInfoReturnable<Particle> cir
    ) {
        if (ParticleFilter.shouldSkip(options)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void voolkan$filterTrackingEmitter(Entity entity, ParticleOptions options, CallbackInfo ci) {
        if (ParticleFilter.shouldSkip(options)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void voolkan$filterTrackingEmitterLifetime(Entity entity, ParticleOptions options, int lifetime, CallbackInfo ci) {
        if (ParticleFilter.shouldSkip(options)) {
            ci.cancel();
        }
    }

    @Inject(method = "extract", at = @At("HEAD"))
    private void onExtractHead(ParticlesRenderState renderState, Frustum frustum, Camera camera, float partialTick, CallbackInfo ci) {
        ParticleCap.beginFrame();
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void onExtractReturn(ParticlesRenderState renderState, Frustum frustum, Camera camera, float partialTick, CallbackInfo ci) {
        ParticleCap.endFrame();
    }
}
