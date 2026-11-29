/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol;

import net.minecraft.network.chat.Component;

import java.util.Locale;

import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_RELAXED_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_IMMEDIATE_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR;

/**
 * Unified Vulkan swapchain present mode selector values persisted in {@code Config.presentMode}.
 */
public enum PresentModeOption {
    AUTO("auto", -1, "voolkan.options.presentMode.auto"),
    IMMEDIATE("immediate", VK_PRESENT_MODE_IMMEDIATE_KHR, "voolkan.options.presentMode.immediate"),
    MAILBOX("mailbox", VK_PRESENT_MODE_MAILBOX_KHR, "voolkan.options.presentMode.mailbox"),
    FIFO("fifo", VK_PRESENT_MODE_FIFO_KHR, "voolkan.options.presentMode.fifo"),
    FIFO_RELAXED("fifo_relaxed", VK_PRESENT_MODE_FIFO_RELAXED_KHR, "voolkan.options.presentMode.fifoRelaxed");

    private final String configId;
    private final int vkMode;
    private final String langKey;

    PresentModeOption(String configId, int vkMode, String langKey) {
        this.configId = configId;
        this.vkMode = vkMode;
        this.langKey = langKey;
    }

    public String configId() {
        return this.configId;
    }

    /** Vulkan {@code VkPresentModeKHR} value, or {@code -1} for {@link #AUTO}. */
    public int vkMode() {
        return this.vkMode;
    }

    public Component displayName() {
        return Component.translatable(this.langKey);
    }

    /** Parses a persisted config string, normalizing {@code null} or invalid values to {@link #AUTO}. */
    public static PresentModeOption fromConfig(String value) {
        if (value == null) {
            return AUTO;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (PresentModeOption option : values()) {
            if (option.configId.equals(normalized)) {
                return option;
            }
        }
        return AUTO;
    }

    /** Returns the canonical config string for {@code value}, falling back to {@code "auto"}. */
    public static String normalizeConfigValue(String value) {
        return fromConfig(value).configId;
    }
}
