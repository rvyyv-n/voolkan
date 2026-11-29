/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.latency;

import com.mojang.blaze3d.platform.Window;
import dev.voolkan.qol.QolState;
import net.minecraft.client.Minecraft;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.SwapChain;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

/**
 * Dynamic FPS+ controller for Minimized Render Pause and Background Audio Dimming.
 * <p>
 * When {@link QolState#pauseOnMinimize} is enabled and the window is minimized or has a 0x0
 * framebuffer surface, rendering is short-circuited before command-buffer recording, chunk upload
 * submission, and {@code vkAcquireNextImageKHR}, while client ticking and networking remain alive
 * via {@code glfwWaitEventsTimeout(0.05)} (~20 Hz, waking immediately on restore/focus/close).
 */
public final class DynamicFpsController {
    /** 50 ms wait aligns with one 20 Hz Minecraft tick and wakes immediately on any GLFW event. */
    private static final double MINIMIZED_WAIT_TIMEOUT_SECONDS = 0.05;

    private static boolean renderPaused = false;
    private static boolean skipNextWakeSample = false;

    private DynamicFpsController() {
    }

    /**
     * Evaluates whether rendering should be paused for the current {@code Minecraft.runTick} call.
     * Must be called on the main/render thread before {@link Renderer#beginFrame()}.
     *
     * @return {@code true} if GPU rendering should be skipped for this tick
     */
    public static boolean beginTick(Window window) {
        if (!QolState.pauseOnMinimize) {
            if (renderPaused) {
                renderPaused = false;
                skipNextWakeSample = true;
                drainRendererUploads();
                FrameLimiter.reset();
            }
            return false;
        }

        boolean shouldPause = isWindowMinimizedOrZeroExtent(window);
        if (shouldPause) {
            renderPaused = true;
            skipNextWakeSample = true;
            FrameLimiter.reset();
            return true;
        }

        if (renderPaused) {
            renderPaused = false;
            skipNextWakeSample = true;
            drainRendererUploads();
            FrameLimiter.reset();
        }
        return false;
    }

    /** Returns {@code true} while the current tick is in Minimized Render Pause. */
    public static boolean isRenderPaused() {
        return renderPaused;
    }

    /**
     * Completes a paused tick cleanly: ensures no command buffer was left open by scheduled tasks,
     * pumps GLFW events with a short sleep so un-minimizing is instant across Windows/Linux/macOS,
     * and resets frame-limiter deadlines.
     */
    public static void finishPausedTick() {
        Renderer renderer = Renderer.getInstance();
        if (renderer != null) {
            if (Renderer.isRecording()) {
                renderer.endFrame();
            }
            // Fence and drain any standalone image/transfer uploads queued during the paused tick
            // so temporary staging buffers scheduled for retirement finish GPU execution before resume.
            renderer.drainPendingStandaloneUploads();
        }

        GLFW.glfwWaitEventsTimeout(MINIMIZED_WAIT_TIMEOUT_SECONDS);
        FrameLimiter.reset();
    }

    private static void drainRendererUploads() {
        Renderer renderer = Renderer.getInstance();
        if (renderer != null) {
            renderer.drainPendingStandaloneUploads();
        }
    }

    /**
     * Returns {@code true} when {@code FrameTimeTracker} should ignore the current frame duration
     * (either because this tick was minimized-paused or because it is the first wake-up frame).
     */
    public static boolean consumeSkipFrameTimeSample() {
        if (renderPaused) {
            return true;
        }
        if (skipNextWakeSample) {
            skipNextWakeSample = false;
            return true;
        }
        return false;
    }

    /**
     * Computes the OpenAL listener master gain multiplier ({@code 0.0f..1.0f}) for background audio
     * dimming without touching Minecraft's saved {@code SoundSource.MASTER} option.
     */
    public static float desiredListenerGain(Minecraft mc) {
        int bgVolume = QolState.backgroundVolume;
        if (bgVolume >= 100 || mc == null) {
            return 1.0f;
        }
        boolean active = mc.isWindowActive();
        Window window = mc.getWindow();
        boolean minimized = window != null && (window.isIconified() || window.isMinimized());
        if (active && !minimized) {
            return 1.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, bgVolume * 0.01f));
    }

    private static boolean isWindowMinimizedOrZeroExtent(Window window) {
        long handle = window != null ? window.handle() : 0L;
        if (handle != 0L && GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE) {
            return true;
        }

        if (handle != 0L && isFramebufferZeroExtent(handle)) {
            return true;
        }

        Renderer renderer = Renderer.getInstance();
        SwapChain swapChain = renderer != null ? renderer.getSwapChain() : null;
        if (swapChain != null && !swapChain.hasImages()) {
            if (handle == 0L) {
                return true;
            }
            // Live framebuffer has recovered (> 0 in both dimensions): schedule a swapchain recreate
            // and wake immediately so rendering cannot deadlock on a stale empty swapchain.
            Renderer.scheduleSwapChainUpdate();
        }

        return false;
    }

    private static boolean isFramebufferZeroExtent(long handle) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            GLFW.glfwGetFramebufferSize(handle, w, h);
            return w.get(0) <= 0 || h.get(0) <= 0;
        }
    }
}
