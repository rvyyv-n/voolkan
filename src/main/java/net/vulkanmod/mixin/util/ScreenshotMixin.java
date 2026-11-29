package net.vulkanmod.mixin.util;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * carries upstream fixes cherry-picked for v1.5 (screenshot sync);
 * intercept Screenshot.grab alongside Screenshot.takeScreenshot for frame-fenced async readback and off-thread PNG/clipboard handling.
 */

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.util.function.Consumer;

@Mixin(Screenshot.class)
public class ScreenshotMixin {

    @Inject(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private static void grab(File gameDirectory,
                             @Nullable String screenshotName,
                             RenderTarget renderTarget,
                             int downscaleFactor,
                             Consumer<Component> messageConsumer,
                             CallbackInfo ci) {
        ScreenshotUtil.grab(gameDirectory, screenshotName, renderTarget, downscaleFactor, messageConsumer);
        ci.cancel();
    }

    @Inject(method = "takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private static void takeScreenshot(RenderTarget renderTarget, int mipLevel, Consumer<NativeImage> consumer,
                                       CallbackInfo ci) {
        ScreenshotUtil.takeScreenshot(renderTarget, mipLevel, consumer);
        ci.cancel();
    }

}
