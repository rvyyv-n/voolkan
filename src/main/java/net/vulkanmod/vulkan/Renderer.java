package net.vulkanmod.vulkan;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * bind guard: fall back to the main render target when a pipeline is bound with no render pass;
 * frame queue of 1, low-latency wait on the previous frame's fence, swapchain image-count option;
 * submission serials so GPU fences can wait for the frame that holds the work recorded when they were created;
 * reset world-scale mode at frame start; clamp scissor rectangles safely to framebuffer bounds;
 * track swapchain imageAvailable semaphore consumption across mid-frame flushes and bind lazy tile-GPU pass on clearAttachments;
 * add offscreen-only frame submission path during Dynamic FPS+ Minimized Render Pause without acquiring or presenting the swapchain;
 * add non-blocking submission completion polling and async screenshot readback lifecycle hooks.
 */

import com.mojang.blaze3d.opengl.GlStateManager;
import dev.voolkan.compat.MacPerfOpts;
import dev.voolkan.compat.TileGpuOpts;
import dev.voolkan.latency.DynamicFpsController;
import dev.voolkan.qol.screenshot.AsyncScreenshotManager;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.Minecraft;
import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.mixin.window.WindowAccessor;
import net.vulkanmod.render.shader.PipelineManager;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.buffer.UploadManager;
import net.vulkanmod.render.profiling.Profiler;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.framebuffer.SwapChain;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.pass.DefaultMainPass;
import net.vulkanmod.vulkan.pass.MainPass;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.PipelineState;
import net.vulkanmod.vulkan.shader.Uniforms;
import net.vulkanmod.vulkan.shader.layout.PushConstants;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.util.VUtil;
import net.vulkanmod.vulkan.util.VkResult;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static net.vulkanmod.vulkan.Vulkan.*;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.EXTDebugUtils.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;

public class Renderer {
    private static Renderer INSTANCE;

    private static VkDevice device;

    private static boolean swapChainUpdate = false;

    public static void initRenderer() {
        INSTANCE = new Renderer();
        INSTANCE.init();
    }

    public static Renderer getInstance() {
        return INSTANCE;
    }

    public static Drawer getDrawer() {
        return INSTANCE.drawer;
    }

    public static int getCurrentFrame() {
        return currentFrame;
    }

    public static int getCurrentImage() {
        return imageIndex;
    }

    private static final LongBuffer BIND_VB_BUFFERS = MemoryUtil.memAllocLong(1);
    private static final LongBuffer BIND_VB_OFFSETS = MemoryUtil.memAllocLong(1);
    private static final long P_BIND_VB_BUFFERS = MemoryUtil.memAddress0(BIND_VB_BUFFERS);
    private static final long P_BIND_VB_OFFSETS = MemoryUtil.memAddress0(BIND_VB_OFFSETS);

    private static final LongBuffer BIND_DESC_SET = MemoryUtil.memAllocLong(1);
    private static final long P_BIND_DESC_SET = MemoryUtil.memAddress0(BIND_DESC_SET);

    private static final int UPLOAD_WAIT_STAGE_MASK =
            VK_PIPELINE_STAGE_DRAW_INDIRECT_BIT
            | VK_PIPELINE_STAGE_VERTEX_INPUT_BIT
            | VK_PIPELINE_STAGE_VERTEX_SHADER_BIT
            | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT
            | VK_PIPELINE_STAGE_TRANSFER_BIT;

    private static final int PUSH_CONSTANTS_SCRATCH_SIZE = 128;
    private static final long P_PUSH_CONSTANTS = MemoryUtil.nmemAlloc(PUSH_CONSTANTS_SCRATCH_SIZE);

    private final Set<Pipeline> usedPipelines = new ObjectOpenHashSet<>();
    private Pipeline boundPipeline;
    private long boundPipelineHandle;

    private boolean scissorValid = false;
    private int vkScissorX, vkScissorY, vkScissorW, vkScissorH;
    private boolean viewportValid = false;
    private int vpX, vpY, vpW, vpH;
    private float boundLineWidth = Float.NaN;
    private long boundVbId = VK_NULL_HANDLE;
    private long boundVbOffset = -1L;
    private long boundIbId = VK_NULL_HANDLE;
    private long boundIbOffset = -1L;
    private int boundIbType = -1;
    private long boundDescLayout = VK_NULL_HANDLE;
    private long boundDescSet = VK_NULL_HANDLE;
    private int boundDescOffsetCount = -1;
    private final int[] boundDescOffsets = new int[16];

    private Drawer drawer;

    private SwapChain swapChain;

    private int framesNum;
    private List<VkCommandBuffer> mainCommandBuffers;
    private long[] imageAvailableSemaphores;
    private long[] renderFinishedSemaphores;
    private long[] inFlightFences;
    // Fence of the most recently submitted frame, VK_NULL_HANDLE when there is none to wait for
    private long lastSubmittedFence = VK_NULL_HANDLE;
    // Number of frame command buffer submissions so far, and the serial last submitted with each frame slot's fence
    private long submitSerial = 0;
    private long[] slotSerials;
    private List<CommandPool.CommandBuffer> transferCbs;

    private Framebuffer boundFramebuffer;
    private RenderPass boundRenderPass;
    private boolean warnedNoRenderPass = false;

    private static int currentFrame = 0;
    private static int imageIndex;
    private static int lastReset = -1;
    private VkCommandBuffer currentCmdBuffer;
    private boolean recordingCmds = false;
    private boolean offscreenOnlyFrame = false;
    private boolean imageAvailableConsumed = false;
    private boolean swapChainAcquireAttempted = false;
    int recursion = 0;

    MainPass mainPass;

    private final List<Runnable> onResizeCallbacks = new ObjectArrayList<>();

    public static final int MAX_FRAME_QUEUE = 5;

    public Renderer() {
        device = Vulkan.getVkDevice();
        framesNum = clampFrameQueue(Initializer.CONFIG.frameQueueSize);
    }

    private static int clampFrameQueue(int size) {
        return Math.max(1, Math.min(size, MAX_FRAME_QUEUE));
    }

    public static void setLineWidth(float width) {
        if (!INSTANCE.recordingCmds || INSTANCE.boundLineWidth == width) {
            return;
        }
        INSTANCE.boundLineWidth = width;
        vkCmdSetLineWidth(INSTANCE.currentCmdBuffer, width);
    }

    private void invalidateCmdState() {
        this.scissorValid = false;
        this.viewportValid = false;
        this.boundLineWidth = Float.NaN;
        this.boundVbId = VK_NULL_HANDLE;
        this.boundVbOffset = -1L;
        this.boundIbId = VK_NULL_HANDLE;
        this.boundIbOffset = -1L;
        this.boundIbType = -1;
        this.boundDescLayout = VK_NULL_HANDLE;
        this.boundDescSet = VK_NULL_HANDLE;
        this.boundDescOffsetCount = -1;
    }

