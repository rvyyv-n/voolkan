package net.vulkanmod.vulkan.memory;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * format VMA heap budget lines for the F3 debug screen and compact Mini-HUD VRAM/UMA line.
 */

import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.buffer.AreaBuffer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.queue.Queue;
import net.vulkanmod.vulkan.shader.DescriptorSets;
import net.vulkanmod.vulkan.texture.VulkanImage;
import net.vulkanmod.vulkan.util.Pair;
import net.vulkanmod.vulkan.util.VkResult;
import org.apache.commons.lang3.Validate;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.util.vma.VmaBudget;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkImageCreateInfo;

import java.nio.LongBuffer;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.vma.Vma.*;
import static org.lwjgl.vulkan.VK10.*;

public class MemoryManager {
    private static final boolean DEBUG = false;
    public static final long BYTES_IN_MB = 1024 * 1024;

    private static MemoryManager INSTANCE;
    private static final long ALLOCATOR = Vulkan.getAllocator();

    private static final Long2ReferenceOpenHashMap<Buffer> buffers = new Long2ReferenceOpenHashMap<>();
    private static final Long2ReferenceOpenHashMap<VulkanImage> images = new Long2ReferenceOpenHashMap<>();

    static int Frames;

    private static long deviceMemory = 0;
    private static long nativeMemory = 0;

    private int currentFrame = 0;
    private int vmaFrameIndex = 0;
    private boolean frameActive = false;

    private final ObjectArrayList<Buffer.BufferInfo>[] freeableBuffers = new ObjectArrayList[Frames];
    private final ObjectArrayList<VulkanImage>[] freeableImages = new ObjectArrayList[Frames];
    private final ObjectArrayList<Buffer.BufferInfo> interFrameFreeableBuffers = new ObjectArrayList<>();
    private final ObjectArrayList<VulkanImage> interFrameFreeableImages = new ObjectArrayList<>();

    private final ObjectArrayList<Runnable>[] frameOps = new ObjectArrayList[Frames];
    private final ObjectArrayList<Pair<AreaBuffer, Integer>>[] segmentsToFree = new ObjectArrayList[Frames];

    //debug
    private ObjectArrayList<StackTraceElement[]>[] stackTraces;

    public static MemoryManager getInstance() {
        return INSTANCE;
    }

    public static void createInstance(int frames) {
        Frames = frames;

        INSTANCE = new MemoryManager();
    }

    MemoryManager() {
        for (int i = 0; i < Frames; ++i) {
            this.freeableBuffers[i] = new ObjectArrayList<>();
            this.freeableImages[i] = new ObjectArrayList<>();

            this.frameOps[i] = new ObjectArrayList<>();
            this.segmentsToFree[i] = new ObjectArrayList<>();
        }

        if (DEBUG) {
            this.stackTraces = new ObjectArrayList[Frames];
            for (int i = 0; i < Frames; ++i) {
                this.stackTraces[i] = new ObjectArrayList<>();
            }
        }
    }

    public synchronized void initFrame(int frame) {
        this.setCurrentFrame(frame);
        vmaSetCurrentFrameIndex(ALLOCATOR, this.vmaFrameIndex++);
        this.freeBuffers(frame);
        this.freeImages(frame);
        this.doFrameOps(frame);
        this.freeSegments(frame);
        if (!this.interFrameFreeableBuffers.isEmpty()) {
            // Attach buffers freed between frames (e.g. inter-frame one-shot staging buffers whose
            // upload was just submitted) to this frame slot so they are destroyed only after this
            // frame's fence completes.
            this.freeableBuffers[frame].addAll(this.interFrameFreeableBuffers);
            this.interFrameFreeableBuffers.clear();
        }
        if (!this.interFrameFreeableImages.isEmpty()) {
            this.freeableImages[frame].addAll(this.interFrameFreeableImages);
            this.interFrameFreeableImages.clear();
        }
        this.frameActive = true;
    }

