/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.clarity;

import com.mojang.blaze3d.platform.InputConstants;
import dev.voolkan.qol.QolState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Config;

import java.util.Arrays;

/**
 * Native Fullbright keybind registration and toggle handler.
 * <p>
 * Registered directly into {@code Options#keyMappings} before {@code Options#load()} without
 * depending on {@code fabric-key-binding-api-v1} or per-tick Fabric event listeners.
 * Unbound by default ({@link InputConstants#UNKNOWN}) per v1.6 D3.
 */
public final class FullbrightKeybinds {

    private static final Identifier CATEGORY_ID = Identifier.fromNamespaceAndPath("voolkan", "category");
    private static KeyMapping.Category category;
    private static KeyMapping fullbrightKey;

    private FullbrightKeybinds() {
    }

    public static KeyMapping.Category getCategory() {
        if (category == null) {
            try {
                category = KeyMapping.Category.register(CATEGORY_ID);
            } catch (IllegalArgumentException alreadyRegistered) {
                category = new KeyMapping.Category(CATEGORY_ID);
            }
        }
        return category;
    }

    public static KeyMapping getFullbrightKey() {
        if (fullbrightKey == null) {
            fullbrightKey = new KeyMapping(
                    "voolkan.key.fullbright",
                    InputConstants.Type.KEYSYM,
                    InputConstants.UNKNOWN.getValue(),
                    getCategory()
            );
        }
        return fullbrightKey;
    }

    /**
     * Appends the Fullbright keybind to {@code existing} if not already present.
     */
    public static KeyMapping[] appendKeyMapping(KeyMapping[] existing) {
        KeyMapping key = getFullbrightKey();
        for (KeyMapping mapping : existing) {
            if (mapping == key) {
                return existing;
            }
        }
        KeyMapping[] expanded = Arrays.copyOf(existing, existing.length + 1);
        expanded[existing.length] = key;
        return expanded;
    }

    /**
     * Called from {@code Minecraft#handleKeybinds()} to consume Fullbright key presses.
     */
    public static void handleKeybinds(Minecraft mc) {
        KeyMapping key = fullbrightKey;
        if (key == null) {
            return;
        }
        while (key.consumeClick()) {
            Config config = Initializer.CONFIG;
            boolean next;
            if (config != null) {
                next = !config.fullbright;
                config.fullbright = next;
                QolState.sync(config);
                config.write();
            } else {
                next = !QolState.fullbright;
                QolState.fullbright = next;
            }

            if (mc != null && mc.gui != null) {
                mc.gui.setOverlayMessage(
                        Component.translatable(next
                                ? "voolkan.overlay.fullbright.on"
                                : "voolkan.overlay.fullbright.off"),
                        false
                );
            }
        }
    }
}