    public void bindVertexBuffer(VkCommandBuffer commandBuffer, long bufferId, long offset) {
        if (commandBuffer == this.currentCmdBuffer) {
            if (this.boundVbId == bufferId && this.boundVbOffset == offset) {
                return;
            }
            this.boundVbId = bufferId;
            this.boundVbOffset = offset;
        }
        VUtil.UNSAFE.putLong(P_BIND_VB_BUFFERS, bufferId);
        VUtil.UNSAFE.putLong(P_BIND_VB_OFFSETS, offset);
        nvkCmdBindVertexBuffers(commandBuffer, 0, 1, P_BIND_VB_BUFFERS, P_BIND_VB_OFFSETS);
    }

    public void bindIndexBuffer(VkCommandBuffer commandBuffer, long bufferId, long offset, int indexType) {
        if (commandBuffer == this.currentCmdBuffer) {
            if (this.boundIbId == bufferId && this.boundIbOffset == offset && this.boundIbType == indexType) {
                return;
            }
            this.boundIbId = bufferId;
            this.boundIbOffset = offset;
            this.boundIbType = indexType;
        }
        vkCmdBindIndexBuffer(commandBuffer, bufferId, offset, indexType);
    }

    public void bindDescriptorSet(VkCommandBuffer commandBuffer, int bindPoint, long pipelineLayout,
                                  long descriptorSet, IntBuffer dynamicOffsets, int offsetCount) {
        if (commandBuffer == this.currentCmdBuffer && bindPoint == VK_PIPELINE_BIND_POINT_GRAPHICS
                && offsetCount <= this.boundDescOffsets.length) {
            if (this.boundDescLayout == pipelineLayout
                    && this.boundDescSet == descriptorSet
                    && this.boundDescOffsetCount == offsetCount) {
                boolean same = true;
                for (int i = 0; i < offsetCount; i++) {
                    if (this.boundDescOffsets[i] != dynamicOffsets.get(i)) {
                        same = false;
                        break;
                    }
                }
                if (same) {
                    return;
                }
            }
            this.boundDescLayout = pipelineLayout;
            this.boundDescSet = descriptorSet;
            this.boundDescOffsetCount = offsetCount;
            for (int i = 0; i < offsetCount; i++) {
                this.boundDescOffsets[i] = dynamicOffsets.get(i);
            }
        } else if (commandBuffer == this.currentCmdBuffer && bindPoint == VK_PIPELINE_BIND_POINT_GRAPHICS) {
            this.boundDescLayout = VK_NULL_HANDLE;
            this.boundDescSet = VK_NULL_HANDLE;
            this.boundDescOffsetCount = -1;
        }
        VUtil.UNSAFE.putLong(P_BIND_DESC_SET, descriptorSet);
        long pOffsets = offsetCount > 0 ? MemoryUtil.memAddress0(dynamicOffsets) : 0L;
        nvkCmdBindDescriptorSets(commandBuffer, bindPoint, pipelineLayout, 0, 1, P_BIND_DESC_SET, offsetCount, pOffsets);
    }

    private void init() {
        MemoryManager.createInstance(Renderer.getFramesNum());
        Vulkan.createStagingBuffers();

        swapChain = new SwapChain();
        syncWindowFramebufferSizeMacOS();
        mainPass = DefaultMainPass.create();

        drawer = new Drawer();
        drawer.createResources(framesNum);

        Uniforms.setupDefaultUniforms();
        PipelineManager.init();
        UploadManager.createInstance();

        allocateCommandBuffers();
        createSyncObjects();
    }

    private void allocateCommandBuffers() {
        if (mainCommandBuffers != null) {
            mainCommandBuffers.forEach(commandBuffer -> vkFreeCommandBuffers(device, Vulkan.getCommandPool(), commandBuffer));
        }

        mainCommandBuffers = new ArrayList<>(framesNum);

        try (MemoryStack stack = stackPush()) {
            VkCommandBufferAllocateInfo allocInfo = VkCommandBufferAllocateInfo.calloc(stack);
            allocInfo.sType(VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO);
            allocInfo.commandPool(getCommandPool());
            allocInfo.level(VK_COMMAND_BUFFER_LEVEL_PRIMARY);
            allocInfo.commandBufferCount(framesNum);

            PointerBuffer pCommandBuffers = stack.mallocPointer(framesNum);

            int vkResult = vkAllocateCommandBuffers(device, allocInfo, pCommandBuffers);
            if (vkResult != VK_SUCCESS) {
                throw new RuntimeException("Failed to allocate command buffers: %s".formatted(VkResult.decode(vkResult)));
            }

            for (int i = 0; i < framesNum; i++) {
                mainCommandBuffers.add(new VkCommandBuffer(pCommandBuffers.get(i), device));
            }
        }

        if (transferCbs != null) {
            transferCbs.forEach(commandBuffer -> {
                vkResetCommandBuffer(commandBuffer.handle, 0);
                commandBuffer.reset();
            });
        }

        transferCbs = new ArrayList<>(framesNum);

        for (int i = 0; i < framesNum; i++) {
            transferCbs.add(DeviceManager.getTransferQueue().getCommandPool().getCommandBuffer());
        }
    }

    private void createSyncObjects() {
        // Render finished semaphore are signaled only after vkQueuePresentKHR has finished execution,
        // only vkAcquireNextImageKHR can guarantee that, hence we need as many semaphores as swapchain images
        int swapChainImages = swapChain.getImagesNum();
        renderFinishedSemaphores = new long[swapChainImages];

        imageAvailableSemaphores = new long[framesNum];
        inFlightFences = new long[framesNum];
        slotSerials = new long[framesNum];

        try (MemoryStack stack = stackPush()) {
            VkSemaphoreCreateInfo semaphoreInfo = VkSemaphoreCreateInfo.calloc(stack);
            semaphoreInfo.sType(VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO);

            VkFenceCreateInfo fenceInfo = VkFenceCreateInfo.calloc(stack);
            fenceInfo.sType(VK_STRUCTURE_TYPE_FENCE_CREATE_INFO);
            fenceInfo.flags(VK_FENCE_CREATE_SIGNALED_BIT);

            LongBuffer pImageAvailableSemaphore = stack.mallocLong(1);
            LongBuffer pRenderFinishedSemaphore = stack.mallocLong(1);
            LongBuffer pFence = stack.mallocLong(1);

            for (int i = 0; i < framesNum; i++) {

                if (vkCreateSemaphore(device, semaphoreInfo, null, pImageAvailableSemaphore) != VK_SUCCESS
                    || vkCreateFence(device, fenceInfo, null, pFence) != VK_SUCCESS) {

                    throw new RuntimeException("Failed to create synchronization objects for the frame: " + i);
                }

                imageAvailableSemaphores[i] = pImageAvailableSemaphore.get(0);
                inFlightFences[i] = pFence.get(0);
            }

            for (int i = 0; i < swapChainImages; ++i) {
                if (vkCreateSemaphore(device, semaphoreInfo, null, pRenderFinishedSemaphore) != VK_SUCCESS) {

                    throw new RuntimeException("Failed to create synchronization objects for the image: " + i);
                }

                renderFinishedSemaphores[i] = pRenderFinishedSemaphore.get(0);
            }
        }
    }

