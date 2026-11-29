/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.culling;

import dev.voolkan.qol.QolState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * Zero-allocation pre-spawn particle filter backed by {@link QolState#particleFilterSkipped}.
 * <p>
 * Rejects filtered particle categories before {@code Particle} construction and physics ticking.
 * Self potion swirls are filtered only on the local client player so other players' and mobs'
 * potion particles remain visible for PvP/server fairness.
 */
public final class ParticleFilter {

    private ParticleFilter() {
    }

    /**
     * Fast O(1) check whether a particle spawn should be skipped before allocation.
     */
    public static boolean shouldSkip(ParticleOptions options) {
        if (!QolState.anyParticleFilterActive || options == null) {
            return false;
        }

        final boolean[] skipped = QolState.particleFilterSkipped;
        final ParticleType<?> type = options.getType();

        if (skipped[QolState.PARTICLE_EXPLOSION_SMOKE]
                && (type == ParticleTypes.EXPLOSION
                || type == ParticleTypes.EXPLOSION_EMITTER
                || type == ParticleTypes.POOF)) {
            return true;
        }

        if (skipped[QolState.PARTICLE_RAIN_SPLASH] && type == ParticleTypes.RAIN) {
            return true;
        }

        if (skipped[QolState.PARTICLE_BLOCK_BREAK]
                && (type == ParticleTypes.BLOCK || type == ParticleTypes.BLOCK_CRUMBLE)) {
            return true;
        }

        if (skipped[QolState.PARTICLE_CRIT_FLAME]
                && (type == ParticleTypes.CRIT
                || type == ParticleTypes.ENCHANTED_HIT
                || type == ParticleTypes.FLAME
                || type == ParticleTypes.SMALL_FLAME
                || type == ParticleTypes.SOUL_FIRE_FLAME)) {
            return true;
        }

        return false;
    }

    /**
     * Returns {@code true} if status-effect swirl particles spawned by {@code entity}
     * should be skipped (local player only).
     */
    public static boolean shouldSkipSelfPotion(LivingEntity entity) {
        if (!QolState.particleFilterSkipped[QolState.PARTICLE_SELF_POTION]) {
            return false;
        }
        return entity == Minecraft.getInstance().player;
    }
}
