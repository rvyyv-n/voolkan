/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.clarity;

import dev.voolkan.qol.QolState;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;

/**
 * Server-fair granular fog controller.
 * <p>
 * Mutates {@link FogData} in-place inside {@code FogRenderer#setupFog} before it is copied into
 * the GPU fog UBO and {@code VRenderSystem.fogData}.
 * <p>
 * Hard rule (v1.6 D2): never modifies fog while the camera entity has
 * {@link MobEffects#BLINDNESS} or {@link MobEffects#DARKNESS}.
 */
public final class FogController {

    // Large finite distances that avoid Float.MAX_VALUE overflow / NaN / Inf in fog.glsl
    // and satisfy GLSL smoothstep's strict edge0 < edge1 requirement.
    private static final float DISABLED_START = 1_000_000.0f;
    private static final float DISABLED_END = 2_000_000.0f;
    private static final float MIN_RANGE = 1e-3f;

    private FogController() {
    }

    /**
     * Returns {@code true} if the camera entity currently has Blindness or Darkness.
     */
    public static boolean hasFairnessDebuff(Camera camera) {
        if (camera == null) {
            return false;
        }
        Entity entity = camera.entity();
        if (entity instanceof LivingEntity living) {
            return living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS);
        }
        return false;
    }

    /**
     * Applies granular fog toggles and distance scaling to {@code fogData}.
     */
    public static void apply(FogData fogData, Camera camera, ClientLevel clientLevel) {
        if (fogData == null || camera == null) {
            return;
        }

        // Zero-overhead fast path when all fog settings are vanilla.
        if (QolState.fogTerrain
                && QolState.fogWater
                && QolState.fogLava
                && QolState.fogNether
                && QolState.fogDistanceScale == 100) {
            return;
        }

        // D2 hard rule: Blindness & Darkness debuff fog must never be modified.
        if (hasFairnessDebuff(camera)) {
            return;
        }

        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.POWDER_SNOW) {
            return;
        }

        boolean enabled;
        if (fluid == FogType.WATER) {
            enabled = QolState.fogWater;
        } else if (fluid == FogType.LAVA) {
            enabled = QolState.fogLava;
        } else {
            boolean isNether = clientLevel != null && Level.NETHER.equals(clientLevel.dimension());
            enabled = isNether ? QolState.fogNether : QolState.fogTerrain;
        }

        if (!enabled) {
            fogData.environmentalStart = DISABLED_START;
            fogData.environmentalEnd = DISABLED_END;
            fogData.renderDistanceStart = DISABLED_START;
            fogData.renderDistanceEnd = DISABLED_END;
            fogData.skyEnd = DISABLED_END;
            fogData.cloudEnd = DISABLED_END;
            return;
        }

        int scalePct = QolState.fogDistanceScale;
        if (scalePct != 100) {
            float scale = scalePct / 100.0f;
            fogData.environmentalStart = scaleDistance(fogData.environmentalStart, scale);
            fogData.environmentalEnd = ensureGreater(scaleDistance(fogData.environmentalEnd, scale), fogData.environmentalStart);
            fogData.renderDistanceStart = scaleDistance(fogData.renderDistanceStart, scale);
            fogData.renderDistanceEnd = ensureGreater(scaleDistance(fogData.renderDistanceEnd, scale), fogData.renderDistanceStart);
            fogData.skyEnd = scaleDistance(fogData.skyEnd, scale);
            fogData.cloudEnd = scaleDistance(fogData.cloudEnd, scale);
        }
    }

    private static float scaleDistance(float value, float scale) {
        if (!Float.isFinite(value) || value >= DISABLED_START) {
            return value;
        }
        return value * scale;
    }

    private static float ensureGreater(float end, float start) {
        if (!Float.isFinite(end)) {
            return DISABLED_END;
        }
        return Math.max(end, start + MIN_RANGE);
    }
}