    public void preInitFrame() {
        Profiler p = Profiler.getMainProfiler();
        p.pop();
        p.round();
        p.push("Frame_ops");

        drawer.resetBuffers(currentFrame);

        WorldRenderer.getInstance().uploadSections();
        UploadManager.INSTANCE.submitUploads();
    }

    public void beginFrame() {
        this.recursion++;

        if (swapChainUpdate && recursion <= 1) {
            recreateSwapChain();
            swapChainUpdate = false;
        }

        if (this.recursion <= 1) {
            AsyncScreenshotManager.discardUnsubmitted(this.submitSerial);
        }

        // In case this is a recursive call end prev frame
        if (this.recursion > 1) {
            this.endFrame();
        }

        Profiler p = Profiler.getMainProfiler();
        p.pop();
        p.push("Frame_fence");

        vkWaitForFences(device, inFlightFences[currentFrame], true, VUtil.UINT64_MAX);
        AsyncScreenshotManager.pollCompleted();

        p.pop();
        p.push("Begin_rendering");

        submitUploads();

        MemoryManager.getInstance().initFrame(currentFrame);
        mainPass.resetWorld();
        drawer.setCurrentFrame(currentFrame);
        Vulkan.getStagingBuffers().beginFrame(currentFrame);

        this.preInitFrame();

        resetDescriptors();

        currentCmdBuffer = mainCommandBuffers.get(currentFrame);
        vkResetCommandBuffer(currentCmdBuffer, 0);
        this.offscreenOnlyFrame = false;
        this.swapChainAcquireAttempted = false;
        this.swapChain.setAcquired(false);
        this.imageAvailableConsumed = false;

        try (MemoryStack stack = stackPush()) {
            if (!MacPerfOpts.lateAcquire()) {
                acquireSwapChainImage(stack);
            }

            this.beginMainRenderPass(stack);
        }

        p.pop();
    }

    /**
     * Starts a minimal offscreen-only recording frame while Minimized Render Pause is active
     * (e.g. for resource-reload atlas baking), bypassing chunk uploads and swapchain acquire/present.
     */
    private void beginOffscreenFrame() {
        this.recursion++;

        if (this.recursion > 1) {
            this.endFrame();
        }

        vkWaitForFences(device, inFlightFences[currentFrame], true, VUtil.UINT64_MAX);
        AsyncScreenshotManager.pollCompleted();

        // Drain any standalone paused uploads synchronously before reclaiming frame-slot staging buffers.
        drainPendingStandaloneUploads();

        MemoryManager.getInstance().initFrame(currentFrame);
        mainPass.resetWorld();
        drawer.setCurrentFrame(currentFrame);
        Vulkan.getStagingBuffers().beginFrame(currentFrame);
        drawer.resetBuffers(currentFrame);
        resetDescriptors();

        currentCmdBuffer = mainCommandBuffers.get(currentFrame);
        vkResetCommandBuffer(currentCmdBuffer, 0);
        this.offscreenOnlyFrame = true;
        this.swapChainAcquireAttempted = true;
        this.swapChain.setAcquired(false);
        this.imageAvailableConsumed = false;

        try (MemoryStack stack = stackPush()) {
            this.beginOffscreenCommandBuffer(stack);
        }
    }

    private void beginOffscreenCommandBuffer(MemoryStack stack) {
        VkCommandBufferBeginInfo beginInfo = VkCommandBufferBeginInfo.calloc(stack);
        beginInfo.sType(VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO);
        beginInfo.flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);

        int vkResult = vkBeginCommandBuffer(currentCmdBuffer, beginInfo);
        if (vkResult != VK_SUCCESS) {
            throw new RuntimeException("Failed to begin offscreen command buffer: %s".formatted(VkResult.decode(vkResult)));
        }

