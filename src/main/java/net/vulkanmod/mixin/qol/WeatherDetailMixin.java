/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.WeatherRenderState;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public class WeatherDetailMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipWeatherExtract(
            Level level,
            int ticks,
            float partialTick,
            Vec3 cameraPos,
            WeatherRenderState state,
            CallbackInfo ci
    ) {
        if (!QolState.renderWeather) {
            state.reset();
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void voolkan$skipWeatherRender(
            MultiBufferSource bufferSource,
            Vec3 cameraPos,
            WeatherRenderState state,
            CallbackInfo ci
    ) {
        if (!QolState.renderWeather) {
            ci.cancel();
        }
    }
}