    public synchronized void onFrameSubmitted() {
        this.frameActive = false;
    }

    public void setCurrentFrame(int frame) {
        Validate.isTrue(frame < Frames, "Out of bounds frame index");
        this.currentFrame = frame;
    }

    public synchronized void freeAllBuffers() {
        for (int frame = 0; frame < Frames; ++frame) {
            this.freeBuffers(frame);
            this.freeImages(frame);
            this.doFrameOps(frame);
            this.freeSegments(frame);
        }
        for (Buffer.BufferInfo bufferInfo : this.interFrameFreeableBuffers) {
            freeBuffer(bufferInfo);
        }
        this.interFrameFreeableBuffers.clear();
        for (VulkanImage image : this.interFrameFreeableImages) {
            image.doFree();
        }
        this.interFrameFreeableImages.clear();
        this.frameActive = false;

//        buffers.values().forEach(buffer -> freeBuffer(buffer.getId(), buffer.getAllocation()));
//        images.values().forEach(image -> image.doFree(this));
    }

    public void createBuffer(long size, int usage, int properties, LongBuffer pBuffer, PointerBuffer pBufferMemory) {
        createBuffer(size, usage, properties, 0, false, pBuffer, pBufferMemory, null);
    }

    public void createBuffer(long size, int usage, int requiredFlags, int preferredFlags, boolean mapped,
                             LongBuffer pBuffer, PointerBuffer pBufferMemory, VmaAllocationInfo pAllocationInfo) {
        try (MemoryStack stack = stackPush()) {

            VkBufferCreateInfo bufferInfo = VkBufferCreateInfo.calloc(stack);
            bufferInfo.sType(VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO);
            bufferInfo.size(size);
            bufferInfo.usage(usage);

            Queue.QueueFamilyIndices qf = Queue.getQueueFamilies();
            if (qf.graphicsFamily != qf.transferFamily) {
                bufferInfo.sharingMode(VK_SHARING_MODE_CONCURRENT);
                bufferInfo.pQueueFamilyIndices(stack.ints(qf.graphicsFamily, qf.transferFamily));
            } else {
                bufferInfo.sharingMode(VK_SHARING_MODE_EXCLUSIVE);
            }

            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
            if (!mapped && requiredFlags == 0 && preferredFlags == VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) {
                allocationInfo.usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
            }
            allocationInfo.requiredFlags(requiredFlags);
            if (preferredFlags != 0) {
                allocationInfo.preferredFlags(preferredFlags);
            }
            if (mapped) {
                allocationInfo.flags(VMA_ALLOCATION_CREATE_MAPPED_BIT);
            }

            int result = vmaCreateBuffer(ALLOCATOR, bufferInfo, allocationInfo, pBuffer, pBufferMemory, pAllocationInfo);
            if (result != VK_SUCCESS) {
                Initializer.LOGGER.info(String.format("Failed to create buffer with size: %.3f MB", ((float) size / BYTES_IN_MB)));
                Initializer.LOGGER.info(String.format("Tracked Device Memory used: %d/%d MB", getAllocatedDeviceMemoryMB(), getDeviceMemoryMB()));
                Initializer.LOGGER.info(getHeapStats());

                throw new RuntimeException("Failed to create buffer: %s".formatted(VkResult.decode(result)));
            }

        }
    }

    public synchronized void createBuffer(Buffer buffer, long size, int usage, int properties) {
        createBuffer(buffer, size, usage, properties, 0, buffer.type.mappable());
    }

    public synchronized void createBuffer(Buffer buffer, long size, int usage, int requiredFlags, int preferredFlags, boolean mapped) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer pBuffer = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.pointers(VK_NULL_HANDLE);
            VmaAllocationInfo vmaAllocInfo = mapped ? VmaAllocationInfo.calloc(stack) : null;

