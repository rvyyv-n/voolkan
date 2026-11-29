/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.reload;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

/**
 * Performs a language-only reload in {@code <5 ms} by invoking {@code LanguageManager} directly
 * instead of triggering a full Vulkan texture-atlas, shader, and model resource reload.
 */
public final class FastLanguageReloader {

    private FastLanguageReloader() {
    }

    /**
     * Persists the selected language code, reloads {@code LanguageManager} (which updates
     * {@code I18n}, {@code Language.getInstance()}, bidi state, and player search trees),
     * and updates the window title.
     */
    public static void reloadLanguageOnly(Minecraft mc) {
        mc.options.save();
        mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        mc.updateTitle();
    }

    /**
     * Re-initializes the currently visible screen so all translated widget labels and layouts
     * immediately reflect the newly loaded language.
     */
    public static void refreshCurrentScreen(Minecraft mc) {
        if (mc.screen != null) {
            Window window = mc.getWindow();
            mc.screen.init(window.getGuiScaledWidth(), window.getGuiScaledHeight());
        }
    }
}
