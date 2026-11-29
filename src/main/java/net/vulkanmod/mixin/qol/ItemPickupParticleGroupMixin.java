/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.voolkan.qol.QolState;
import dev.voolkan.qol.culling.ParticleFrustumCuller;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.ItemPickupParticleGroup;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.mixin.render.particle.ParticleAccessor;
import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Queue;
import java.util.stream.Stream;

@Mixin(ItemPickupParticleGroup.class)
public class ItemPickupParticleGroupMixin {

    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Ljava/util/Queue;stream()Ljava/util/stream/Stream;")
    )
    private Stream<ItemPickupParticle> voolkan$cullItemPickupParticles(
            Queue<ItemPickupParticle> queue,
            Operation<Stream<ItemPickupParticle>> original,
            Frustum frustum,
            Camera camera,
            float partialTick
    ) {
        Stream<ItemPickupParticle> stream = original.call(queue);
        if (!QolState.particleFrustumCulling || queue.isEmpty()) {
            return stream;
        }
        FrustumIntersection intersection = ((FrustumAccessor) frustum).voolkan$getIntersection();
        Vec3 camPos = camera.position();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        return stream.filter(particle -> ParticleFrustumCuller.isSphereVisible(
                intersection, camX, camY, camZ, (ParticleAccessor) particle));
    }
}