            this.createBuffer(size, usage, requiredFlags, preferredFlags, mapped, pBuffer, pAllocation, vmaAllocInfo);

            buffer.setId(pBuffer.get(0));
            buffer.setAllocation(pAllocation.get(0));
            buffer.setBufferSize(size);
            if (mapped && vmaAllocInfo != null) {
                buffer.setDataPtr(vmaAllocInfo.pMappedData());
            }

            if (buffer.type.getType() == MemoryType.Type.DEVICE_LOCAL) {
                deviceMemory += size;
            }
            else {
                nativeMemory += size;
            }

            buffers.putIfAbsent(buffer.getId(), buffer);
        }
    }

    public void createImage(int width, int height, int arrayLayers, int mipLevels,
                            int format, int tiling, int usage, int flags,
                            int memProperties,
                            LongBuffer pTextureImage, PointerBuffer pTextureImageMemory) {
        try (MemoryStack stack = stackPush()) {
            VkImageCreateInfo imageInfo = VkImageCreateInfo.calloc(stack);
            imageInfo.sType(VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO);
            imageInfo.imageType(VK_IMAGE_TYPE_2D);
            imageInfo.extent().width(width);
            imageInfo.extent().height(height);
            imageInfo.extent().depth(1);
            imageInfo.mipLevels(mipLevels);
            imageInfo.arrayLayers(arrayLayers);
            imageInfo.format(format);
            imageInfo.tiling(tiling);
            imageInfo.initialLayout(VK_IMAGE_LAYOUT_UNDEFINED);
            imageInfo.usage(usage);
            imageInfo.samples(VK_SAMPLE_COUNT_1_BIT);
            imageInfo.flags(flags);
//            imageInfo.sharingMode(VK_SHARING_MODE_CONCURRENT);
            imageInfo.pQueueFamilyIndices(
                    stack.ints(Queue.getQueueFamilies().graphicsFamily, Queue.getQueueFamilies().computeFamily));

            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
            if (memProperties == VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) {
                allocationInfo.usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
                allocationInfo.preferredFlags(VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
            } else {
                allocationInfo.requiredFlags(memProperties);
            }

            int result = vmaCreateImage(ALLOCATOR, imageInfo, allocationInfo, pTextureImage, pTextureImageMemory, null);
            if (result != VK_SUCCESS) {
                Initializer.LOGGER.info(String.format("Failed to create image with size: %dx%d", width, height));

                throw new RuntimeException("Failed to create image: %s".formatted(VkResult.decode(result)));
            }

        }
    }

    public static void addImage(VulkanImage image) {
        images.putIfAbsent(image.getId(), image);

        deviceMemory += image.size;
    }

    public static void MapAndCopy(long allocation, Consumer<PointerBuffer> consumer) {
        try (MemoryStack stack = stackPush()) {
            PointerBuffer data = stack.mallocPointer(1);

            vmaMapMemory(ALLOCATOR, allocation, data);
            consumer.accept(data);
            vmaUnmapMemory(ALLOCATOR, allocation);
        }
    }

    public long map(long allocation) {
        try (MemoryStack stack = stackPush()) {
            PointerBuffer data = stack.mallocPointer(1);
            int result = vmaMapMemory(ALLOCATOR, allocation, data);
            if (result != VK_SUCCESS) {
                throw new RuntimeException("Failed to map memory: %s".formatted(VkResult.decode(result)));
            }
            return data.get(0);
        }
    }

    public static void freeBuffer(long buffer, long allocation) {
        vmaDestroyBuffer(ALLOCATOR, buffer, allocation);

        buffers.remove(buffer);
        DescriptorSets.bumpResourceEpoch();
    }

    private static void freeBuffer(Buffer.BufferInfo bufferInfo) {
        vmaDestroyBuffer(ALLOCATOR, bufferInfo.id(), bufferInfo.allocation());

        if (bufferInfo.type() == MemoryType.Type.DEVICE_LOCAL) {
            deviceMemory -= bufferInfo.bufferSize();
        }
        else {
            nativeMemory -= bufferInfo.bufferSize();
        }

        buffers.remove(bufferInfo.id());
        DescriptorSets.bumpResourceEpoch();
    }

    public static void freeImage(long imageId, long allocation) {
        vmaDestroyImage(ALLOCATOR, imageId, allocation);

        VulkanImage image = images.remove(imageId);
        deviceMemory -= image.size;
        DescriptorSets.bumpResourceEpoch();
    }

    public synchronized void addToFreeable(Buffer buffer) {
        Buffer.BufferInfo bufferInfo = buffer.getBufferInfo();

        checkBuffer(bufferInfo);

        if (this.frameActive) {
            freeableBuffers[currentFrame].add(bufferInfo);
        } else {
            interFrameFreeableBuffers.add(bufferInfo);
        }

        if (DEBUG)
            stackTraces[currentFrame].add(new Throwable().getStackTrace());
    }

    public synchronized void addToFreeable(VulkanImage image) {
        if (this.frameActive) {
            freeableImages[currentFrame].add(image);
        } else {
            interFrameFreeableImages.add(image);
        }
    }

    public synchronized void addFrameOp(Runnable runnable) {
        this.frameOps[currentFrame].add(runnable);
    }

    public void doFrameOps(int frame) {
        for (Runnable runnable : this.frameOps[frame]) {
            runnable.run();
        }

        this.frameOps[frame].clear();
    }

    private void freeBuffers(int frame) {
        List<Buffer.BufferInfo> bufferList = freeableBuffers[frame];
        for (Buffer.BufferInfo bufferInfo : bufferList) {

            freeBuffer(bufferInfo);
        }

        bufferList.clear();

        if (DEBUG)
            stackTraces[frame].clear();
    }

    private void freeImages(int frame) {
        List<VulkanImage> bufferList = freeableImages[frame];
        for (VulkanImage image : bufferList) {

            image.doFree();
        }

        bufferList.clear();
    }

    private void checkBuffer(Buffer.BufferInfo bufferInfo) {
        if (buffers.get(bufferInfo.id()) == null) {
            throw new RuntimeException("trying to free not present buffer");
        }
    }

    private void freeSegments(int frame) {
        var list = this.segmentsToFree[frame];
        for (var pair : list) {
            pair.first.setSegmentFree(pair.second);
        }

        list.clear();
    }

    public void addToFreeSegment(AreaBuffer areaBuffer, int offset) {
        this.segmentsToFree[this.currentFrame].add(new Pair<>(areaBuffer, offset));
    }

    public int getNativeMemoryMB() {
        return bytesInMb(nativeMemory);
    }

    public int getAllocatedDeviceMemoryMB() {
        return bytesInMb(deviceMemory);
    }

    public int getDeviceMemoryMB() {
        return bytesInMb(MemoryTypes.GPU_MEM.vkMemoryHeap.size());
    }

    /**
     * Returns the GPU heap's effective VRAM budget in bytes (minimum of heap size and VMA budget
     * when available), or {@code 0L} if memory properties have not been initialized yet.
     */
    public static long getEffectiveVramBudgetBytes() {
        if (MemoryTypes.GPU_MEM == null || DeviceManager.memoryProperties == null) {
            return 0L;
        }
        long heapSize = MemoryTypes.GPU_MEM.vkMemoryHeap.size();
        long allocator = Vulkan.getAllocator();
        if (allocator == 0L) {
            return heapSize;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int heapCount = DeviceManager.memoryProperties.memoryHeapCount();
            int gpuHeapIdx = MemoryTypes.GPU_MEM.vkMemoryType.heapIndex();
            if (gpuHeapIdx < 0 || gpuHeapIdx >= heapCount) {
                return heapSize;
            }
            VmaBudget.Buffer vmaBudgets = VmaBudget.calloc(heapCount, stack);
            vmaGetHeapBudgets(allocator, vmaBudgets);
            long budget = vmaBudgets.get(gpuHeapIdx).budget();
            return budget > 0L ? Math.min(heapSize, budget) : heapSize;
        }
    }

    int bytesInMb(long bytes) {
        return (int) (bytes / BYTES_IN_MB);
    }

    public String getHeapStats() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VmaBudget.Buffer vmaBudgets = VmaBudget.calloc(DeviceManager.memoryProperties.memoryHeapCount(), stack);

            vmaGetHeapBudgets(ALLOCATOR, vmaBudgets);

            VmaBudget vmaBudget = vmaBudgets.get(MemoryTypes.GPU_MEM.vkMemoryType.heapIndex());
            long usage = vmaBudget.usage();
            long budget = vmaBudget.budget();

            return String.format("Device Memory Heap Usage: %d/%dMB", bytesInMb(usage), bytesInMb(budget));
        }
    }

    public List<String> getMemoryBudgetLines() {
        if (MemoryTypes.GPU_MEM == null || DeviceManager.memoryProperties == null) {
            return List.of();
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VmaBudget.Buffer vmaBudgets = VmaBudget.calloc(DeviceManager.memoryProperties.memoryHeapCount(), stack);
            vmaGetHeapBudgets(ALLOCATOR, vmaBudgets);

            String est = DeviceManager.memoryBudgetSupported ? "" : " (est.)";
            int gpuHeapIdx = MemoryTypes.GPU_MEM.vkMemoryType.heapIndex();
            int gpuHeapMB = bytesInMb(MemoryTypes.GPU_MEM.vkMemoryHeap.size());
            VmaBudget gpuBudget = vmaBudgets.get(gpuHeapIdx);
            String gpuLabel = MemoryTypes.isUnifiedMemory() ? "Unified memory" : "VRAM";
            String gpuLine = String.format(Locale.ROOT, "%s: %d/%d MB%s (heap %d MB)",
                    gpuLabel, bytesInMb(gpuBudget.usage()), bytesInMb(gpuBudget.budget()), est, gpuHeapMB);

            if (MemoryTypes.HOST_MEM != null) {
                int hostHeapIdx = MemoryTypes.HOST_MEM.vkMemoryType.heapIndex();
                if (hostHeapIdx != gpuHeapIdx) {
                    int hostHeapMB = bytesInMb(MemoryTypes.HOST_MEM.vkMemoryHeap.size());
                    VmaBudget hostBudget = vmaBudgets.get(hostHeapIdx);
                    String hostLine = String.format(Locale.ROOT, "Shared memory: %d/%d MB%s (heap %d MB)",
                            bytesInMb(hostBudget.usage()), bytesInMb(hostBudget.budget()), est, hostHeapMB);
                    return List.of(gpuLine, hostLine);
                }
            }

            return List.of(gpuLine);
        }
    }

    /** Formats a compact VRAM/UMA usage line for the Mini-HUD (intended to be called on a 500 ms cadence). */
    public String getCompactVramLine() {
        if (MemoryTypes.GPU_MEM == null || DeviceManager.memoryProperties == null) {
            return "";
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VmaBudget.Buffer vmaBudgets = VmaBudget.calloc(DeviceManager.memoryProperties.memoryHeapCount(), stack);
            vmaGetHeapBudgets(ALLOCATOR, vmaBudgets);

            int gpuHeapIdx = MemoryTypes.GPU_MEM.vkMemoryType.heapIndex();
            VmaBudget gpuBudget = vmaBudgets.get(gpuHeapIdx);
            String label = MemoryTypes.isUnifiedMemory() ? "UMA" : "VRAM";
            return String.format(Locale.ROOT, "%s %d/%d MB",
                    label, bytesInMb(gpuBudget.usage()), bytesInMb(gpuBudget.budget()));
        }
    }
}
