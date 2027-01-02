package net.vulkanmod.vulkan.memory.buffer;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * return and free currentBuffer across updateFrameCount() and free() to prevent 64 MB staging leaks.
 */

import it.unimi.dsi.fastutil.Stack;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

public class StagingBuffers {
    final Stack<StagingBuffer> availableBuffers = new ObjectArrayList<>();

    ObjectArrayList<StagingBuffer>[] usedBuffersByFrame;
    StagingBuffer currentBuffer;
    boolean inFrame = false;

    public void updateFrameCount(int frames) {
        // Here we are sure every upload has finished,
        // every buffer can return available
        if (currentBuffer != null) {
            currentBuffer.reset();
            availableBuffers.push(currentBuffer);
            currentBuffer = null;
        }
        inFrame = false;

        if (usedBuffersByFrame != null) {
            for (var bufferList : usedBuffersByFrame) {
                for (var buffer : bufferList) {
                    buffer.reset();
                    availableBuffers.push(buffer);
                }
                bufferList.clear();
            }
            int maxCached = frames + 1;
            while (availableBuffers instanceof ObjectArrayList<StagingBuffer> list && list.size() > maxCached) {
                availableBuffers.pop().scheduleFree();
            }
        }
        else {
            for (int i = 0; i < frames + 1; i++) {
                availableBuffers.push(new StagingBuffer());
            }
        }

        usedBuffersByFrame = new ObjectArrayList[frames];

        for (int i = 0; i < frames; i++) {
            usedBuffersByFrame[i] = new ObjectArrayList<>();
        }
    }

    public StagingBuffer getStagingBuffer() {
        if (currentBuffer == null) {
            if (availableBuffers.isEmpty()) {
                availableBuffers.push(new StagingBuffer());
            }

            currentBuffer = availableBuffers.pop();
        }

        if (!inFrame)
            System.nanoTime();

        return currentBuffer;
    }

    public void beginFrame(int frame) {
        var usedBuffers = usedBuffersByFrame[frame];
        for (StagingBuffer buffer : usedBuffers) {
            buffer.reset();
            availableBuffers.push(buffer);
        }

        usedBuffers.clear();

        // Inter-frame buffer
        if (currentBuffer != null) {
            usedBuffers.push(currentBuffer);
        }

        if (availableBuffers.isEmpty()) {
            availableBuffers.push(new StagingBuffer());
        }

        currentBuffer = availableBuffers.pop();
        inFrame = true;
    }

    public void endFrame(int frame) {
        usedBuffersByFrame[frame].push(this.currentBuffer);

        currentBuffer = null;
        inFrame = false;
    }

    public void free() {
        if (currentBuffer != null) {
            currentBuffer.scheduleFree();
            currentBuffer = null;
        }
        inFrame = false;

        if (usedBuffersByFrame != null) {
            for (var bufferList : usedBuffersByFrame) {
                for (var buffer : bufferList) {
                    buffer.scheduleFree();
                }
                bufferList.clear();
            }
        }

        while (!availableBuffers.isEmpty()) {
            availableBuffers.pop().scheduleFree();
        }
    }


}
