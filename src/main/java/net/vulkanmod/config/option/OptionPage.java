package net.vulkanmod.config.option;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * invoke option onPostApply hooks after applying changes so staging triggers like Preset reset cleanly,
 * and sync conditional option visibility into VOptionList on state updates.
 */

import net.vulkanmod.config.gui.OptionBlock;
import net.vulkanmod.config.gui.VOptionList;

public class OptionPage {
    public final String name;
    public OptionBlock[] optionBlocks;
    private VOptionList optionList;
    private int order;

    public OptionPage(String name, OptionBlock[] optionBlocks) {
        this.name = name;
        this.optionBlocks = optionBlocks;
    }

    public void createList(int x, int y, int width, int height, int itemHeight) {
        this.createList(x, y, width, height, itemHeight, false);
    }

    public void createList(int x, int y, int width, int height, int itemHeight, boolean showHiddenOptions) {
        this.optionList = new VOptionList(x, y, width, height, itemHeight);
        this.optionList.setShowHiddenOptions(showHiddenOptions);
        this.optionList.addAll(optionBlocks);
    }

    public VOptionList getOptionList() {
        return this.optionList;
    }

    public boolean optionChanged() {
        boolean changed = false;
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                if (option.isChanged())
                    changed = true;
            }
        }
        return changed;
    }

    public void applyOptionChanges() {
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                if (option.isChanged()) {
                    option.apply();
                }
                option.onPostApply();
            }
        }
    }

    public void updateOptionStates() {
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                option.updateActiveState();
            }
        }
        if (this.optionList != null) {
            this.optionList.syncVisibility();
        }
    }

    public void resetToOriginalState() {
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                option.resetValue();
            }
        }
    }

    public void setOrder(int order) {
        this.order = order;
    }

    public int getOrder() {
        return order;
    }
}