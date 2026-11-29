/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.clarity;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Lightmap-bypass Fullbright controller.
 * <p>
 * Lazily allocates a single 1x1 white {@link GpuTexture} ({@code 0xFFFFFFFF}) and its
 * {@link GpuTextureView} once on the active Vulkan device. While {@code QolState.fullbright}
 * is enabled, {@code LightTexture#updateLightTexture} short-circuits with zero CPU rebuilds
 * and zero GPU uploads per frame, and {@code LightTexture#getTextureView} returns this view.
 * Safe on both Dynamic Rendering and Legacy {@code VkRenderPass} paths.
 */
public final class FullbrightController {

    private static GpuTexture whiteTexture;
    private static GpuTextureView whiteTextureView;

    private FullbrightController() {
    }

    /**
     * Ensures the static 1x1 white lightmap texture is created and uploaded.
     * Must be called on the render thread outside an active render pass (e.g. from
     * {@code LightTexture#updateLightTexture}).
     */
    public static void ensureInitialized() {
        if (whiteTexture != null && !whiteTexture.isClosed() && whiteTextureView != null) {
            return;
        }
        close();

        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(
                "voolkan Fullbright Lightmap",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8,
                1, 1, 1, 1
        );
        GpuTextureView view = device.createTextureView(texture);

        ByteBuffer pixel = MemoryUtil.memAlloc(4);
        try {
            pixel.putInt(0xFFFFFFFF).flip();
            device.createCommandEncoder().writeToTexture(
                    texture,
                    pixel,
                    NativeImage.Format.RGBA,
                    0, 0,
                    0, 0,
                    1, 1
            );
        } finally {
            MemoryUtil.memFree(pixel);
        }

        whiteTexture = texture;
        whiteTextureView = view;
    }

    /**
     * Returns the pre-allocated 1x1 white lightmap texture view, or {@code null} if not yet initialized.
     */
    @Nullable
    public static GpuTextureView getTextureView() {
        if (whiteTexture == null || whiteTexture.isClosed()) {
            return null;
        }
        return whiteTextureView;
    }

    /**
     * Releases the 1x1 white lightmap GPU resources on {@code LightTexture#close()}.
     */
    public static void close() {
        if (whiteTextureView != null) {
            whiteTextureView.close();
            whiteTextureView = null;
        }
        if (whiteTexture != null) {
            whiteTexture.close();
            whiteTexture = null;
        }
    }
}
