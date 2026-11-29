/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.voolkan.qol.QolState;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public class SkyDetailMixin {

    @Inject(method = "renderSkyDisc", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipSkyDisc(int color, CallbackInfo ci) {
        if (!QolState.renderSky) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSunriseAndSunset", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipSunriseSunset(PoseStack poseStack, float sunAngle, int color, CallbackInfo ci) {
        if (!QolState.renderSky) {
            ci.cancel();
        }
    }

    @Inject(method = "renderEndSky", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipEndSky(CallbackInfo ci) {
        if (!QolState.renderSky) {
            ci.cancel();
        }
    }

    @Inject(method = "renderEndFlash", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipEndFlash(PoseStack poseStack, float intensity, float xAngle, float yAngle, CallbackInfo ci) {
        if (!QolState.renderSky) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipSun(float alpha, PoseStack poseStack, CallbackInfo ci) {
        if (!QolState.renderSunMoon) {
            ci.cancel();
        }
    }

    @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipMoon(MoonPhase phase, float alpha, PoseStack poseStack, CallbackInfo ci) {
        if (!QolState.renderSunMoon) {
            ci.cancel();
        }
    }

    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipStars(float brightness, PoseStack poseStack, CallbackInfo ci) {
        if (!QolState.renderStars) {
            ci.cancel();
        }
    }
}