        recordingCmds = true;
        invalidateCmdState();
        resetDynamicState(currentCmdBuffer);
    }

    /**
     * Submits and fences any standalone image or transfer uploads queued outside an active frame so
     * temporary staging buffers scheduled for frame-slot retirement cannot be freed while in flight.
     */
    public void drainPendingStandaloneUploads() {
        boolean submitted = false;
        if (transferCbs != null && currentFrame < transferCbs.size()) {
            var transferCb = transferCbs.get(currentFrame);
            if (transferCb != null && transferCb.isRecording()) {
                submitTransferCbSync();
                submitted = true;
            }
        }
        if (ImageUploadHelper.INSTANCE.getCommandBuffer() != null) {
            ImageUploadHelper.INSTANCE.submitCommands(false);
            submitted = true;
        }
        if (submitted) {
            waitFences();
        }
    }

    private void acquireSwapChainImage(MemoryStack stack) {
        this.swapChainAcquireAttempted = true;
        // Check is swapchain has images before acquiring
        if (swapChain.hasImages()) {
            IntBuffer pImageIndex = stack.mallocInt(1);
            long semaphore = imageAvailableSemaphores[currentFrame];

            int vkResult = vkAcquireNextImageKHR(device, swapChain.getId(), VUtil.UINT64_MAX,
                                                 semaphore, VK_NULL_HANDLE, pImageIndex);

            if (vkResult == VK_SUCCESS || vkResult == VK_SUBOPTIMAL_KHR) {
                imageIndex = pImageIndex.get(0);
                swapChain.setAcquired(true);
                imageAvailableConsumed = false;
                if (vkResult == VK_SUBOPTIMAL_KHR) {
                    swapChainUpdate = true;
                }
            } else if (vkResult == VK_ERROR_OUT_OF_DATE_KHR) {
                swapChainUpdate = true;
            } else {
                throw new RuntimeException("Cannot acquire next swap chain image: %s".formatted(VkResult.decode(vkResult)));
            }
        }
    }

    /** Acquires the swapchain image lazily on macOS once the frame actually accesses the swapchain. */
    public void ensureSwapChainImageAcquired() {
        if (!this.recordingCmds || this.swapChainAcquireAttempted || !this.swapChain.hasImages()) {
            return;
        }
        try (MemoryStack stack = stackPush()) {
            acquireSwapChainImage(stack);
        }
    }

    private void beginMainRenderPass(MemoryStack stack) {
        VkCommandBufferBeginInfo beginInfo = VkCommandBufferBeginInfo.calloc(stack);
        beginInfo.sType(VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO);
        beginInfo.flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);

        VkCommandBuffer commandBuffer = currentCmdBuffer;

        int vkResult = vkBeginCommandBuffer(commandBuffer, beginInfo);
        if (vkResult != VK_SUCCESS) {
            throw new RuntimeException("Failed to begin recording command buffer: %s".formatted(VkResult.decode(vkResult)));
        }

        recordingCmds = true;
        invalidateCmdState();
        mainPass.begin(commandBuffer, stack);

        resetDynamicState(commandBuffer);
    }

    public void endFrame() {
        if (!recordingCmds)
            return;

        if (this.recursion == 0) {
            return;
        }
        this.recursion--;

        Profiler p = Profiler.getMainProfiler();
        p.push("End_rendering");

        if (this.offscreenOnlyFrame) {
            this.endRenderPass(currentCmdBuffer);
            if (MacPerfOpts.inlineImageUploads()) {
                ImageUploadHelper.INSTANCE.flushInlineTransitions(currentCmdBuffer);
            }
            int result = vkEndCommandBuffer(currentCmdBuffer);
            if (result != VK_SUCCESS) {
                throw new RuntimeException("Failed to end offscreen command buffer: " + result);
            }
        } else {
            mainPass.end(currentCmdBuffer);
        }

        submitUploads();
        waitFences();

        submitFrame();
        this.offscreenOnlyFrame = false;
        recordingCmds = false;
        this.boundRenderPass = null;
        this.boundFramebuffer = null;
        invalidateCmdState();
        AsyncScreenshotManager.pollCompleted();

        p.pop();
        p.push("Post_rendering");
    }

    /**
     * Low-latency mode: block until the GPU has finished the frame that was just submitted.
     * Called right before the game polls input for the next frame, so the input that the next
     * frame is built from is never older than one finished frame, instead of up to
     * (frame queue size) frames. The cost is that CPU and GPU no longer overlap.
     */
    public void waitForLastFrame() {
        if (!Initializer.CONFIG.lowLatency || lastSubmittedFence == VK_NULL_HANDLE) {
            return;
        }

        vkWaitForFences(device, lastSubmittedFence, true, VUtil.UINT64_MAX);
    }

    private void submitFrame() {
        try (MemoryStack stack = stackPush()) {
            int vkResult;

            VkSubmitInfo submitInfo = VkSubmitInfo.calloc(stack);
            submitInfo.sType(VK_STRUCTURE_TYPE_SUBMIT_INFO);

            // Submitted commands waited before main command buffer
            int waitSemaphoreCount = Synchronization.INSTANCE.getWaitSemaphoreCount();
            boolean waitImageAvailable = swapChain.isAcquired() && !imageAvailableConsumed;
            int totalWaitSemaphores = waitSemaphoreCount;

            // Swapchain has an acquired image,
            // the corresponding acquire operation has to be waited before running this command buffer
            if (waitImageAvailable) {
                totalWaitSemaphores += 1;
            }

            LongBuffer waitSemaphores = stack.mallocLong(totalWaitSemaphores);
            IntBuffer waitDstStageMask = stack.mallocInt(totalWaitSemaphores);

            Synchronization.INSTANCE.getWaitSemaphores(waitSemaphores);

            for (int i = 0; i < waitSemaphoreCount; i++) {
                waitDstStageMask.put(i, UPLOAD_WAIT_STAGE_MASK);
            }

            if (waitImageAvailable) {
                waitSemaphores.put(totalWaitSemaphores - 1, imageAvailableSemaphores[currentFrame]);
                waitDstStageMask.put(totalWaitSemaphores - 1, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT);
            }

            waitSemaphores.position(0);
            waitSemaphores.limit(totalWaitSemaphores);

            submitInfo.pWaitSemaphores(waitSemaphores);
            submitInfo.waitSemaphoreCount(waitSemaphores.limit());
            submitInfo.pWaitDstStageMask(waitDstStageMask);
            submitInfo.pCommandBuffers(stack.pointers(currentCmdBuffer));

            if (swapChain.isAcquired()) {
                submitInfo.pSignalSemaphores(stack.longs(renderFinishedSemaphores[imageIndex]));
            }

            vkResetFences(device, inFlightFences[currentFrame]);

            if ((vkResult = vkQueueSubmit(DeviceManager.getGraphicsQueue().vkQueue(), submitInfo, inFlightFences[currentFrame])) != VK_SUCCESS) {
                vkResetFences(device, inFlightFences[currentFrame]);
                throw new RuntimeException("Failed to submit draw command buffer: %s".formatted(VkResult.decode(vkResult)));
            }

            lastSubmittedFence = inFlightFences[currentFrame];
            slotSerials[currentFrame] = ++submitSerial;
            ImageUploadHelper.INSTANCE.onMainCmdBufferSubmitted();

            // Semaphore waited command buffers will be reset right after waiting this command buffer's fence
            Synchronization.INSTANCE.scheduleCbReset();

            if (swapChain.isAcquired()) {
                VkPresentInfoKHR presentInfo = VkPresentInfoKHR.calloc(stack);
                presentInfo.sType(VK_STRUCTURE_TYPE_PRESENT_INFO_KHR);

                presentInfo.pWaitSemaphores(stack.longs(renderFinishedSemaphores[imageIndex]));

                presentInfo.swapchainCount(1);
                presentInfo.pSwapchains(stack.longs(swapChain.getId()));

                presentInfo.pImageIndices(stack.ints(imageIndex));

                vkResult = vkQueuePresentKHR(DeviceManager.getPresentQueue().vkQueue(), presentInfo);

                if (vkResult == VK_ERROR_OUT_OF_DATE_KHR || vkResult == VK_SUBOPTIMAL_KHR || swapChainUpdate) {
                    swapChainUpdate = true;
                } else if (vkResult != VK_SUCCESS) {
                    throw new RuntimeException("Failed to present rendered frame: %s".formatted(VkResult.decode(vkResult)));
                }
            }

            Vulkan.getStagingBuffers().endFrame(currentFrame);
            MemoryManager.getInstance().onFrameSubmitted();

            currentFrame = (currentFrame + 1) % framesNum;
            swapChain.setAcquired(false);
            imageAvailableConsumed = false;
            swapChainAcquireAttempted = false;
        }
    }

    /**
     * Called in case draw results are needed before the end of the frame
     */
    public void flushCmds() {
        if (!this.recordingCmds)
            return;

        try (MemoryStack stack = stackPush()) {
            int vkResult;

            this.endRenderPass(currentCmdBuffer);
            if (MacPerfOpts.inlineImageUploads()) {
                ImageUploadHelper.INSTANCE.flushInlineTransitions(currentCmdBuffer);
            }
            vkEndCommandBuffer(currentCmdBuffer);

            submitUploads();
            waitFences();

            VkSubmitInfo submitInfo = VkSubmitInfo.calloc(stack);
            submitInfo.sType(VK_STRUCTURE_TYPE_SUBMIT_INFO);

            submitInfo.pCommandBuffers(stack.pointers(currentCmdBuffer));

            int waitSemaphoreCount = Synchronization.INSTANCE.getWaitSemaphoreCount();
            boolean waitImageAvailable = swapChain.isAcquired() && !imageAvailableConsumed;
            int totalWaitSemaphores = waitSemaphoreCount + (waitImageAvailable ? 1 : 0);

            LongBuffer waitSemaphores = stack.mallocLong(totalWaitSemaphores);
            IntBuffer waitDstStageMask = stack.mallocInt(totalWaitSemaphores);

            Synchronization.INSTANCE.getWaitSemaphores(waitSemaphores);

            for (int i = 0; i < waitSemaphoreCount; i++) {
                waitDstStageMask.put(i, UPLOAD_WAIT_STAGE_MASK);
            }

            if (waitImageAvailable) {
                waitSemaphores.put(totalWaitSemaphores - 1, imageAvailableSemaphores[currentFrame]);
                waitDstStageMask.put(totalWaitSemaphores - 1, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT);
            }

            waitSemaphores.position(0);
            waitSemaphores.limit(totalWaitSemaphores);

            submitInfo.pWaitSemaphores(waitSemaphores);
            submitInfo.waitSemaphoreCount(waitSemaphores.limit());
            submitInfo.pWaitDstStageMask(waitDstStageMask);

            vkResetFences(device, inFlightFences[currentFrame]);
            if ((vkResult = vkQueueSubmit(DeviceManager.getGraphicsQueue().vkQueue(), submitInfo, inFlightFences[currentFrame])) != VK_SUCCESS) {
                vkResetFences(device, inFlightFences[currentFrame]);
                throw new RuntimeException("Failed to submit draw command buffer: %s".formatted(VkResult.decode(vkResult)));
            }

            if (waitImageAvailable) {
                imageAvailableConsumed = true;
            }

            slotSerials[currentFrame] = ++submitSerial;
            ImageUploadHelper.INSTANCE.onMainCmdBufferSubmitted();
            Synchronization.INSTANCE.scheduleCbReset();

            if (MacPerfOpts.unifiedGpuBuffers()) {
                // Ensure all frame slots are retired on a mid-frame flush so ringed uniform cursors
                // advancing on submitSerial can never wrap onto an earlier in-flight frame slot.
                vkWaitForFences(device, inFlightFences, true, VUtil.UINT64_MAX);
            } else {
                vkWaitForFences(device, inFlightFences[currentFrame], true, VUtil.UINT64_MAX);
            }
            Vulkan.getStagingBuffer().reset();

            if (this.offscreenOnlyFrame) {
                this.beginOffscreenCommandBuffer(stack);
            } else {
                this.beginMainRenderPass(stack);
            }
        }
    }

    /** Serial of the submission that will contain the commands recorded from now on. */
    public long nextSubmitSerial() {
        return submitSerial + 1;
    }

    /** Highest submission serial that has been submitted to the graphics queue so far. */
    public long getSubmitSerial() {
        return submitSerial;
    }

    /**
     * Non-blocking check whether the GPU has finished executing the submission with {@code serial}.
     * Never flushes command buffers or blocks on a fence.
     */
    public boolean isSubmissionComplete(long serial) {
        if (serial <= 0L) {
            return true;
        }
        if (serial > submitSerial) {
            return false;
        }
        if (slotSerials == null || inFlightFences == null) {
            return true;
        }
        for (int i = 0; i < slotSerials.length; i++) {
            if (slotSerials[i] == serial) {
                return vkGetFenceStatus(device, inFlightFences[i]) == VK_SUCCESS;
            }
        }
        return true;
    }

    /**
     * Waits until the GPU has finished the submission with the given serial (see nextSubmitSerial).
     * A submission that has not happened yet is flushed when the caller is willing to wait, and reported
     * as not complete for a poll (timeout 0), like a GL fence without the flush flag.
     *
     * @return true if the submission has completed
     */
    public boolean awaitSubmission(long serial, long timeoutNanos) {
        if (serial > submitSerial) {
            if (timeoutNanos == 0 || !recordingCmds) {
                return false;
            }

            flushCmds();
        }

        // A frame slot's fence is reused by later submissions; once the slot holds a newer serial this one is long done
        for (int i = 0; i < slotSerials.length; i++) {
            if (slotSerials[i] == serial) {
                return vkWaitForFences(device, inFlightFences[i], true, timeoutNanos) == VK_SUCCESS;
            }
        }

        return true;
    }

    public void submitTransferCbSync() {
        var transferCb = transferCbs.get(currentFrame);

        if (transferCb.isRecording()) {
            final var transferQueue = DeviceManager.getTransferQueue();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                transferCb.submitCommands(stack, transferQueue.vkQueue(), false);
            }

            Synchronization.INSTANCE.addCommandBuffer(transferCb, false);

            transferCbs.set(currentFrame, transferQueue.getCommandPool().getCommandBuffer());
        }
    }

    public void submitUploads() {
        var transferCb = transferCbs.get(currentFrame);

        if (transferCb.isRecording()) {
            final var transferQueue = DeviceManager.getTransferQueue();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                transferCb.submitCommands(stack, transferQueue.vkQueue(), true);
            }

            Synchronization.INSTANCE.addCommandBuffer(transferCb, true);

            transferCbs.set(currentFrame, transferQueue.getCommandPool().getCommandBuffer());
        }

        ImageUploadHelper.INSTANCE.submitCommands();
    }

    public void endRenderPass() {
        endRenderPass(currentCmdBuffer);
    }

    public void endRenderPass(VkCommandBuffer commandBuffer) {
        if (!recordingCmds || this.boundFramebuffer == null)
            return;

        this.boundRenderPass.endRenderPass(commandBuffer);

        this.boundRenderPass = null;
        this.boundFramebuffer = null;
        this.boundPipelineHandle = 0;
        this.boundPipeline = null;
        this.boundDescLayout = VK_NULL_HANDLE;
        this.boundDescSet = VK_NULL_HANDLE;
        this.boundDescOffsetCount = -1;
        if (this.mainPass != null) {
            this.mainPass.invalidateCleanDepth();
        }

        VkGlFramebuffer.resetBoundFramebuffer();
    }

    public boolean beginRenderPass(RenderPass renderPass, Framebuffer framebuffer) {
        if (!recordingCmds) {
            if (DynamicFpsController.isRenderPaused()) {
                if (framebuffer == this.swapChain) {
                    return false;
                }
                this.beginOffscreenFrame();
            } else {
                this.beginFrame();
            }

            recordingCmds = true;
        }

        if (this.offscreenOnlyFrame && framebuffer == this.swapChain) {
            return false;
        }

        if (MacPerfOpts.lateAcquire() && framebuffer == this.swapChain) {
            this.ensureSwapChainImageAcquired();
        }

        if (this.boundFramebuffer != framebuffer) {
            this.endRenderPass(currentCmdBuffer);
            if (MacPerfOpts.inlineImageUploads()) {
                ImageUploadHelper.INSTANCE.flushInlineTransitions(currentCmdBuffer);
            }

            try (MemoryStack stack = stackPush()) {
                framebuffer.beginRenderPass(currentCmdBuffer, renderPass, stack);
            }

            this.boundFramebuffer = framebuffer;
            this.boundRenderPass = renderPass;
            this.boundPipelineHandle = 0;
            this.boundPipeline = null;
            this.boundDescLayout = VK_NULL_HANDLE;
            this.boundDescSet = VK_NULL_HANDLE;
            this.boundDescOffsetCount = -1;

            Renderer.setViewportState(0, 0, framebuffer.getLevelWidth(), framebuffer.getLevelHeight());
            Renderer.setScissor(0, 0, framebuffer.getLevelWidth(), framebuffer.getLevelHeight());
        }

        return true;
    }

    public void addUsedPipeline(Pipeline pipeline) {
        usedPipelines.add(pipeline);
    }

    public void removeUsedPipeline(Pipeline pipeline) {
        usedPipelines.remove(pipeline);
    }

    private void waitFences() {
        // Make sure there are no uploads/transitions scheduled
        Synchronization.INSTANCE.waitFences();
    }

    private void resetDescriptors() {
        if (!MacPerfOpts.persistentDescriptorCache()) {
            for (Pipeline pipeline : usedPipelines) {
                pipeline.resetDescriptorPool(currentFrame);
            }
        }

        usedPipelines.clear();
        boundPipeline = null;
        boundPipelineHandle = 0;
    }

    void waitForSwapChain() {
        vkResetFences(device, inFlightFences[currentFrame]);

//        constexpr VkPipelineStageFlags t=VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            //Empty Submit
            VkSubmitInfo info = VkSubmitInfo.calloc(stack)
                                            .sType$Default()
                                            .pWaitSemaphores(stack.longs(imageAvailableSemaphores[currentFrame]))
                                            .pWaitDstStageMask(stack.ints(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT));

            vkQueueSubmit(DeviceManager.getGraphicsQueue().vkQueue(), info, inFlightFences[currentFrame]);
            vkWaitForFences(device, inFlightFences[currentFrame], true, -1);
        }
    }

    @SuppressWarnings("UnreachableCode")
    private void recreateSwapChain() {
        submitUploads();
        UploadManager.INSTANCE.syncUploads();
        waitFences();
        Vulkan.waitIdle();
        AsyncScreenshotManager.onDeviceIdle();
        Synchronization.INSTANCE.clearSemaphoresAfterIdle();

        mainCommandBuffers.forEach(commandBuffer -> vkResetCommandBuffer(commandBuffer, 0));
        ImageUploadHelper.INSTANCE.clearInlineTransitions();
        recordingCmds = false;
        imageAvailableConsumed = false;
        swapChainAcquireAttempted = false;
        imageIndex = 0;

        swapChain.recreate();

        //Semaphores need to be recreated in order to make them unsignaled
        destroySyncObjects();

        int newFramesNum = clampFrameQueue(Initializer.CONFIG.frameQueueSize);

        if (framesNum != newFramesNum) {
            framesNum = newFramesNum;
            MemoryManager.getInstance().freeAllBuffers();
            MemoryManager.createInstance(newFramesNum);
            swapChain.syncDepthAttachments(newFramesNum);
            createStagingBuffers();
            allocateCommandBuffers();

            Pipeline.recreateDescriptorSets(framesNum);

            drawer.createResources(framesNum);
        }

        createSyncObjects();
        this.mainPass.onResize();

        this.onResizeCallbacks.forEach(Runnable::run);
        syncWindowFramebufferSizeMacOS();
        ((WindowAccessor) (Object) Minecraft.getInstance().getWindow()).getEventHandler().resizeDisplay();

        currentFrame = 0;
    }

    /** Keeps Minecraft's Window framebuffer size locked to the actual swapchain extent on macOS. */
    private void syncWindowFramebufferSizeMacOS() {
        if (!net.vulkanmod.config.Platform.isMacOS() || this.swapChain == null || !this.swapChain.hasImages()) {
            return;
        }
        int swapWidth = this.swapChain.getWidth();
        int swapHeight = this.swapChain.getHeight();
        if (swapWidth <= 0 || swapHeight <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return;
        }
        var window = mc.getWindow();
        if (window.getWidth() != swapWidth || window.getHeight() != swapHeight) {
            window.setWidth(swapWidth);
            window.setHeight(swapHeight);
        }
    }

    public void cleanUpResources() {
        AsyncScreenshotManager.shutdown();
        WorldRenderer.getInstance().cleanUp();
        destroySyncObjects();

        drawer.cleanUpResources();
        mainPass.cleanUp();
        swapChain.cleanUp();

        PipelineManager.destroyPipelines();
        VTextureSelector.getWhiteTexture().free();
    }

    private void destroySyncObjects() {
        lastSubmittedFence = VK_NULL_HANDLE;

        for (int i = 0; i < inFlightFences.length; ++i) {
            vkDestroyFence(device, inFlightFences[i], null);
            vkDestroySemaphore(device, imageAvailableSemaphores[i], null);
        }

        for (int i = 0; i < renderFinishedSemaphores.length; ++i) {
            vkDestroySemaphore(device, renderFinishedSemaphores[i], null);
        }
    }

    public void addOnResizeCallback(Runnable runnable) {
        this.onResizeCallbacks.add(runnable);
    }

    public void bindGraphicsPipeline(GraphicsPipeline pipeline) {
        VkCommandBuffer commandBuffer = currentCmdBuffer;

        // Like GL's default framebuffer: with no pass bound, draw into the main target
        if (this.boundRenderPass == null) {
            if (!this.recordingCmds) {
                return;
            }

            if (!warnedNoRenderPass && !TileGpuOpts.isEnabled()) {
                warnedNoRenderPass = true;
                Initializer.LOGGER.warn("Graphics pipeline bound with no render pass: rebinding the main target");
            }

            this.mainPass.rebindMainTarget();

            if (this.boundRenderPass == null) {
                return;
            }
        }

        PipelineState currentState = PipelineState.getCurrentPipelineState(boundRenderPass);
        if (this.mainPass != null && PipelineState.DepthState.depthMask(currentState.getDepthStateValue())) {
            this.mainPass.invalidateCleanDepth();
        }
        final long handle = pipeline.getHandle(currentState);

        if (handle == 0) {
            Initializer.LOGGER.error("Failed to get graphics pipeline handle for " + pipeline.name);
            return;
        }

        if (boundPipelineHandle == handle) {
            return;
        }

        vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_GRAPHICS, handle);
        boundPipelineHandle = handle;
        boundPipeline = pipeline;
        addUsedPipeline(pipeline);
    }

    public void uploadAndBindUBOs(Pipeline pipeline) {
        VkCommandBuffer commandBuffer = currentCmdBuffer;
        pipeline.bindDescriptorSets(commandBuffer, currentFrame);
    }

    public void pushConstants(Pipeline pipeline) {
        VkCommandBuffer commandBuffer = currentCmdBuffer;

        PushConstants pushConstants = pipeline.getPushConstants();
        int size = pushConstants.getSize();

        if (size <= PUSH_CONSTANTS_SCRATCH_SIZE) {
            pushConstants.update(P_PUSH_CONSTANTS);
            nvkCmdPushConstants(commandBuffer, pipeline.getLayout(), VK_SHADER_STAGE_VERTEX_BIT, 0, size, P_PUSH_CONSTANTS);
            return;
        }

        try (MemoryStack stack = stackPush()) {
            ByteBuffer buffer = stack.malloc(size);
            long ptr = MemoryUtil.memAddress0(buffer);
            pushConstants.update(ptr);

            nvkCmdPushConstants(commandBuffer, pipeline.getLayout(), VK_SHADER_STAGE_VERTEX_BIT, 0, size, ptr);
        }
    }

    public Pipeline getBoundPipeline() {
        return boundPipeline;
    }

    public void setBoundFramebuffer(Framebuffer framebuffer) {
        this.boundFramebuffer = framebuffer;
    }

    public Framebuffer getBoundFramebuffer() {
        return boundFramebuffer;
    }

    public void setBoundRenderPass(RenderPass boundRenderPass) {
        this.boundRenderPass = boundRenderPass;
    }

    public RenderPass getBoundRenderPass() {
        return boundRenderPass;
    }

    public void setMainPass(MainPass mainPass) {
        this.mainPass = mainPass;
    }

    public MainPass getMainPass() {
        return this.mainPass;
    }

    public SwapChain getSwapChain() {
        return swapChain;
    }

    public CommandPool.CommandBuffer getTransferCb() {
        return transferCbs.get(currentFrame);
    }

    private static void resetDynamicState(VkCommandBuffer commandBuffer) {
        vkCmdSetDepthBias(commandBuffer, 0.0F, 0.0F, 0.0F);

        INSTANCE.boundLineWidth = 1.0F;
        vkCmdSetLineWidth(commandBuffer, 1.0F);
    }

    public static void setDepthBias(float constant, float slope) {
        VkCommandBuffer commandBuffer = INSTANCE.currentCmdBuffer;

        vkCmdSetDepthBias(commandBuffer, constant, 0.0f, slope);
    }

    public static void clearAttachments(int attachments) {
        if (INSTANCE.boundRenderPass == null && INSTANCE.recordingCmds && INSTANCE.mainPass != null && TileGpuOpts.isEnabled()) {
            boolean clearColor = (attachments & GL_COLOR_BUFFER_BIT) != 0;
            boolean clearDepth = (attachments & GL_DEPTH_BUFFER_BIT) != 0;
            if (INSTANCE.mainPass.rebindMainTarget(clearColor, clearDepth)) {
                return;
            }
        }
        clearAttachments(INSTANCE.currentCmdBuffer, attachments);
    }

    public static void clearAttachments(VkCommandBuffer commandBuffer, int attachments) {
        Framebuffer framebuffer = Renderer.getInstance().boundFramebuffer;
        if (framebuffer == null)
            return;

        clearAttachments(commandBuffer, attachments, framebuffer.getWidth(), framebuffer.getHeight());
    }

    public static void clearAttachments(int attachments, int width, int height) {
        clearAttachments(INSTANCE.currentCmdBuffer, attachments, width , height);
    }

    public static void clearAttachments(int attachments, int x, int y, int width, int height) {
        clearAttachments(INSTANCE.currentCmdBuffer, attachments, x, y, width , height);
    }

    public static void clearAttachments(VkCommandBuffer commandBuffer, int attachments, int width, int height) {
        clearAttachments(commandBuffer, attachments, 0, 0, width, height);
    }

    public static void clearAttachments(VkCommandBuffer commandBuffer, int attachments, int x, int y, int width, int height) {
        if (INSTANCE != null && INSTANCE.mainPass != null && (attachments & GL_DEPTH_BUFFER_BIT) != 0) {
            INSTANCE.mainPass.invalidateCleanDepth();
        }
        try (MemoryStack stack = stackPush()) {
            //ClearValues have to be different for each attachment to clear,
            //it seems it uses the same buffer: color and depth values override themselves
            VkClearValue colorValue = VkClearValue.calloc(stack);
            colorValue.color().float32(VRenderSystem.clearColor);

            VkClearValue depthValue = VkClearValue.calloc(stack);
            depthValue.depthStencil().set(VRenderSystem.clearDepthValue, 0); //Use fast depth clears if possible

            int attachmentsCount = attachments == (GL_DEPTH_BUFFER_BIT | GL_COLOR_BUFFER_BIT) ? 2 : 1;
            final VkClearAttachment.Buffer pAttachments = VkClearAttachment.malloc(attachmentsCount, stack);
            switch (attachments) {
                case GL_DEPTH_BUFFER_BIT -> {

                    VkClearAttachment clearDepth = pAttachments.get(0);
                    clearDepth.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT);
                    clearDepth.colorAttachment(0);
                    clearDepth.clearValue(depthValue);
                }
                case GL_COLOR_BUFFER_BIT -> {

                    VkClearAttachment clearColor = pAttachments.get(0);
                    clearColor.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT);
                    clearColor.colorAttachment(0);
                    clearColor.clearValue(colorValue);
                }
                case GL_DEPTH_BUFFER_BIT | GL_COLOR_BUFFER_BIT -> {

                    VkClearAttachment clearColor = pAttachments.get(0);
                    clearColor.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT);
                    clearColor.colorAttachment(0);
                    clearColor.clearValue(colorValue);

                    VkClearAttachment clearDepth = pAttachments.get(1);
                    clearDepth.aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT);
                    clearDepth.colorAttachment(0);
                    clearDepth.clearValue(depthValue);
                }
                default -> throw new RuntimeException("unexpected value");
            }

            //Rect to clear
            VkRect2D renderArea = VkRect2D.malloc(stack);
            renderArea.offset().set(x, y);
            renderArea.extent().set(width, height);

            VkClearRect.Buffer pRect = VkClearRect.malloc(1, stack);
            pRect.rect(renderArea);
            pRect.baseArrayLayer(0);
            pRect.layerCount(1);

            vkCmdClearAttachments(commandBuffer, pAttachments, pRect);
        }
    }

    public static void setInvertedViewport(int x, int y, int width, int height) {
        setViewportState(x, y + height, width, -height);
    }

    public static void resetViewport() {
        Framebuffer framebuffer = INSTANCE.getMainPass().getMainFramebuffer();

        if (framebuffer == null) {
            return;
        }

        int width = framebuffer.getWidth();
        int height = framebuffer.getHeight();

        if (width > 0 && height > 0) {
            setViewportState(0, 0, width, height);
        }
    }

    public static void setViewportState(int x, int y, int width, int height) {
        GlStateManager._viewport(x, y, width, height);
    }

    public static void setViewport(int x, int y, int width, int height) {
        try (MemoryStack stack = stackPush()) {
            setViewport(x, y, width, height, stack);
        }
    }

    public static void setViewport(int x, int y, int width, int height, MemoryStack stack) {
        if (!INSTANCE.recordingCmds)
            return;

        if (INSTANCE.viewportValid && INSTANCE.vpX == x && INSTANCE.vpY == y && INSTANCE.vpW == width && INSTANCE.vpH == height) {
            return;
        }
        INSTANCE.viewportValid = true;
        INSTANCE.vpX = x;
        INSTANCE.vpY = y;
        INSTANCE.vpW = width;
        INSTANCE.vpH = height;

        VkViewport.Buffer viewport = VkViewport.malloc(1, stack);
        viewport.x(x);
        viewport.y(height + y);
        viewport.width(width);
        viewport.height(-height);
        viewport.minDepth(0.0f);
        viewport.maxDepth(1.0f);

        vkCmdSetViewport(INSTANCE.currentCmdBuffer, 0, viewport);
    }

    public static void setScissor(int x, int y, int width, int height) {
        if (!INSTANCE.recordingCmds || INSTANCE.boundFramebuffer == null)
            return;

        Framebuffer framebuffer = INSTANCE.boundFramebuffer;
        int fbW = framebuffer.getWidth();
        int fbH = framebuffer.getHeight();

        long rawX0 = x;
        long rawX1 = (long) x + Math.max(0, width);
        long rawY0 = (long) fbH - ((long) y + Math.max(0, height));
        long rawY1 = (long) fbH - y;

        int vkX = (int) Math.max(0L, Math.min(rawX0, fbW));
        int vkY = (int) Math.max(0L, Math.min(rawY0, fbH));
        int vkW = (int) Math.max(vkX, Math.min(rawX1, fbW)) - vkX;
        int vkH = (int) Math.max(vkY, Math.min(rawY1, fbH)) - vkY;

        if (INSTANCE.scissorValid
                && INSTANCE.vkScissorX == vkX
                && INSTANCE.vkScissorY == vkY
                && INSTANCE.vkScissorW == vkW
                && INSTANCE.vkScissorH == vkH) {
            return;
        }
        INSTANCE.scissorValid = true;
        INSTANCE.vkScissorX = vkX;
        INSTANCE.vkScissorY = vkY;
        INSTANCE.vkScissorW = vkW;
        INSTANCE.vkScissorH = vkH;

        try (MemoryStack stack = stackPush()) {
            VkRect2D.Buffer scissor = VkRect2D.malloc(1, stack);
            scissor.offset().set(vkX, vkY);
            scissor.extent().set(vkW, vkH);

            vkCmdSetScissor(INSTANCE.currentCmdBuffer, 0, scissor);
        }
    }

    public static void resetScissor() {
        if (!INSTANCE.recordingCmds || INSTANCE.boundFramebuffer == null)
            return;

        Framebuffer framebuffer = INSTANCE.boundFramebuffer;
        int vkW = framebuffer.getWidth();
        int vkH = framebuffer.getHeight();

        if (INSTANCE.scissorValid
                && INSTANCE.vkScissorX == 0
                && INSTANCE.vkScissorY == 0
                && INSTANCE.vkScissorW == vkW
                && INSTANCE.vkScissorH == vkH) {
            return;
        }
        INSTANCE.scissorValid = true;
        INSTANCE.vkScissorX = 0;
        INSTANCE.vkScissorY = 0;
        INSTANCE.vkScissorW = vkW;
        INSTANCE.vkScissorH = vkH;

        try (MemoryStack stack = stackPush()) {
            VkRect2D.Buffer scissor = VkRect2D.malloc(1, stack);
            scissor.offset().set(0, 0);
            scissor.extent().set(vkW, vkH);
            vkCmdSetScissor(INSTANCE.currentCmdBuffer, 0, scissor);
        }
    }

    public static void pushDebugSection(String s) {
        if (Vulkan.ENABLE_VALIDATION_LAYERS) {
            VkCommandBuffer commandBuffer = INSTANCE.currentCmdBuffer;

            try (MemoryStack stack = stackPush()) {
                VkDebugUtilsLabelEXT markerInfo = VkDebugUtilsLabelEXT.calloc(stack);
                markerInfo.sType(VK_STRUCTURE_TYPE_DEBUG_UTILS_LABEL_EXT);
                ByteBuffer string = stack.UTF8(s);
                markerInfo.pLabelName(string);
                vkCmdBeginDebugUtilsLabelEXT(commandBuffer, markerInfo);
            }
        }
    }

    public static void popDebugSection() {
        if (Vulkan.ENABLE_VALIDATION_LAYERS) {
            VkCommandBuffer commandBuffer = INSTANCE.currentCmdBuffer;

            vkCmdEndDebugUtilsLabelEXT(commandBuffer);
        }
    }

    public static void popPushDebugSection(String s) {
        popDebugSection();
        pushDebugSection(s);
    }

    public static int getFramesNum() {
        return INSTANCE.framesNum;
    }

    public static VkCommandBuffer getCommandBuffer() {
        return INSTANCE.currentCmdBuffer;
    }

    public static boolean isRecording() {
        return INSTANCE.recordingCmds;
    }

    public static void scheduleSwapChainUpdate() {
        swapChainUpdate = true;
    }
}
