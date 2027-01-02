/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.culling;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.util.Mth;
import net.vulkanmod.mixin.render.particle.ParticleAccessor;
import org.joml.FrustumIntersection;

/**
 * Zero-allocation sphere frustum culling for quad particles against the true camera origin.
 * <p>
 * Evaluates each particle at its interpolated render position {@code lerp(partialTick, xo, x)}
 * using a conservative radius derived from {@link SingleQuadParticle#getQuadSize(float)} and
 * collision bounds so large or fast-moving billboard quads near screen edges never pop out.
 */
public final class ParticleFrustumCuller {

    /** Half-diagonal factor (sqrt(2)) for a rotated square billboard quad. */
    private static final float QUAD_HALF_DIAG = 1.42F;
    private static final float BILLBOARD_PADDING = 0.25F;

    private ParticleFrustumCuller() {
    }

    public static boolean isQuadVisible(
            FrustumIntersection intersection,
            double camX,
            double camY,
            double camZ,
            SingleQuadParticle particle,
            ParticleAccessor acc,
            float partialTick
    ) {
        double ix = Mth.lerp(partialTick, acc.voolkan$getXo(), acc.voolkan$getX());
        double iy = Mth.lerp(partialTick, acc.voolkan$getYo(), acc.voolkan$getY());
        double iz = Mth.lerp(partialTick, acc.voolkan$getZo(), acc.voolkan$getZ());
        return isQuadVisible(intersection, camX, camY, camZ, ix, iy, iz, particle, acc, partialTick);
    }

    public static boolean isQuadVisible(
            FrustumIntersection intersection,
            double camX,
            double camY,
            double camZ,
            double ix,
            double iy,
            double iz,
            SingleQuadParticle particle,
            ParticleAccessor acc,
            float partialTick
    ) {
        float quadRadius = Math.abs(particle.getQuadSize(partialTick)) * QUAD_HALF_DIAG;
        float boxRadius = Math.max(acc.voolkan$getBbWidth(), acc.voolkan$getBbHeight()) * 0.5F;
        float radius = Math.max(quadRadius, boxRadius) + BILLBOARD_PADDING;

        return intersection.testSphere(
                (float) (ix - camX),
                (float) (iy - camY),
                (float) (iz - camZ),
                radius
        );
    }
}
