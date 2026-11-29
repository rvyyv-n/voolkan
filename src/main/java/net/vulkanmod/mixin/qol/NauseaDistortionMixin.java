/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * suppress nausea camera spin distortion in GameRenderer#renderLevel when disabled.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
public abstract class NauseaDistortionMixin {

    @Redirect(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;getEffectBlendFactor(Lnet/minecraft/core/Holder;F)F"
            )
    )
    private float voolkan$suppressNauseaSpin(LocalPlayer player, Holder<MobEffect> effect, float partialTick) {
        if (!QolState.showNauseaOverlay && effect == MobEffects.NAUSEA) {
            return 0.0f;
        }
        return player.getEffectBlendFactor(effect, partialTick);
    }
}
