/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.clarity;

import dev.voolkan.qol.QolState;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;

/**
 * Clear Void & Even Day Skybox controller.
 * <p>
 * When {@code QolState.clearVoid} is enabled:
 * <ul>
 *   <li>Skips rendering the dark void disc below Y=63 ({@code SkyRenderer#shouldRenderDarkDisc} /
 *       {@code renderDarkDisc}) with zero extra passes.</li>
 *   <li>Suppresses void-height darkening in {@code FogRenderer#computeFogColor} while keeping
 *       Blindness/Darkness debuff darkening intact.</li>
 *   <li>Unifies the Overworld horizon/clear color with the sky color so there is no dark lower
 *       hemisphere or harsh horizon seam when looking down below Y=63.</li>
 * </ul>
 */
public final class ClearVoidController {

    private ClearVoidController() {
    }

    /**
     * Unifies {@code fogColor} (also used as the main framebuffer clear color) with the Overworld
     * sky color when Clear Void is active, avoiding a dark lower hemisphere or horizon seam.
     */
    public static void applyHorizonColor(Vector4f fogColor, Camera camera, ClientLevel clientLevel,
                                         float partialTicks, float darkenWorldAmount) {
        if (!QolState.clearVoid || fogColor == null || camera == null || clientLevel == null) {
            return;
        }
        if (darkenWorldAmount > 0.0f) {
            return;
        }
        if (clientLevel.dimensionType().skybox() != DimensionType.Skybox.OVERWORLD) {
            return;
        }
        if (camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        if (FogController.hasFairnessDebuff(camera)) {
            return;
        }

        int skyColor = camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partialTicks);
        fogColor.set(
                ARGB.redFloat(skyColor),
                ARGB.greenFloat(skyColor),
                ARGB.blueFloat(skyColor),
                fogColor.w()
        );
    }
}
