/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.screenshot;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.voolkan.compat.MacPerfOpts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.engine.VkGpuTexture;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.framebuffer.SwapChain;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.texture.VulkanImage;
import net.vulkanmod.vulkan.util.ScreenshotUtil;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkBufferMemoryBarrier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageMemoryBarrier;

import java.io.File;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Frame-fenced asynchronous screenshot readback and off-thread PNG encoding/clipboard manager.
 * <p>
 * Synchronization contract:
 * <ul>
 *   <li>All Vulkan and VMA calls run strictly on the main/render thread.</li>
 *   <li>Readback copies are recorded directly into the active frame command buffer (never calling
 *       {@code vkDeviceWaitIdle}, {@code vkQueueWaitIdle}, or {@code Renderer.flushCmds()}) and
 *       tagged with {@link Renderer#nextSubmitSerial()}.</li>
 *   <li>Completion is polled non-blockingly via {@link Renderer#isSubmissionComplete(long)}
 *       ({@code vkGetFenceStatus}) each frame, or drained immediately after {@code Vulkan.waitIdle()}
 *       during swapchain recreation and shutdown.</li>
 *   <li>Once signaled, raw bytes are copied out of the VMA staging buffer on the main thread, the
 *       VMA buffer is destroyed immediately, and BGRA->RGBA swizzle, downscaling, {@link NativeImage}
 *       creation, PNG encoding, and optional {@link NativeClipboard} copy run on a single bounded
 *       daemon worker thread.</li>
 * </ul>
 */
public final class AsyncScreenshotManager {

    /** Caps concurrent GPU staging buffers to protect 2 GB VRAM GPUs (e.g. Radeon R7 350) under F2 spam. */
    private static final int MAX_IN_FLIGHT_GPU = 3;
    private static final int MAX_DEFERRED_CAPTURES = 2;
    private static final int MAX_WORKER_QUEUE = 6;
    private static final int MAX_TOTAL_PENDING = 4;
    private static final int MAX_DEFERRED_EMPTY_RETRIES = 4;
    private static final long SHUTDOWN_AWAIT_SECONDS = 2L;

    private static final List<PendingReadback> IN_FLIGHT = new ArrayList<>(MAX_IN_FLIGHT_GPU);
    private static final ArrayDeque<DeferredCapture> DEFERRED = new ArrayDeque<>(MAX_DEFERRED_CAPTURES);
    private static final AtomicInteger PENDING_WORKER_JOBS = new AtomicInteger(0);
    private static final AtomicBoolean WARNED_NO_TRANSFER_SRC = new AtomicBoolean(false);
    private static final Object FILE_LOCK = new Object();

    private static volatile ThreadPoolExecutor workerExecutor;

    private AsyncScreenshotManager() {
    }

    /**
     * Captures {@code renderTarget} asynchronously and writes the resulting PNG (with optional
     * native OS clipboard copy) on the background screenshot worker thread.
     */
    public static void captureAndSave(RenderTarget renderTarget,
                                      int downscaleFactor,
                                      File gameDirectory,
                                      @Nullable String screenshotName,
                                      Consumer<Component> messageConsumer,
                                      boolean copyToClipboard) {
        validateBasicArgs(renderTarget, downscaleFactor);
        CaptureAction action = CaptureAction.saveToFile(gameDirectory, screenshotName, messageConsumer, copyToClipboard);
        captureInternal(renderTarget, downscaleFactor, action);
    }

    /**
     * Captures {@code renderTarget} asynchronously, builds the {@link NativeImage} off-thread, and
     * delivers it to {@code consumer} on the Minecraft client thread.
     */
    public static void captureToConsumer(RenderTarget renderTarget,
                                         int downscaleFactor,
                                         Consumer<NativeImage> consumer) {
        validateBasicArgs(renderTarget, downscaleFactor);
        CaptureAction action = CaptureAction.deliverImage(consumer);
        captureInternal(renderTarget, downscaleFactor, action);
    }

    /**
     * Submits a pre-built {@link NativeImage} (e.g. from the synchronous fallback path when
     * {@code asyncScreenshots == false}) to be saved to disk and optionally copied to the OS
     * clipboard on the background worker thread.
     */
    public static void submitSaveTask(NativeImage nativeImage,
                                      File gameDirectory,
                                      @Nullable String screenshotName,
                                      Consumer<Component> messageConsumer,
                                      boolean copyToClipboard) {
        ThreadPoolExecutor executor = getOrCreateWorker();
        PENDING_WORKER_JOBS.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    saveNativeImage(nativeImage, gameDirectory, screenshotName, messageConsumer, copyToClipboard);
                } finally {
                    PENDING_WORKER_JOBS.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            PENDING_WORKER_JOBS.decrementAndGet();
            nativeImage.close();
            Initializer.LOGGER.warn("Screenshot worker queue full; dropping screenshot save task");
        }
    }

    /**
     * Non-blocking per-frame completion poll. Must be called on the main/render thread.
     */
    public static void pollCompleted() {
        if (IN_FLIGHT.isEmpty()) {
            return;
        }
        Renderer renderer = Renderer.getInstance();
        if (renderer == null) {
            return;
        }

        Iterator<PendingReadback> it = IN_FLIGHT.iterator();
        while (it.hasNext()) {
            PendingReadback readback = it.next();
            if (renderer.isSubmissionComplete(readback.submitSerial)) {
                it.remove();
                completeReadbackOnMainThread(readback, true);
            }
        }
    }

    /**
     * Frees any readbacks whose command buffer was abandoned before submission (e.g. after an
     * exception mid-frame) so they can never leak VMA memory or alias a later frame's serial.
     * Must be called on the main/render thread at fresh frame start ({@code recursion <= 1}).
     */
    public static void discardUnsubmitted(long currentSubmitSerial) {
        if (IN_FLIGHT.isEmpty()) {
            return;
        }
        Iterator<PendingReadback> it = IN_FLIGHT.iterator();
        while (it.hasNext()) {
            PendingReadback readback = it.next();
            if (readback.submitSerial > currentSubmitSerial) {
                it.remove();
                destroyStagingBuffer(readback);
                Initializer.LOGGER.debug("Discarded unsubmitted async screenshot readback (serial {})", readback.submitSerial);
            }
        }
    }

    /**
     * Records any F2 / main-target screenshots that arrived between frames (e.g. during post-flip
     * {@code glfwPollEvents()}) into the active frame command buffer right before
     * {@code mainPass.end(currentCmdBuffer)} transitions the swapchain image to {@code PRESENT_SRC_KHR}.
     */
    public static void recordDeferredMainCaptures() {
        if (DEFERRED.isEmpty() || !Renderer.isRecording()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            DEFERRED.clear();
            return;
        }
        RenderTarget mainTarget = mc.getMainRenderTarget();
        if (mainTarget == null) {
            DEFERRED.clear();
            return;
        }

        // First reap any already-finished GPU readbacks to maximize available slots.
        pollCompleted();

        int count = DEFERRED.size();
        for (int i = 0; i < count; i++) {
            if (IN_FLIGHT.size() >= MAX_IN_FLIGHT_GPU) {
                break;
            }
            DeferredCapture deferred = DEFERRED.pollFirst();
            if (deferred == null) {
                break;
            }
            RecordOutcome outcome = tryRecordNow(mainTarget, deferred.downscaleFactor, deferred.action, true);
            if (outcome == RecordOutcome.DEFER_EMPTY_FRAME) {
                if (++deferred.emptyRetries <= MAX_DEFERRED_EMPTY_RETRIES) {
                    DEFERRED.addLast(deferred);
                } else {
                    Initializer.LOGGER.warn("Dropping deferred screenshot after {} empty frames", deferred.emptyRetries);
                }
            } else if (outcome == RecordOutcome.FALLBACK_SYNC) {
                runFallbackSync(mainTarget, deferred.downscaleFactor, deferred.action);
            }
        }
    }

    /**
     * Drains all submitted in-flight readbacks right after {@code Vulkan.waitIdle()} during
     * swapchain recreation, before sync objects / swapchain / MemoryManager are torn down.
     */
    public static void onDeviceIdle() {
        if (IN_FLIGHT.isEmpty()) {
            return;
        }
        Renderer renderer = Renderer.getInstance();
        long submittedUpTo = renderer != null ? renderer.getSubmitSerial() : 0L;

        List<PendingReadback> snapshot = new ArrayList<>(IN_FLIGHT);
        IN_FLIGHT.clear();

        for (PendingReadback readback : snapshot) {
            boolean wasSubmitted = readback.submitSerial <= submittedUpTo;
            completeReadbackOnMainThread(readback, wasSubmitted);
        }
    }

    /**
     * Drains submitted readbacks, frees all remaining VMA staging buffers before
     * {@code vmaDestroyAllocator}, and cleanly shuts down the background worker thread.
     * Called from {@link Renderer#cleanUpResources()} after {@code vkDeviceWaitIdle}.
     */
    public static void shutdown() {
        DEFERRED.clear();

        Renderer renderer = Renderer.getInstance();
        long submittedUpTo = renderer != null ? renderer.getSubmitSerial() : 0L;

        List<PendingReadback> snapshot = new ArrayList<>(IN_FLIGHT);
        IN_FLIGHT.clear();
        for (PendingReadback readback : snapshot) {
            // Only dispatch file-save screenshots on shutdown; discard image-consumer callbacks since client is closing.
            boolean canSave = readback.submitSerial <= submittedUpTo && readback.action.isFileSave();
            completeReadbackOnMainThread(readback, canSave);
        }

        ThreadPoolExecutor executor = workerExecutor;
        workerExecutor = null;
        if (executor != null) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(SHUTDOWN_AWAIT_SECONDS, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                executor.shutdownNow();
            }
        }
    }

    private static void validateBasicArgs(RenderTarget renderTarget, int downscaleFactor) {
        if (renderTarget == null) {
            throw new IllegalArgumentException("RenderTarget must not be null");
        }
        if (downscaleFactor <= 0) {
            throw new IllegalArgumentException("Invalid downscale factor: " + downscaleFactor);
        }
        GpuTexture colorTexture = renderTarget.getColorTexture();
        if (colorTexture == null) {
            throw new IllegalStateException("Tried to capture screenshot of an incomplete framebuffer");
        }
        if (renderTarget.width % downscaleFactor != 0 || renderTarget.height % downscaleFactor != 0) {
            throw new IllegalArgumentException("Image size is not divisible by downscale factor");
        }
    }

    private static void captureInternal(RenderTarget renderTarget, int downscaleFactor, CaptureAction action) {
        pollCompleted();

        int totalPending = IN_FLIGHT.size() + DEFERRED.size() + PENDING_WORKER_JOBS.get();
        if (totalPending >= MAX_TOTAL_PENDING) {
            Initializer.LOGGER.warn("Skipping screenshot request: {} screenshots already in flight", totalPending);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isMainTarget = mc != null && renderTarget == mc.getMainRenderTarget();

        if (!Renderer.isRecording()) {
            if (isMainTarget) {
                enqueueDeferred(downscaleFactor, action);
            } else {
                // Non-main offscreen targets captured between frames may be modified or closed before next frame.
                runFallbackSync(renderTarget, downscaleFactor, action);
            }
            return;
        }

        if (IN_FLIGHT.size() >= MAX_IN_FLIGHT_GPU) {
            if (isMainTarget) {
                enqueueDeferred(downscaleFactor, action);
            } else {
                Initializer.LOGGER.warn("Skipping offscreen screenshot: max in-flight GPU readbacks ({}) reached", MAX_IN_FLIGHT_GPU);
            }
            return;
        }

        RecordOutcome outcome = tryRecordNow(renderTarget, downscaleFactor, action, isMainTarget);
        if (outcome == RecordOutcome.DEFER_EMPTY_FRAME) {
            enqueueDeferred(downscaleFactor, action);
        } else if (outcome == RecordOutcome.FALLBACK_SYNC) {
            runFallbackSync(renderTarget, downscaleFactor, action);
        }
    }

    private static void enqueueDeferred(int downscaleFactor, CaptureAction action) {
        if (DEFERRED.size() >= MAX_DEFERRED_CAPTURES) {
            Initializer.LOGGER.warn("Skipping screenshot request: deferred capture queue full");
            return;
        }
        DEFERRED.addLast(new DeferredCapture(downscaleFactor, action));
    }

    private static RecordOutcome tryRecordNow(RenderTarget renderTarget,
                                              int downscaleFactor,
                                              CaptureAction action,
                                              boolean isMainTarget) {
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || !Renderer.isRecording()) {
            return isMainTarget ? RecordOutcome.DEFER_EMPTY_FRAME : RecordOutcome.FALLBACK_SYNC;
        }

        GpuTexture gpuTexture = renderTarget.getColorTexture();
        if (!(gpuTexture instanceof VkGpuTexture vkGpuTexture)) {
            return RecordOutcome.FALLBACK_SYNC;
        }

        VulkanImage srcImage = vkGpuTexture.getVulkanImage();
        if (srcImage == null || srcImage.getId() == VK_NULL_HANDLE) {
            return RecordOutcome.FALLBACK_SYNC;
        }

        SwapChain swapChain = renderer.getSwapChain();
        boolean isSwapChainImage = isSwapChainImage(swapChain, srcImage);
        if (isSwapChainImage) {
            if (!swapChain.isAcquired() || !swapChain.hasImages()) {
                return RecordOutcome.DEFER_EMPTY_FRAME;
            }
            if (!swapChain.supportsTransferSrc()) {
                warnNoTransferSrcOnce();
                return RecordOutcome.FALLBACK_SYNC;
            }
        }

        if ((srcImage.usage & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) == 0) {
            warnNoTransferSrcOnce();
            return RecordOutcome.FALLBACK_SYNC;
        }

        if (!isSupportedColorFormat(srcImage.format) || srcImage.formatSize != 4
                || (srcImage.aspect & VK_IMAGE_ASPECT_COLOR_BIT) == 0) {
            return RecordOutcome.FALLBACK_SYNC;
        }

        int copyW = Math.min(renderTarget.width, srcImage.width);
        int copyH = Math.min(renderTarget.height, srcImage.height);
        if (downscaleFactor > 1) {
            copyW = (copyW / downscaleFactor) * downscaleFactor;
            copyH = (copyH / downscaleFactor) * downscaleFactor;
        }
        if (copyW <= 0 || copyH <= 0) {
            return isMainTarget ? RecordOutcome.DEFER_EMPTY_FRAME : RecordOutcome.FALLBACK_SYNC;
        }

        long byteSizeLong = (long) copyW * (long) copyH * 4L;
        if (byteSizeLong <= 0L || byteSizeLong > Integer.MAX_VALUE) {
            return RecordOutcome.FALLBACK_SYNC;
        }
        int byteSize = (int) byteSizeLong;

        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
        if (commandBuffer == null) {
            return RecordOutcome.FALLBACK_SYNC;
        }

        // End active render pass (dynamic or legacy) and flush any inline image uploads before checking layout.
        renderer.endRenderPass(commandBuffer);
        if (MacPerfOpts.inlineImageUploads()) {
            ImageUploadHelper.INSTANCE.flushInlineTransitions(commandBuffer);
        }

        int prevLayout = srcImage.getLevelLayout(0);
        if (prevLayout == VK_IMAGE_LAYOUT_UNDEFINED) {
            // Never read UNDEFINED pixels or attempt an illegal transition back to VK_IMAGE_LAYOUT_UNDEFINED.
            return isMainTarget ? RecordOutcome.DEFER_EMPTY_FRAME : RecordOutcome.FALLBACK_SYNC;
        }
        if (!isSupportedPrevLayout(prevLayout)) {
            return RecordOutcome.FALLBACK_SYNC;
        }

        long stagingBuffer = VK_NULL_HANDLE;
        long stagingAllocation = VK_NULL_HANDLE;
        long mappedPtr = MemoryUtil.NULL;

        try (MemoryStack stack = stackPush()) {
            LongBuffer pBuffer = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.pointers(VK_NULL_HANDLE);
            VmaAllocationInfo allocInfo = VmaAllocationInfo.calloc(stack);

            MemoryManager.getInstance().createBuffer(
                    byteSizeLong,
                    VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                    VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                    VK_MEMORY_PROPERTY_HOST_CACHED_BIT,
                    true,
                    pBuffer,
                    pAllocation,
                    allocInfo);

            stagingBuffer = pBuffer.get(0);
            stagingAllocation = pAllocation.get(0);
            mappedPtr = allocInfo.pMappedData();

            // 1. Barrier: prevLayout -> VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL (mip 0, layer 0).
            if (prevLayout != VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL) {
                emitImageBarrierToTransferSrc(stack, commandBuffer, srcImage, prevLayout);
                srcImage.setLevelLayout(0, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            }

            // 2. Copy image -> host-visible staging buffer.
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            region.bufferOffset(0L);
            region.bufferRowLength(0);
            region.bufferImageHeight(0);
            region.imageSubresource()
                  .aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
                  .mipLevel(0)
                  .baseArrayLayer(0)
                  .layerCount(1);
            region.imageOffset().set(0, 0, 0);
            region.imageExtent().set(copyW, copyH, 1);

            vkCmdCopyImageToBuffer(
                    commandBuffer,
                    srcImage.getId(),
                    VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    stagingBuffer,
                    region);

            // 3. Barrier: VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL -> prevLayout (restores tracked layout).
            if (prevLayout != VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL) {
                emitImageBarrierFromTransferSrc(stack, commandBuffer, srcImage, prevLayout);
                srcImage.setLevelLayout(0, prevLayout);
            }

            // 4. Buffer memory barrier: TRANSFER_WRITE -> HOST_READ so host read after fence is spec-visible.
            VkBufferMemoryBarrier.Buffer bufBarrier = VkBufferMemoryBarrier.calloc(1, stack);
            bufBarrier.sType(VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER);
            bufBarrier.srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT);
            bufBarrier.dstAccessMask(VK_ACCESS_HOST_READ_BIT);
            bufBarrier.srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
            bufBarrier.dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
            bufBarrier.buffer(stagingBuffer);
            bufBarrier.offset(0L);
            bufBarrier.size(VK_WHOLE_SIZE);

            vkCmdPipelineBarrier(
                    commandBuffer,
                    VK_PIPELINE_STAGE_TRANSFER_BIT,
                    VK_PIPELINE_STAGE_HOST_BIT,
                    0,
                    null,
                    bufBarrier,
                    null);
        } catch (Throwable t) {
            if (stagingBuffer != VK_NULL_HANDLE && stagingAllocation != VK_NULL_HANDLE) {
                long allocator = Vulkan.getAllocator();
                if (allocator != 0L) {
                    Vma.vmaDestroyBuffer(allocator, stagingBuffer, stagingAllocation);
                }
            }
            Initializer.LOGGER.warn("Failed to record async screenshot readback; falling back to sync path", t);
            return RecordOutcome.FALLBACK_SYNC;
        }

        boolean isBgra = isBgraFormat(srcImage.format);
        long submitSerial = renderer.nextSubmitSerial();
        IN_FLIGHT.add(new PendingReadback(
                stagingBuffer,
                stagingAllocation,
                mappedPtr,
                byteSize,
                copyW,
                copyH,
                downscaleFactor,
                isBgra,
                submitSerial,
                action));
        return RecordOutcome.RECORDED;
    }

    private static void completeReadbackOnMainThread(PendingReadback readback, boolean dispatchToWorker) {
        byte[] rawBytes = null;
        try {
            if (dispatchToWorker) {
                long allocator = Vulkan.getAllocator();
                if (allocator != 0L && readback.allocation != VK_NULL_HANDLE) {
                    Vma.vmaInvalidateAllocation(allocator, readback.allocation, 0L, VK_WHOLE_SIZE);
                    rawBytes = copyFromStaging(allocator, readback);
                }
            }
        } catch (Throwable t) {
            Initializer.LOGGER.warn("Failed to read back async screenshot staging buffer", t);
            rawBytes = null;
        } finally {
            destroyStagingBuffer(readback);
        }

        if (rawBytes == null) {
            return;
        }

        final byte[] capturedBytes = rawBytes;
        ThreadPoolExecutor executor = getOrCreateWorker();
        PENDING_WORKER_JOBS.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    processCapturedBytes(capturedBytes, readback.width, readback.height,
                            readback.downscaleFactor, readback.isBgra, readback.action);
                } finally {
                    PENDING_WORKER_JOBS.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            PENDING_WORKER_JOBS.decrementAndGet();
            Initializer.LOGGER.warn("Screenshot worker rejected completed readback (shutting down or overloaded)");
        }
    }

    private static byte[] copyFromStaging(long allocator, PendingReadback readback) {
        byte[] rawBytes = new byte[readback.byteSize];
        if (readback.mappedPtr != MemoryUtil.NULL) {
            MemoryUtil.memByteBuffer(readback.mappedPtr, readback.byteSize).get(rawBytes);
            return rawBytes;
        }

        // Defensive fallback if persistent mapping was unavailable.
        try (MemoryStack stack = stackPush()) {
            PointerBuffer pData = stack.mallocPointer(1);
            int res = Vma.vmaMapMemory(allocator, readback.allocation, pData);
            if (res != VK_SUCCESS) {
                Initializer.LOGGER.warn("vmaMapMemory failed for screenshot readback: {}", res);
                return null;
            }
            try {
                MemoryUtil.memByteBuffer(pData.get(0), readback.byteSize).get(rawBytes);
            } finally {
                Vma.vmaUnmapMemory(allocator, readback.allocation);
            }
        }
        return rawBytes;
    }

    private static void destroyStagingBuffer(PendingReadback readback) {
        if (readback.buffer == VK_NULL_HANDLE || readback.allocation == VK_NULL_HANDLE) {
            return;
        }
        long allocator = Vulkan.getAllocator();
        if (allocator != 0L) {
            Vma.vmaDestroyBuffer(allocator, readback.buffer, readback.allocation);
        }
        readback.buffer = VK_NULL_HANDLE;
        readback.allocation = VK_NULL_HANDLE;
        readback.mappedPtr = MemoryUtil.NULL;
    }

    private static void processCapturedBytes(byte[] rawBytes,
                                             int width,
                                             int height,
                                             int downscaleFactor,
                                             boolean isBgra,
                                             CaptureAction action) {
        NativeImage nativeImage = buildNativeImage(rawBytes, width, height, downscaleFactor, isBgra);
        if (action.isFileSave()) {
            saveNativeImage(nativeImage, action.gameDirectory, action.screenshotName,
                    action.messageConsumer, action.copyToClipboard);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isRunning()) {
            nativeImage.close();
            return;
        }

        try {
            mc.execute(() -> {
                try {
                    action.imageConsumer.accept(nativeImage);
                } catch (Throwable t) {
                    Initializer.LOGGER.warn("Screenshot consumer threw an exception", t);
                }
            });
        } catch (Throwable t) {
            nativeImage.close();
            Initializer.LOGGER.warn("Failed to deliver screenshot NativeImage to client thread", t);
        }
    }

    /**
     * Converts raw top-down 4-byte GPU pixels into a {@link NativeImage} (RGBA, opaque alpha).
     * VulkanMod renders with an inverted viewport so row 0 is already the top of the screen
     * (no Y-flip needed, matching {@link ScreenshotUtil}).
     */
    private static NativeImage buildNativeImage(byte[] rawBytes,
                                                int width,
                                                int height,
                                                int downscaleFactor,
                                                boolean isBgra) {
        int outW = width / downscaleFactor;
        int outH = height / downscaleFactor;
        NativeImage nativeImage = new NativeImage(outW, outH, false);
        long dstPtr = nativeImage.getPointer();

        if (downscaleFactor == 1) {
            int pixelCount = width * height;
            if (isBgra) {
                for (int i = 0; i < pixelCount; i++) {
                    int off = i << 2;
                    int b = rawBytes[off] & 0xFF;
                    int g = rawBytes[off + 1] & 0xFF;
                    int r = rawBytes[off + 2] & 0xFF;
                    // NativeImage Format.RGBA memory layout is [R, G, B, A] -> little-endian ABGR int.
                    int abgr = 0xFF000000 | (b << 16) | (g << 8) | r;
                    MemoryUtil.memPutInt(dstPtr + (long) off, abgr);
                }
            } else {
                for (int i = 0; i < pixelCount; i++) {
                    int off = i << 2;
                    int r = rawBytes[off] & 0xFF;
                    int g = rawBytes[off + 1] & 0xFF;
                    int b = rawBytes[off + 2] & 0xFF;
                    int abgr = 0xFF000000 | (b << 16) | (g << 8) | r;
                    MemoryUtil.memPutInt(dstPtr + (long) off, abgr);
                }
            }
            return nativeImage;
        }

        int blockPixels = downscaleFactor * downscaleFactor;
        for (int oy = 0; oy < outH; oy++) {
            int srcBaseY = oy * downscaleFactor;
            for (int ox = 0; ox < outW; ox++) {
                int srcBaseX = ox * downscaleFactor;
                int rSum = 0;
                int gSum = 0;
                int bSum = 0;
                for (int dy = 0; dy < downscaleFactor; dy++) {
                    int rowOff = (srcBaseY + dy) * width;
                    for (int dx = 0; dx < downscaleFactor; dx++) {
                        int off = (rowOff + srcBaseX + dx) << 2;
                        if (isBgra) {
                            bSum += rawBytes[off] & 0xFF;
                            gSum += rawBytes[off + 1] & 0xFF;
                            rSum += rawBytes[off + 2] & 0xFF;
                        } else {
                            rSum += rawBytes[off] & 0xFF;
                            gSum += rawBytes[off + 1] & 0xFF;
                            bSum += rawBytes[off + 2] & 0xFF;
                        }
                    }
                }
                int abgr = 0xFF000000
                        | ((bSum / blockPixels) << 16)
                        | ((gSum / blockPixels) << 8)
                        | (rSum / blockPixels);
                nativeImage.setPixelABGR(ox, oy, abgr);
            }
        }
        return nativeImage;
    }

    private static void saveNativeImage(NativeImage nativeImage,
                                        File gameDirectory,
                                        @Nullable String screenshotName,
                                        Consumer<Component> messageConsumer,
                                        boolean copyToClipboard) {
        try (NativeImage image = nativeImage) {
            File targetFile = resolveTargetFile(gameDirectory, screenshotName);
            image.writeToFile(targetFile);

            boolean copied = false;
            if (copyToClipboard) {
                copied = NativeClipboard.copyImage(image, targetFile);
            }

            Component fileComponent = Component.literal(targetFile.getName())
                    .withStyle(ChatFormatting.UNDERLINE)
                    .withStyle(style -> style.withClickEvent(new ClickEvent.OpenFile(targetFile.getAbsoluteFile())));
            String messageKey = copied ? "voolkan.screenshot.copied" : "screenshot.success";
            messageConsumer.accept(Component.translatable(messageKey, fileComponent));
        } catch (Exception e) {
            Initializer.LOGGER.warn("Couldn't save screenshot", e);
            messageConsumer.accept(Component.translatable("screenshot.failure", e.getMessage()));
        }
    }

    private static File resolveTargetFile(File gameDirectory, @Nullable String screenshotName) {
        synchronized (FILE_LOCK) {
            File screenshotsDir = new File(gameDirectory, Screenshot.SCREENSHOT_DIR);
            screenshotsDir.mkdirs();
            if (screenshotName != null) {
                return new File(screenshotsDir, screenshotName);
            }
            String timestamp = Util.getFilenameFormattedDateTime();
            for (int index = 1; ; index++) {
                File candidate = new File(screenshotsDir, timestamp + (index == 1 ? "" : "_" + index) + ".png");
                if (!candidate.exists()) {
                    return candidate;
                }
            }
        }
    }

    private static void runFallbackSync(RenderTarget renderTarget, int downscaleFactor, CaptureAction action) {
        if (action.isFileSave()) {
            ScreenshotUtil.takeScreenshotSync(renderTarget, downscaleFactor, nativeImage ->
                    submitSaveTask(nativeImage, action.gameDirectory, action.screenshotName,
                            action.messageConsumer, action.copyToClipboard));
        } else {
            ScreenshotUtil.takeScreenshotSync(renderTarget, downscaleFactor, action.imageConsumer);
        }
    }

    private static void emitImageBarrierToTransferSrc(MemoryStack stack,
                                                      VkCommandBuffer commandBuffer,
                                                      VulkanImage image,
                                                      int oldLayout) {
        int srcStage;
        int srcAccess;
        switch (oldLayout) {
            case VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL -> {
                srcStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
                srcAccess = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
            }
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL -> {
                srcStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
                srcAccess = VK_ACCESS_TRANSFER_WRITE_BIT;
            }
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL -> {
                srcStage = VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
                srcAccess = 0;
            }
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR -> {
                srcStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
                srcAccess = 0;
            }
            case VK_IMAGE_LAYOUT_GENERAL -> {
                srcStage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
                srcAccess = VK_ACCESS_MEMORY_WRITE_BIT;
            }
            default -> throw new IllegalStateException("Unsupported screenshot source image layout: " + oldLayout);
        }

        VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack);
        barrier.sType(VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER);
        barrier.oldLayout(oldLayout);
        barrier.newLayout(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        barrier.srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
        barrier.dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
        barrier.image(image.getId());
        barrier.subresourceRange()
               .aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
               .baseMipLevel(0)
               .levelCount(1)
               .baseArrayLayer(0)
               .layerCount(1);
        barrier.srcAccessMask(srcAccess);
        barrier.dstAccessMask(VK_ACCESS_TRANSFER_READ_BIT);

        vkCmdPipelineBarrier(
                commandBuffer,
                srcStage,
                VK_PIPELINE_STAGE_TRANSFER_BIT,
                0,
                null,
                null,
                barrier);
    }

    private static void emitImageBarrierFromTransferSrc(MemoryStack stack,
                                                        VkCommandBuffer commandBuffer,
                                                        VulkanImage image,
                                                        int targetLayout) {
        int dstStage;
        int dstAccess;
        switch (targetLayout) {
            case VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL -> {
                dstStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
                dstAccess = VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
            }
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL -> {
                dstStage = VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
                dstAccess = VK_ACCESS_SHADER_READ_BIT;
            }
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL -> {
                dstStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
                dstAccess = VK_ACCESS_TRANSFER_WRITE_BIT;
            }
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR -> {
                dstStage = VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT;
                dstAccess = 0;
            }
            case VK_IMAGE_LAYOUT_GENERAL -> {
                dstStage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
                dstAccess = VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT;
            }
            default -> throw new IllegalStateException("Unsupported screenshot restore image layout: " + targetLayout);
        }

        VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack);
        barrier.sType(VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER);
        barrier.oldLayout(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        barrier.newLayout(targetLayout);
        barrier.srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
        barrier.dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED);
        barrier.image(image.getId());
        barrier.subresourceRange()
               .aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
               .baseMipLevel(0)
               .levelCount(1)
               .baseArrayLayer(0)
               .layerCount(1);
        barrier.srcAccessMask(VK_ACCESS_TRANSFER_READ_BIT);
        barrier.dstAccessMask(dstAccess);

        vkCmdPipelineBarrier(
                commandBuffer,
                VK_PIPELINE_STAGE_TRANSFER_BIT,
                dstStage,
                0,
                null,
                null,
                barrier);
    }

    private static boolean isSwapChainImage(@Nullable SwapChain swapChain, VulkanImage image) {
        if (swapChain == null || swapChain.getImages() == null) {
            return false;
        }
        long id = image.getId();
        for (VulkanImage scImg : swapChain.getImages()) {
            if (scImg == image || scImg.getId() == id) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSupportedPrevLayout(int layout) {
        return layout == VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_PRESENT_SRC_KHR
                || layout == VK_IMAGE_LAYOUT_GENERAL;
    }

    public static boolean isSupportedColorFormat(int vkFormat) {
        return vkFormat == VK_FORMAT_R8G8B8A8_UNORM
                || vkFormat == VK_FORMAT_R8G8B8A8_SRGB
                || vkFormat == VK_FORMAT_B8G8R8A8_UNORM
                || vkFormat == VK_FORMAT_B8G8R8A8_SRGB;
    }

    public static boolean isBgraFormat(int vkFormat) {
        return vkFormat == VK_FORMAT_B8G8R8A8_UNORM || vkFormat == VK_FORMAT_B8G8R8A8_SRGB;
    }

    private static void warnNoTransferSrcOnce() {
        if (WARNED_NO_TRANSFER_SRC.compareAndSet(false, true)) {
            Initializer.LOGGER.warn("Screenshot source image does not support VK_IMAGE_USAGE_TRANSFER_SRC_BIT; using fallback path");
        }
    }

    private static ThreadPoolExecutor getOrCreateWorker() {
        ThreadPoolExecutor executor = workerExecutor;
        if (executor != null && !executor.isShutdown()) {
            return executor;
        }
        synchronized (AsyncScreenshotManager.class) {
            executor = workerExecutor;
            if (executor == null || executor.isShutdown()) {
                executor = new ThreadPoolExecutor(
                        1,
                        1,
                        30L,
                        TimeUnit.SECONDS,
                        new ArrayBlockingQueue<>(MAX_WORKER_QUEUE),
                        runnable -> {
                            Thread t = new Thread(runnable, "voolkan-screenshot-worker");
                            t.setDaemon(true);
                            return t;
                        },
                        new ThreadPoolExecutor.AbortPolicy());
                executor.allowCoreThreadTimeOut(true);
                workerExecutor = executor;
            }
            return executor;
        }
    }

    private enum RecordOutcome {
        RECORDED,
        DEFER_EMPTY_FRAME,
        FALLBACK_SYNC
    }

    private static final class PendingReadback {
        long buffer;
        long allocation;
        long mappedPtr;
        final int byteSize;
        final int width;
        final int height;
        final int downscaleFactor;
        final boolean isBgra;
        final long submitSerial;
        final CaptureAction action;

        PendingReadback(long buffer,
                        long allocation,
                        long mappedPtr,
                        int byteSize,
                        int width,
                        int height,
                        int downscaleFactor,
                        boolean isBgra,
                        long submitSerial,
                        CaptureAction action) {
            this.buffer = buffer;
            this.allocation = allocation;
            this.mappedPtr = mappedPtr;
            this.byteSize = byteSize;
            this.width = width;
            this.height = height;
            this.downscaleFactor = downscaleFactor;
            this.isBgra = isBgra;
            this.submitSerial = submitSerial;
            this.action = action;
        }
    }

    private static final class DeferredCapture {
        final int downscaleFactor;
        final CaptureAction action;
        int emptyRetries = 0;

        DeferredCapture(int downscaleFactor, CaptureAction action) {
            this.downscaleFactor = downscaleFactor;
            this.action = action;
        }
    }

    private static final class CaptureAction {
        final @Nullable File gameDirectory;
        final @Nullable String screenshotName;
        final @Nullable Consumer<Component> messageConsumer;
        final boolean copyToClipboard;
        final @Nullable Consumer<NativeImage> imageConsumer;

        private CaptureAction(@Nullable File gameDirectory,
                              @Nullable String screenshotName,
                              @Nullable Consumer<Component> messageConsumer,
                              boolean copyToClipboard,
                              @Nullable Consumer<NativeImage> imageConsumer) {
            this.gameDirectory = gameDirectory;
            this.screenshotName = screenshotName;
            this.messageConsumer = messageConsumer;
            this.copyToClipboard = copyToClipboard;
            this.imageConsumer = imageConsumer;
        }

        static CaptureAction saveToFile(File gameDirectory,
                                        @Nullable String screenshotName,
                                        Consumer<Component> messageConsumer,
                                        boolean copyToClipboard) {
            return new CaptureAction(gameDirectory, screenshotName, messageConsumer, copyToClipboard, null);
        }

        static CaptureAction deliverImage(Consumer<NativeImage> imageConsumer) {
            return new CaptureAction(null, null, null, false, imageConsumer);
        }

        boolean isFileSave() {
            return this.imageConsumer == null;
        }
    }
}
