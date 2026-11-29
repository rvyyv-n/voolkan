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
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.ColoredRectangleRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.vulkanmod.vulkan.memory.MemoryManager;
import org.joml.Matrix3x2f;

/**
 * Compact, zero-allocation (steady-state) in-game HUD overlay showing rolling FPS, average
 * frametime, 1% low FPS, and VRAM / unified memory usage.
 * <p>
 * Telemetry strings, visual-order text, and immutable {@link GuiRenderState} draw descriptors are
 * refreshed at most twice per second (500 ms cadence) or on layout changes, so steady-state frames
 * submit cached render-state objects directly with zero heap allocations.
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
    private static final Matrix3x2f IDENTITY_POSE = new Matrix3x2f();

    private static long lastRefreshNs = 0L;
    private static String cachedFrameLine = PLACEHOLDER_LINE;
    private static String cachedVramLine = "";
    private static FormattedCharSequence cachedFrameOrder = Component.literal(PLACEHOLDER_LINE).getVisualOrderText();
    private static FormattedCharSequence cachedVramOrder = null;
    private static Font cachedFont = null;
    private static int cachedFrameWidth = 0;
    private static int cachedVramWidth = 0;

    private static int cachedX = Integer.MIN_VALUE;
    private static int cachedY = Integer.MIN_VALUE;
    private static int cachedBoxWidth = -1;
    private static int cachedBoxHeight = -1;
    private static boolean renderStatesDirty = true;

    private static ColoredRectangleRenderState cachedBgRect = null;
    private static ColoredRectangleRenderState cachedTopBorderRect = null;
    private static ColoredRectangleRenderState cachedBottomBorderRect = null;
    private static GuiTextRenderState cachedFrameTextState = null;
    private static GuiTextRenderState cachedVramTextState = null;

    private MiniHudOverlay() {
    }

    /** Clears cached telemetry strings and draw states (e.g., on world disconnect). */
    public static void reset() {
        lastRefreshNs = 0L;
        cachedFrameLine = PLACEHOLDER_LINE;
        cachedVramLine = "";
        cachedFrameOrder = Component.literal(PLACEHOLDER_LINE).getVisualOrderText();
        cachedVramOrder = null;
        cachedFont = null;
        cachedFrameWidth = 0;
        cachedVramWidth = 0;
        cachedX = Integer.MIN_VALUE;
        cachedY = Integer.MIN_VALUE;
        cachedBoxWidth = -1;
        cachedBoxHeight = -1;
        renderStatesDirty = true;
        cachedBgRect = null;
        cachedTopBorderRect = null;
        cachedBottomBorderRect = null;
        cachedFrameTextState = null;
        cachedVramTextState = null;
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

        boolean hasSecondLine = cachedVramOrder != null;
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

        if (renderStatesDirty
                || x != cachedX
                || y != cachedY
                || boxWidth != cachedBoxWidth
                || boxHeight != cachedBoxHeight) {
            rebuildRenderStates(font, x, y, boxWidth, boxHeight, lineHeight);
        }

        GuiRenderState renderState = graphics.guiRenderState;
        renderState.submitGuiElement(cachedBgRect);
        renderState.submitGuiElement(cachedTopBorderRect);
        renderState.submitGuiElement(cachedBottomBorderRect);
        renderState.submitText(cachedFrameTextState);
        if (cachedVramTextState != null) {
            renderState.submitText(cachedVramTextState);
        }
    }

    private static void rebuildRenderStates(Font font, int x, int y, int boxWidth, int boxHeight, int lineHeight) {
        TextureSetup noTex = TextureSetup.noTexture();
        cachedBgRect = new ColoredRectangleRenderState(
                RenderPipelines.GUI, noTex, IDENTITY_POSE,
                x, y, x + boxWidth, y + boxHeight,
                BG_COLOR, BG_COLOR, null);
        cachedTopBorderRect = new ColoredRectangleRenderState(
                RenderPipelines.GUI, noTex, IDENTITY_POSE,
                x, y, x + boxWidth, y + 1,
                BORDER_COLOR, BORDER_COLOR, null);
        cachedBottomBorderRect = new ColoredRectangleRenderState(
                RenderPipelines.GUI, noTex, IDENTITY_POSE,
                x, y + boxHeight - 1, x + boxWidth, y + boxHeight,
                BORDER_COLOR, BORDER_COLOR, null);

        int textX = x + PAD_X;
        int textY = y + PAD_Y;
        cachedFrameTextState = new GuiTextRenderState(
                font, cachedFrameOrder, IDENTITY_POSE,
                textX, textY, PRIMARY_TEXT_COLOR, 0, false, false, null);
        cachedVramTextState = cachedVramOrder != null
                ? new GuiTextRenderState(
                        font, cachedVramOrder, IDENTITY_POSE,
                        textX, textY + lineHeight + LINE_GAP, SECONDARY_TEXT_COLOR, 0, false, false, null)
                : null;

        cachedX = x;
        cachedY = y;
        cachedBoxWidth = boxWidth;
        cachedBoxHeight = boxHeight;
        renderStatesDirty = false;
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
        if (fontChanged || !frameLine.equals(cachedFrameLine) || cachedFrameOrder == null) {
            cachedFrameLine = frameLine;
            cachedFrameOrder = Component.literal(frameLine).getVisualOrderText();
            cachedFrameWidth = font.width(cachedFrameOrder);
        }
        if (fontChanged || !vramLine.equals(cachedVramLine)) {
            cachedVramLine = vramLine;
            if (vramLine.isEmpty()) {
                cachedVramOrder = null;
                cachedVramWidth = 0;
            } else {
                cachedVramOrder = Component.literal(vramLine).getVisualOrderText();
                cachedVramWidth = font.width(cachedVramOrder);
            }
        }
        // Always refresh GuiTextRenderState on the 500 ms tick so Font$PreparedText never holds
        // stale glyph texture views across a resource pack reload.
        renderStatesDirty = true;
        cachedFont = font;
        lastRefreshNs = now;
    }
}
