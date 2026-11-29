/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package net.vulkanmod.mixin.render.particle;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface ParticleAccessor {
    @Accessor("xo")
    double voolkan$getXo();

    @Accessor("yo")
    double voolkan$getYo();

    @Accessor("zo")
    double voolkan$getZo();

    @Accessor("x")
    double voolkan$getX();

    @Accessor("y")
    double voolkan$getY();

    @Accessor("z")
    double voolkan$getZ();

    @Accessor("bbWidth")
    float voolkan$getBbWidth();

    @Accessor("bbHeight")
    float voolkan$getBbHeight();
}
