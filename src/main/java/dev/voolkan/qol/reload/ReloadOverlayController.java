/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.reload;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Mth;
import net.vulkanmod.config.gui.VOptionScreen;

import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Manages post-startup resource pack reloads without a blocking fullscreen {@code LoadingOverlay}.
 * <p>
 * Polled on the main thread from {@code Minecraft#tick()} so {@link ReloadInstance#checkExceptions()},
 * the vanilla completion callback (including {@code ResourceLoadStateTracker} and error recovery),
 * and active screen re-initialization execute cleanly while keeping the UI interactive.
 */
public final class ReloadOverlayController {

    private static ReloadInstance activeReload;
    private static Consumer<Optional<Throwable>> activeOnFinish;
    private static CompletableFuture<Void> queuedReload;
    private static float smoothedProgress;

    private ReloadOverlayController() {
    }

    public static void startBackgroundReload(ReloadInstance reload, Consumer<Optional<Throwable>> onFinish) {
        activeReload = reload;
        activeOnFinish = onFinish;
        smoothedProgress = 0.0F;
    }

    public static boolean isReloading() {
        return activeReload != null;
    }

    /**
     * Coalesces overlapping {@code reloadResourcePacks()} requests while a background reload is active,
     * mirroring vanilla's {@code Minecraft#pendingReload} behavior.
     */
    public static CompletableFuture<Void> queuePendingReload() {
        if (queuedReload == null) {
            queuedReload = new CompletableFuture<>();
        }
        return queuedReload;
    }

    public static void clearOnAbort() {
        activeReload = null;
        activeOnFinish = null;
        smoothedProgress = 0.0F;
        CompletableFuture<Void> queued = queuedReload;
        queuedReload = null;
        if (queued != null) {
            queued.completeExceptionally(new CancellationException("Resource reload aborted during recovery"));
        }
    }

    /**
     * Polled on the main client thread each tick. Completes the active background reload as soon as
     * {@link ReloadInstance#isDone()} returns {@code true}.
     */
    public static void tick(Minecraft mc) {
        ReloadInstance reload = activeReload;
        if (reload == null || !reload.isDone()) {
            return;
        }

        Consumer<Optional<Throwable>> onFinish = activeOnFinish;
        // Clear active state before invoking onFinish so recovery reloads started inside onFinish
        // can cleanly register themselves without being clobbered.
        activeReload = null;
        activeOnFinish = null;
        smoothedProgress = 0.0F;

        try {
            reload.checkExceptions();
            if (onFinish != null) {
                onFinish.accept(Optional.empty());
            }
        } catch (Throwable throwable) {
            if (onFinish != null) {
                onFinish.accept(Optional.of(throwable));
            }
        }

        if (mc.screen != null) {
            if (mc.screen instanceof VOptionScreen optionScreen) {
                optionScreen.onBackgroundReloadComplete();
            } else {
                Window window = mc.getWindow();
                mc.screen.init(window.getGuiScaledWidth(), window.getGuiScaledHeight());
            }
        }

        if (activeReload == null && queuedReload != null) {
            CompletableFuture<Void> next = queuedReload;
            queuedReload = null;
            mc.reloadResourcePacks().whenComplete((ignored, error) -> {
                if (error != null) {
                    next.completeExceptionally(error);
                } else {
                    next.complete(null);
                }
            });
        }
    }

    /**
     * Draws a compact unobtrusive progress bar in the bottom-right corner while a background
     * resource reload is in flight.
     */
    public static void renderIndicator(GuiGraphics guiGraphics) {
        ReloadInstance reload = activeReload;
        if (reload == null) {
            return;
        }

        float actual = reload.getActualProgress();
        smoothedProgress = Mth.clamp(smoothedProgress * 0.85F + actual * 0.15F, 0.0F, 1.0F);

        int screenW = guiGraphics.guiWidth();
        int screenH = guiGraphics.guiHeight();
        int barW = 84;
        int barH = 6;
        int margin = 8;
        int x1 = screenW - margin - barW;
        int y1 = screenH - margin - barH;
        int x2 = x1 + barW;
        int y2 = y1 + barH;

        int fillW = Math.max(0, Math.min(barW - 2, Mth.ceil((barW - 2) * smoothedProgress)));

        // Subtle dark translucent backing + 1px border + crisp progress fill
        guiGraphics.fill(x1, y1, x2, y2, 0xB0101014);
        guiGraphics.fill(x1, y1, x2, y1 + 1, 0x80FFFFFF);
        guiGraphics.fill(x1, y2 - 1, x2, y2, 0x80FFFFFF);
        guiGraphics.fill(x1, y1, x1 + 1, y2, 0x80FFFFFF);
        guiGraphics.fill(x2 - 1, y1, x2, y2, 0x80FFFFFF);
        if (fillW > 0) {
            guiGraphics.fill(x1 + 1, y1 + 1, x1 + 1 + fillW, y2 - 1, 0xE6FFFFFF);
        }
    }
}
