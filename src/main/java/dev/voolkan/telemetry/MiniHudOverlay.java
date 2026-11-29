/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.telemetry;

import dev.voolkan.cache.PipelineWarmup;
import dev.voolkan.qol.QolState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.vulkanmod.vulkan.memory.MemoryManager;

/**
 * Compact, zero-allocation (steady-state) in-game HUD overlay showing rolling FPS, average
 * frametime, 1% low FPS, and VRAM / unified memory usage.
 * <p>
 * Telemetry strings are refreshed at most twice per second (500 ms cadence) and cached alongside
 * their measured pixel widths so steady-state frames perform zero heap allocations.
 */
public final class MiniHudOverlay {
    private static final long REFRESH_INTERVAL_NS = 500_000_000L;
    private static final int MARGIN = 6;
    private static final int PAD_X = 5;
    private static final int PAD_Y = 3;
    private static final int LINE_GAP = 1;

    private static final int BG_COLOR = 0x90101010;
    private static final int BORDER_COLOR = 0x80404040;
    private static final int PRIMARY_TEXT_COLOR = 0xFFEAEAEA;
    private static final int SECONDARY_TEXT_COLOR = 0xFFB8C4CC;

    private static final String PLACEHOLDER_LINE = "-- fps";

    private static long lastRefreshNs = 0L;
    private static String cachedFrameLine = PLACEHOLDER_LINE;
    private static String cachedVramLine = "";
    private static Font cachedFont = null;
    private static int cachedFrameWidth = 0;
    private static int cachedVramWidth = 0;

    private MiniHudOverlay() {
    }

    /** Clears cached telemetry strings (e.g., on world disconnect). */
    public static void reset() {
        lastRefreshNs = 0L;
        cachedFrameLine = PLACEHOLDER_LINE;
        cachedVramLine = "";
        cachedFont = null;
        cachedFrameWidth = 0;
        cachedVramWidth = 0;
    }

    /** Renders the compact Mini-HUD when enabled and neither F3 nor hideGui is active. */
    public static void render(GuiGraphics graphics, boolean debugScreenVisible) {
        if (!QolState.miniHud || debugScreenVisible) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null || mc.options == null || mc.options.hideGui) {
            return;
        }

        Font font = mc.font;
        long now = System.nanoTime();
        if (cachedFont != font || lastRefreshNs == 0L || now - lastRefreshNs >= REFRESH_INTERVAL_NS) {
            refreshCachedLines(font, now);
        }

        boolean hasSecondLine = !cachedVramLine.isEmpty();
        int textWidth = hasSecondLine ? Math.max(cachedFrameWidth, cachedVramWidth) : cachedFrameWidth;
        int lineHeight = font.lineHeight;
        int boxWidth = textWidth + PAD_X * 2;
        int boxHeight = (hasSecondLine ? (lineHeight * 2 + LINE_GAP) : lineHeight) + PAD_Y * 2;

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int corner = QolState.miniHudCorner;

        int x;
        int y;
        if (corner == 1 || corner == 3) {
            x = screenWidth - boxWidth - MARGIN;
        } else {
            x = MARGIN;
        }

        if (corner == 2 || corner == 3) {
            y = screenHeight - boxHeight - MARGIN;
            if (corner == 2 && mc.screen == null && PipelineWarmup.shouldShowIndicator()) {
                y -= 26;
            }
        } else {
            y = MARGIN;
        }

        if (x < 2) {
            x = 2;
        }
        if (y < 2) {
            y = 2;
        }

        graphics.fill(x, y, x + boxWidth, y + boxHeight, BG_COLOR);
        graphics.fill(x, y, x + boxWidth, y + 1, BORDER_COLOR);
        graphics.fill(x, y + boxHeight - 1, x + boxWidth, y + boxHeight, BORDER_COLOR);

        int textX = x + PAD_X;
        int textY = y + PAD_Y;
        graphics.drawString(font, cachedFrameLine, textX, textY, PRIMARY_TEXT_COLOR, false);
        if (hasSecondLine) {
            graphics.drawString(font, cachedVramLine, textX, textY + lineHeight + LINE_GAP, SECONDARY_TEXT_COLOR, false);
        }
    }

    private static void refreshCachedLines(Font font, long now) {
        String frameLine = FrameTimeTracker.getCompactLine();
        if (frameLine.isEmpty()) {
            frameLine = PLACEHOLDER_LINE;
        }

        String vramLine = "";
        MemoryManager memoryManager = MemoryManager.getInstance();
        if (memoryManager != null) {
            vramLine = memoryManager.getCompactVramLine();
        }

        boolean fontChanged = cachedFont != font;
        if (fontChanged || !frameLine.equals(cachedFrameLine)) {
            cachedFrameLine = frameLine;
            cachedFrameWidth = font.width(frameLine);
        }
        if (fontChanged || !vramLine.equals(cachedVramLine)) {
            cachedVramLine = vramLine;
            cachedVramWidth = vramLine.isEmpty() ? 0 : font.width(vramLine);
        }
        cachedFont = font;
        lastRefreshNs = now;
    }
}
