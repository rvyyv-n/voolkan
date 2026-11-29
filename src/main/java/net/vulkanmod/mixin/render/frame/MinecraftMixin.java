package net.vulkanmod.mixin.render.frame;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * defer the initial frame-start clear on tile GPUs so lazy swapchain pass start folds it into LOAD_OP_CLEAR;
 * short-circuit frame rendering cleanly before beginFrame/uploads/acquire when Dynamic FPS+ Minimized Render Pause is active.
 */

import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.voolkan.cache.PipelineWarmup;
import dev.voolkan.compat.MacPerfOpts;
import dev.voolkan.compat.TileGpuOpts;
import dev.voolkan.latency.DynamicFpsController;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.Renderer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Shadow public boolean noRender;
    @Shadow @Final private Window window;

    @Inject(method = "runTick", at = @At(value = "HEAD"))
    private void preFrameOps(boolean bl, CallbackInfo ci) {
        if (DynamicFpsController.beginTick(this.window)) {
            return;
        }

//        Renderer.getInstance().preInitFrame();
        Renderer.getInstance().beginFrame();
        PipelineWarmup.stepFrame();

        if (TileGpuOpts.isEnabled()) {
            Renderer.getInstance().getMainPass().deferInitialClear();
        } else {
            Renderer.clearAttachments(GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_COLOR_BUFFER_BIT);
        }
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;D)V"))
    private void beginRender(CommandEncoder instance, GpuTexture gpuTexture, int i, GpuTexture gpuTexture2, double v) {
        // Remove framebuffer clear
        if (DynamicFpsController.isRenderPaused()) {
            return;
        }

        if (MacPerfOpts.inlineImageUploads() && Renderer.isRecording() && Renderer.getInstance().getBoundRenderPass() == null) {
            ImageUploadHelper.INSTANCE.flushInlineTransitions(Renderer.getCommandBuffer());
        }
        ImageUploadHelper.INSTANCE.submitCommands();
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void guardGameRender(GameRenderer gameRenderer, DeltaTracker deltaTracker, boolean renderLevel) {
        if (DynamicFpsController.isRenderPaused()) {
            return;
        }
        gameRenderer.render(deltaTracker, renderLevel);
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/TracyFrameCapture;upload()V"))
    private void guardTracyUpload(TracyFrameCapture instance) {
        if (DynamicFpsController.isRenderPaused()) {
            return;
        }
        instance.upload();
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/TracyFrameCapture;capture(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V"))
    private void guardTracyCapture(TracyFrameCapture instance, RenderTarget target) {
        if (DynamicFpsController.isRenderPaused()) {
            return;
        }
        instance.capture(target);
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;updateDisplay(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
    private void guardUpdateDisplay(Window window, @Nullable TracyFrameCapture tracyFrameCapture) {
        if (DynamicFpsController.isRenderPaused()) {
            DynamicFpsController.finishPausedTick();
            return;
        }
        window.updateDisplay(tracyFrameCapture);
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V"))
    private void guardLimitDisplayFPS(int fps) {
        if (DynamicFpsController.isRenderPaused()) {
            return;
        }
        RenderSystem.limitDisplayFPS(fps);
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At(value = "RETURN"))
    private void beginRender2(CallbackInfo ci) {
//        Renderer.getInstance().beginFrame();
    }

    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen()V"))
    private void removeBlit(RenderTarget instance) {
    }


    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V"))
    private void removeThreadYield() {
    }

}
