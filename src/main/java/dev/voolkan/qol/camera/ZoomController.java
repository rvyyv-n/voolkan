/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.camera;

import com.mojang.blaze3d.platform.InputConstants;
import dev.voolkan.qol.QolState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Single-scalar smooth camera zoom controller.
 * <p>
 * Maintains only primitive fields in the render and mouse hot paths (zero heap allocation).
 * Supports hold-to-zoom ({@code C} by default), scroll-wheel zoom adjustment while held,
 * frame-rate-independent exponential smoothing, and proportional mouse sensitivity scaling
 * without mutating vanilla options.
 */
public final class ZoomController {

    public static final String KEY_ZOOM = "voolkan.key.zoom";
    private static final Identifier CATEGORY_ID = Identifier.fromNamespaceAndPath("voolkan", "voolkan");

    private static final double MIN_SCROLL_DIVISOR = 1.5;
    private static final double MAX_SCROLL_DIVISOR = 32.0;
    private static final double SCROLL_STEP_MULTIPLIER = 1.18;
    private static final double SMOOTH_SPEED = 18.0;
    private static final double EPSILON = 0.002;
    private static final double MAX_DT_SECONDS = 0.1;

    private static KeyMapping zoomKey;

    private static double currentDivisor = 1.0;
    private static double scrollDivisor = 4.0;
    private static boolean wasZooming = false;
    private static long lastFrameNanos = 0L;
    private static double lastBaseFov = 70.0;
    private static double lastZoomedFov = 70.0;

    private ZoomController() {
    }

    /**
     * Returns the singleton voolkan Zoom {@link KeyMapping}, creating and registering its
     * {@link KeyMapping.Category} on first call. Safe if another module already registered
     * the same category identifier.
     */
    public static KeyMapping getOrCreateKeyMapping() {
        if (zoomKey == null) {
            KeyMapping.Category category;
            try {
                category = KeyMapping.Category.register(CATEGORY_ID);
            } catch (IllegalArgumentException alreadyRegistered) {
                category = new KeyMapping.Category(CATEGORY_ID);
            }
            zoomKey = new KeyMapping(KEY_ZOOM, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category);
        }
        return zoomKey;
    }

    /**
     * Returns {@code true} when the zoom key is currently held down.
     */
    public static boolean isZoomKeyDown() {
        return zoomKey != null && zoomKey.isDown();
    }

    /**
     * Adjusts the active scroll zoom divisor while the zoom key is held.
     */
    public static void onScroll(double delta) {
        if (delta == 0.0) {
            return;
        }
        if (!wasZooming) {
            scrollDivisor = QolState.zoomFactor;
            wasZooming = true;
        }
        double next = scrollDivisor * Math.pow(SCROLL_STEP_MULTIPLIER, delta);
        if (next < MIN_SCROLL_DIVISOR) {
            next = MIN_SCROLL_DIVISOR;
        } else if (next > MAX_SCROLL_DIVISOR) {
            next = MAX_SCROLL_DIVISOR;
        }
        scrollDivisor = next;
    }

    /**
     * Resets zoom state immediately (used when a screen opens or the player disconnects).
     */
    public static void reset() {
        currentDivisor = 1.0;
        scrollDivisor = QolState.zoomFactor;
        wasZooming = false;
        lastFrameNanos = 0L;
        lastZoomedFov = lastBaseFov;
    }

    /**
     * Updates the smooth zoom scalar for the current frame and returns the zoomed world FOV.
     */
    public static float applyFov(float baseFov) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null) {
            if (wasZooming || currentDivisor != 1.0) {
                reset();
            }
            lastBaseFov = baseFov;
            lastZoomedFov = baseFov;
            return baseFov;
        }

        boolean zooming = isZoomKeyDown();
        if (zooming && !wasZooming) {
            scrollDivisor = QolState.zoomFactor;
            wasZooming = true;
        } else if (!zooming && wasZooming) {
            scrollDivisor = QolState.zoomFactor;
            wasZooming = false;
        }

        double targetDivisor = zooming ? scrollDivisor : 1.0;

        long now = System.nanoTime();
        double dt = 0.0;
        if (lastFrameNanos != 0L) {
            dt = (now - lastFrameNanos) * 1.0e-9;
            if (dt < 0.0) {
                dt = 0.0;
            } else if (dt > MAX_DT_SECONDS) {
                dt = MAX_DT_SECONDS;
            }
        }
        lastFrameNanos = now;

        if (QolState.zoomSmooth) {
            if (dt > 0.0) {
                double alpha = 1.0 - Math.exp(-dt * SMOOTH_SPEED);
                currentDivisor += (targetDivisor - currentDivisor) * alpha;
            }
            if (!zooming && Math.abs(currentDivisor - 1.0) < EPSILON) {
                currentDivisor = 1.0;
            }
        } else {
            currentDivisor = targetDivisor;
        }

        lastBaseFov = baseFov;
        if (currentDivisor <= 1.0001) {
            lastZoomedFov = baseFov;
            return baseFov;
        }

        double zoomed = baseFov / currentDivisor;
        if (zoomed < 1.0) {
            zoomed = 1.0;
        } else if (zoomed > 179.0) {
            zoomed = 179.0;
        }
        lastZoomedFov = zoomed;
        return (float) zoomed;
    }

    /**
     * Returns a proportional mouse sensitivity multiplier matching the active zoomed FOV
     * ({@code tan(zoomedFov / 2) / tan(baseFov / 2)}), or {@code 1.0} when not zoomed.
     */
    public static double getSensitivityScale() {
        if (currentDivisor <= 1.0001) {
            return 1.0;
        }
        double baseTan = Math.tan(Math.toRadians(lastBaseFov * 0.5));
        if (baseTan <= 1.0e-6) {
            return 1.0 / currentDivisor;
        }
        double zoomedTan = Math.tan(Math.toRadians(lastZoomedFov * 0.5));
        double scale = zoomedTan / baseTan;
        if (scale < 0.02) {
            return 0.02;
        }
        if (scale > 1.0) {
            return 1.0;
        }
        return scale;
    }
}
