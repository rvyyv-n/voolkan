/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.compat;

/**
 * Runtime gate for render-pass optimizations (lazy swapchain and scaled world pass start,
 * deferred initial frame clear, and native {@code LOAD_OP_CLEAR} folding).
 * Enabled on all GPUs and can be opted out via {@code -Dvoolkan.disableTileOpts=true}.
 */
public final class TileGpuOpts {
    private static final boolean DISABLED = Boolean.getBoolean("voolkan.disableTileOpts");

    private TileGpuOpts() {}

    public static boolean isEnabled() {
        return !DISABLED;
    }
}
