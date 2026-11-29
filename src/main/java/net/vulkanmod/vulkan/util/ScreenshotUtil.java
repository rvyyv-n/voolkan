package net.vulkanmod.vulkan.util;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * carries upstream fixes cherry-picked for v1.5 (screenshot sync);
 * route Screenshot.grab and Screenshot.takeScreenshot through AsyncScreenshotManager when asyncScreenshots is enabled,
 * support off-thread native OS clipboard copy, and fix source-format detection and downscale indexing in sync fallback.
 */

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.voolkan.qol.QolState;
import dev.voolkan.qol.screenshot.AsyncScreenshotManager;
import net.minecraft.network.chat.Component;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.vulkan.VK10;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.function.Consumer;

public abstract class ScreenshotUtil {

    public static void grab(File gameDirectory,
                            @Nullable String screenshotName,
                            RenderTarget renderTarget,
                            int downscaleFactor,
                            Consumer<Component> messageConsumer) {
        if (QolState.asyncScreenshots) {
            AsyncScreenshotManager.captureAndSave(
                    renderTarget,
                    downscaleFactor,
                    gameDirectory,
                    screenshotName,
                    messageConsumer,
                    QolState.copyScreenshotToClipboard);
            return;
        }

        boolean copyToClipboard = QolState.copyScreenshotToClipboard;
        try {
            takeScreenshotSync(renderTarget, downscaleFactor, nativeImage ->
                    AsyncScreenshotManager.submitSaveTask(
                            nativeImage, gameDirectory, screenshotName, messageConsumer, copyToClipboard));
        } catch (IllegalStateException e) {
            Initializer.LOGGER.warn("Screenshot capture unavailable: {}", e.getMessage());
            messageConsumer.accept(Component.translatable("screenshot.failure", e.getMessage()));
        }
    }

    public static void takeScreenshot(RenderTarget renderTarget, int downscaleFactor, Consumer<NativeImage> consumer) {
        if (QolState.asyncScreenshots) {
            AsyncScreenshotManager.captureToConsumer(renderTarget, downscaleFactor, consumer);
            return;
        }

        takeScreenshotSync(renderTarget, downscaleFactor, consumer);
    }

    public static void takeScreenshotSync(RenderTarget renderTarget, int downscaleFactor, Consumer<NativeImage> consumer) {
        int width = renderTarget.width;
        int height = renderTarget.height;
        GpuTexture gpuTexture = renderTarget.getColorTexture();
        if (gpuTexture == null) {
            throw new IllegalStateException("Tried to capture screenshot of an incomplete framebuffer");
        }
        if (gpuTexture instanceof VkGpuTexture vkTex) {
            VulkanImage srcImage = vkTex.getVulkanImage();
            if (srcImage != null && (srcImage.usage & VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT) == 0) {
                throw new IllegalStateException("Framebuffer image does not support VK_IMAGE_USAGE_TRANSFER_SRC_BIT");
            }
        }
        if (downscaleFactor <= 0 || width % downscaleFactor != 0 || height % downscaleFactor != 0) {
            throw new IllegalArgumentException("Image size is not divisible by downscale factor");
        }

        int pixelSize = TextureFormat.RGBA8.pixelSize();
        long bufferSize = (long) width * (long) height * (long) pixelSize;
        GpuBuffer gpuBuffer = RenderSystem.getDevice().createBuffer(
                () -> "Screenshot buffer",
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ,
                bufferSize);

        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
        commandEncoder.copyTextureToBuffer(gpuTexture, gpuBuffer, 0, () -> {
            try (GpuBuffer.MappedView readView = commandEncoder.mapBuffer(gpuBuffer, true, false)) {
                int outW = width / downscaleFactor;
                int outH = height / downscaleFactor;
                NativeImage nativeImage = new NativeImage(outW, outH, false);

                boolean isBgraFormat = (gpuTexture instanceof VkGpuTexture vkTex)
                        && vkTex.getVulkanImage() != null
                        && AsyncScreenshotManager.isBgraFormat(vkTex.getVulkanImage().format);

                ByteBuffer data = readView.data();
                if (downscaleFactor == 1) {
                    for (int y = 0; y < height; y++) {
                        int rowOffset = y * width;
                        for (int x = 0; x < width; x++) {
                            int color = data.getInt((x + rowOffset) * pixelSize);
                            if (isBgraFormat) {
                                color = ColorUtil.BGRAtoRGBA(color);
                            }
                            nativeImage.setPixelABGR(x, y, color | 0xFF000000);
                        }
                    }
                } else {
                    int blockSize = downscaleFactor * downscaleFactor;
                    for (int oy = 0; oy < outH; oy++) {
                        int baseY = oy * downscaleFactor;
                        for (int ox = 0; ox < outW; ox++) {
                            int baseX = ox * downscaleFactor;
                            int red = 0;
                            int green = 0;
                            int blue = 0;

                            for (int dy = 0; dy < downscaleFactor; dy++) {
                                int rowOffset = (baseY + dy) * width;
                                for (int dx = 0; dx < downscaleFactor; dx++) {
                                    int byteOff = ((baseX + dx) + rowOffset) * pixelSize;
                                    if (isBgraFormat) {
                                        blue += data.get(byteOff) & 0xFF;
                                        green += data.get(byteOff + 1) & 0xFF;
                                        red += data.get(byteOff + 2) & 0xFF;
                                    } else {
                                        red += data.get(byteOff) & 0xFF;
                                        green += data.get(byteOff + 1) & 0xFF;
                                        blue += data.get(byteOff + 2) & 0xFF;
                                    }
                                }
                            }

                            int abgr = 0xFF000000
                                    | ((blue / blockSize) << 16)
                                    | ((green / blockSize) << 8)
                                    | (red / blockSize);
                            nativeImage.setPixelABGR(ox, oy, abgr);
                        }
                    }
                }

                consumer.accept(nativeImage);
            } finally {
                gpuBuffer.close();
            }
        }, 0);
    }
}
