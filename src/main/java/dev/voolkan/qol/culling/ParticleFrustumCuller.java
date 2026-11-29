/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.culling;

import net.vulkanmod.mixin.render.particle.ParticleAccessor;
import org.joml.FrustumIntersection;

/**
 * Zero-allocation sphere frustum culling for particles against the true camera origin.
 * <p>
 * Vanilla offsets the particle frustum 3 blocks behind the camera and tests a 0-radius point,
 * which lets particles behind the player slip through. Testing a bounding sphere centered on
 * the particle against the true camera position culls behind-camera particles while preventing
 * large billboard quads at screen edges from popping out prematurely.
 */
public final class ParticleFrustumCuller {

    /** Padding around billboard quads to account for camera-facing rotation and particle scale. */
    private static final float BILLBOARD_PADDING = 0.25F;

    private ParticleFrustumCuller() {
    }

    public static boolean isSphereVisible(
            FrustumIntersection intersection,
            double camX,
            double camY,
            double camZ,
            ParticleAccessor particle
    ) {
        float halfW = particle.voolkan$getBbWidth() * 0.5F;
        float halfH = particle.voolkan$getBbHeight() * 0.5F;
        float radius = Math.max(halfW, halfH) + BILLBOARD_PADDING;
        return intersection.testSphere(
                (float) (particle.voolkan$getX() - camX),
                (float) (particle.voolkan$getY() + halfH - camY),
                (float) (particle.voolkan$getZ() - camZ),
                radius
        );
    }
}
