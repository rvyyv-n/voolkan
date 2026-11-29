/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.gui;

import dev.voolkan.compat.CompatInfo;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.Platform;
import net.vulkanmod.config.gui.render.GuiRenderer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.util.ColorUtil;

/**
 * Compact 2-line hardware summary rendered at the bottom of the left sidebar on
 * {@code VOptionScreen}:
 * <ul>
 *     <li>Line 1: Short GPU name + Render Path tag ({@code Dynamic}, {@code Legacy}, or {@code MoltenVK})</li>
 *     <li>Line 2: Live VRAM / Unified memory budget readout (sampled every 500 ms)</li>
 * </ul>
 */
public final class SidebarHardwareFooter {
    public static final int HEIGHT = 26;
    private static final long VRAM_REFRESH_NS = 500_000_000L;

    private String cachedGpuLine;
    private String cachedVramLine = "";
    private long lastVramSampleNs = 0L;

    public void render(Font font, int x, int y, int width) {
        if (width < 40) {
            return;
        }

        this.refreshIfNeeded();

        int bgColor = ColorUtil.ARGB.pack(0.0f, 0.0f, 0.0f, 0.48f);
        int accentColor = ColorUtil.ARGB.pack(0.45f, 0.06f, 0.06f, 0.75f);
        GuiRenderer.fill(x, y, x + width, y + HEIGHT, bgColor);
        GuiRenderer.fill(x, y, x + width, y + 1, accentColor);

        int maxTextWidth = Math.max(12, width - 6);
        String line1 = ellipsize(font, this.cachedGpuLine, maxTextWidth);
        String line2 = ellipsize(font, this.cachedVramLine, maxTextWidth);

        GuiRenderer.drawString(font, Component.literal(line1), x + 3, y + 4, 0xFFE8E8E8);
        if (!line2.isEmpty()) {
            GuiRenderer.drawString(font, Component.literal(line2), x + 3, y + 14, 0xFFA8A8A8);
        }
    }

    private void refreshIfNeeded() {
        if (this.cachedGpuLine == null) {
            this.cachedGpuLine = buildGpuLine();
        }
        long now = System.nanoTime();
        if (now - this.lastVramSampleNs >= VRAM_REFRESH_NS || this.lastVramSampleNs == 0L) {
            this.lastVramSampleNs = now;
            try {
                MemoryManager mm = MemoryManager.getInstance();
                this.cachedVramLine = mm != null ? mm.getCompactVramLine() : "";
            } catch (Throwable ignored) {
                this.cachedVramLine = "";
            }
        }
    }

    private static String buildGpuLine() {
        String rawGpu = "";
        try {
            if (DeviceManager.device != null && DeviceManager.device.deviceName != null) {
                rawGpu = DeviceManager.device.deviceName;
            }
        } catch (Throwable ignored) {
            rawGpu = "";
        }
        String shortGpu = shortenGpuName(rawGpu);
        String tag = Platform.isMacOS() ? "MoltenVK" : CompatInfo.renderPath();
        if (shortGpu.isEmpty()) {
            return tag;
        }
        return shortGpu + " · " + tag;
    }

    static String shortenGpuName(String name) {
        if (name == null || name.isBlank()) {
            return "GPU";
        }
        String s = name.trim()
                .replace("(TM)", "")
                .replace("(R)", "")
                .replace("™", "")
                .replace("®", "")
                .replace(" Graphics", "")
                .replace(" Series", "")
                .replaceAll("\\s+", " ")
                .trim();

        if (s.startsWith("AMD Radeon RX ")) {
            s = s.substring("AMD Radeon ".length());
        } else if (s.startsWith("AMD ")) {
            s = s.substring(4);
        } else if (s.startsWith("NVIDIA GeForce ")) {
            s = s.substring("NVIDIA GeForce ".length());
        } else if (s.startsWith("NVIDIA ")) {
            s = s.substring(7);
        } else if (s.startsWith("Intel ")) {
            s = s.substring(6);
        }
        return s.trim();
    }

    private static String ellipsize(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisW = font.width(ellipsis);
        if (maxWidth <= ellipsisW) {
            return font.plainSubstrByWidth(text, maxWidth);
        }
        return font.plainSubstrByWidth(text, maxWidth - ellipsisW).trim() + ellipsis;
    }
}
