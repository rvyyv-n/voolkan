package net.vulkanmod.config.gui.util;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * add mod-alias search matching via dev.voolkan.gui.SearchAliases.
 */

import dev.voolkan.gui.SearchAliases;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.option.CyclingOption;
import net.vulkanmod.config.option.Option;

import java.util.Locale;
import java.util.function.Function;

public class SearchHelper {
    public static <T> boolean matchesAnyValue(CyclingOption<T> cycling, String searchTerm) {
        Function<T, Component> translator = cycling.getTranslator();
        for (T value : cycling.getValues()) {
            String translated = translator.apply(value).getString().toLowerCase(Locale.ROOT);
            if (translated.contains(searchTerm)) {
                return true;
            }
        }
        return false;
    }

    public static boolean matchesAliases(Option<?> option, String searchTerm) {
        String aliases = SearchAliases.getAliases(option);
        return !aliases.isEmpty() && aliases.contains(searchTerm);
    }
}
