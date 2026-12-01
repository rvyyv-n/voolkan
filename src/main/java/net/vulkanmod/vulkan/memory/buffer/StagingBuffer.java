package net.vulkanmod.vulkan.memory.buffer;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * fence-sync chunk and inter-frame transfer uploads and drain pending async semaphores on staging overflow before resetting the buffer;
 * use a compact 16 MB staging buffer default when unified direct-write is active on macOS/Apple Silicon.
 */

import dev.voolkan.compat.MacPerfOpts;
import net.vulkanmod.render.chunk.buffer.UploadManager;
import net.vulkanmod.render.chunk.util.Util;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Synchronization;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.system.libc.LibCString.nmemcpy;
import static org.lwjgl.vulkan.VK10.*;

public class StagingBuffer extends Buffer {
    private static final long DEFAULT_SIZE = 64L * 1024 * 1024;
    private static final long MEDIUM_VRAM_DEFAULT_SIZE = 32L * 1024 * 1024;
    private static final long COMPACT_DEFAULT_SIZE = 16L * 1024 * 1024;
    private static final long LOW_VRAM_THRESHOLD_BYTES = 2560L * 1024 * 1024;    // 2.5 GiB (2 GB class GPUs)
    private static final long MEDIUM_VRAM_THRESHOLD_BYTES = 4608L * 1024 * 1024; // 4.5 GiB (4 GB class GPUs)

    public StagingBuffer() {
        this(defaultSize());
    }

    private static long defaultSize() {
        boolean unifiedDirectWrite = MemoryTypes.unifiedDirectWriteActive && MacPerfOpts.unifiedGpuBuffers();
        return selectDefaultSize(MemoryManager.getEffectiveVramBudgetBytes(), unifiedDirectWrite);
    }

    /**
     * Selects the per-slot staging buffer size from the GPU's effective VRAM budget and
     * unified-memory direct-write state: 16 MB for unified memory or 2 GB class GPUs, 32 MB for
     * 4 GB class GPUs, and 64 MB otherwise.
     */
    public static long selectDefaultSize(long vramBudgetBytes, boolean unifiedDirectWrite) {
        if (unifiedDirectWrite) {
            return COMPACT_DEFAULT_SIZE;
        }
        if (vramBudgetBytes > 0L && vramBudgetBytes <= LOW_VRAM_THRESHOLD_BYTES) {
            return COMPACT_DEFAULT_SIZE;
        }
        if (vramBudgetBytes > 0L && vramBudgetBytes <= MEDIUM_VRAM_THRESHOLD_BYTES) {
            return MEDIUM_VRAM_DEFAULT_SIZE;
        }
        return DEFAULT_SIZE;
    }

    public StagingBuffer(long size) {
        super("Staging buffer", VK_BUFFER_USAGE_TRANSFER_SRC_BIT, MemoryTypes.HOST_MEM);
        this.createBuffer(size);
    }

    public void copyBuffer(int size, ByteBuffer byteBuffer) {
        this.copyBuffer(size, MemoryUtil.memAddress(byteBuffer));
    }

    public void copyBuffer(int size, long scrPtr) {
        if (size > this.bufferSize) {
            throw new IllegalArgumentException("Upload size is greater than staging buffer size.");
        }

        if (size > this.bufferSize - this.usedBytes) {
            submitUploads();
        }

        nmemcpy(this.dataPtr + this.usedBytes, scrPtr, size);

        this.offset = this.usedBytes;
        this.usedBytes += size;
    }

    public void align(int alignment) {
        long alignedOffset = Util.align(usedBytes, alignment);

        if (alignedOffset > this.bufferSize) {
            submitUploads();
            alignedOffset = 0;
        }

        this.usedBytes = alignedOffset;
    }

    private void submitUploads() {
        // Submit and wait all recorded uploads before resetting the buffer
        UploadManager.INSTANCE.syncUploads();
        ImageUploadHelper.INSTANCE.submitCommands(false);
        Renderer renderer = Renderer.getInstance();
        if (Renderer.isRecording()) {
            renderer.flushCmds();
        } else {
            renderer.submitTransferCbSync();
            if (Synchronization.INSTANCE.getWaitSemaphoreCount() > 0) {
                Synchronization.INSTANCE.clearSemaphoresAfterIdle();
            }
        }
        Synchronization.INSTANCE.waitFences();

        this.reset();
    }
}
