package net.vulkanmod.config.gui;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * add optional collapsible group metadata and live summary supplier while keeping
 * the 2-argument constructor compatible with external ModSettingsRegistry callers.
 */

import net.minecraft.network.chat.Component;
import net.vulkanmod.config.option.Option;

import java.util.function.Supplier;

public record OptionBlock(
        String title,
        Option<?>[] options,
        boolean collapsible,
        boolean defaultCollapsed,
        Supplier<Component> summarySupplier
) {
    /** Backward-compatible constructor for non-collapsible blocks and third-party mods. */
    public OptionBlock(String title, Option<?>[] options) {
        this(title, options, false, false, null);
    }

    /** Creates a collapsible block with a live active-override summary shown when collapsed. */
    public static OptionBlock collapsible(
            String title,
            boolean defaultCollapsed,
            Supplier<Component> summarySupplier,
            Option<?>[] options
    ) {
        return new OptionBlock(title, options, true, defaultCollapsed, summarySupplier);
    }
}
