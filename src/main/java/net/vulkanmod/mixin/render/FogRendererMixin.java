package net.vulkanmod.mixin.render;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * apply server-fair granular fog overrides and Clear Void horizon/void-darkness handling
 * after renderDistanceStart/End are populated and before uploading to the fog UBO and VRenderSystem.fogData.
 */

import com.llamalad7.mixinextras.sugar.Local;
import dev.voolkan.qol.QolState;
import dev.voolkan.qol.clarity.ClearVoidController;
import dev.voolkan.qol.clarity.FogController;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.util.Mth;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public class FogRendererMixin {

    @Redirect(method = "computeFogColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F"))
    private float voolkan$skipVoidDarkness(float value, float min, float max, @Local(argsOnly = true) Camera camera) {
        return (QolState.clearVoid && !FogController.hasFairnessDebuff(camera))
                ? 0.0f
                : Mth.clamp(value, min, max);
    }

    @Inject(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getDevice()Lcom/mojang/blaze3d/systems/GpuDevice;"))
    private void onSetupFog(Camera camera, int i, DeltaTracker deltaTracker, float f, ClientLevel clientLevel,
                            CallbackInfoReturnable<Vector4f> cir, @Local FogData fogData, @Local Vector4f fogColor) {
        FogController.apply(fogData, camera, clientLevel);
        ClearVoidController.applyHorizonColor(fogColor, camera, clientLevel, deltaTracker.getGameTimeDeltaPartialTick(false), f);
        VRenderSystem.fogData = fogData;
        VRenderSystem.setShaderFogColor(fogColor.x(), fogColor.y(), fogColor.z(), fogColor.w());
    }
}
