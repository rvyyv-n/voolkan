/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * perform language-only reloads in LanguageSelectScreen without full Vulkan atlas/shader reloads.
 */
package net.vulkanmod.mixin.qol;

import dev.voolkan.qol.QolState;
import dev.voolkan.qol.reload.FastLanguageReloader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;

@Mixin(LanguageSelectScreen.class)
public abstract class FastLanguageReloadMixin {

    @Unique
    private boolean voolkan$fastLanguageReloaded;

    @Redirect(
            method = "onDone",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;reloadResourcePacks()Ljava/util/concurrent/CompletableFuture;"
            )
    )
    private CompletableFuture<Void> voolkan$fastLanguageReload(Minecraft minecraft) {
        if (!QolState.fastLanguageReload) {
            return minecraft.reloadResourcePacks();
        }
        FastLanguageReloader.reloadLanguageOnly(minecraft);
        this.voolkan$fastLanguageReloaded = true;
        return CompletableFuture.completedFuture(null);
    }

    @Inject(method = "onDone", at = @At("TAIL"))
    private void voolkan$refreshParentScreenAfterLanguageChange(CallbackInfo ci) {
        if (this.voolkan$fastLanguageReloaded) {
            this.voolkan$fastLanguageReloaded = false;
            FastLanguageReloader.refreshCurrentScreen(Minecraft.getInstance());
        }
    }
}
