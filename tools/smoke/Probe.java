// SPDX-License-Identifier: LGPL-3.0-only
package dev.voolkan.smoke;

import com.google.gson.Gson;
import dev.voolkan.compat.CompatInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.vulkanmod.Initializer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Probe {
    private static final Path OUT = Path.of(System.getenv("VOOLKAN_RUN")).getParent();
    private static final boolean WORLD = !System.getenv("VOOLKAN_WORLD").isEmpty();
    static final Map<String, Object> data = new LinkedHashMap<>();
    public static long worldLoadMs;
    static long ready;
    static volatile boolean capturing;
    private static boolean done;

    public static void frame(Minecraft mc) {
        if (done) return;
        long now = System.nanoTime();
        boolean loaded = mc.getOverlay() == null && (WORLD
                ? mc.level != null && mc.player != null && mc.screen == null && !mc.isPaused()
                : mc.screen instanceof TitleScreen && mc.isGameLoadFinished());
        boolean focused = mc.isWindowActive()
                && GLFW.glfwGetWindowAttrib(mc.getWindow().handle(), GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE;
        if (ready == 0) {
            if (!loaded || !focused) return;
            ready = now;
            data.put("jvmMs", ManagementFactory.getRuntimeMXBean().getStartTime());
            data.put("worldLoadMs", worldLoadMs);
            data.put("readyMs", System.currentTimeMillis());
            data.put("java", System.getProperty("java.version"));
            data.put("cores", Runtime.getRuntime().availableProcessors());
            data.put("heapMax", Runtime.getRuntime().maxMemory());
            data.put("gpu", CompatInfo.gpu());
            data.put("driver", DeviceManager.device.driverVersion);
            data.put("path", CompatInfo.renderPath());
            data.put("validation", Vulkan.ENABLE_VALIDATION_LAYERS);
            data.put("width", mc.getWindow().getWidth());
            data.put("height", mc.getWindow().getHeight());
            data.put("scale", Initializer.CONFIG.worldScale);
            data.put("hud", Initializer.CONFIG.miniHud && !mc.options.hideGui);
            data.put("vsync", mc.options.enableVsync().get());
            data.put("fpsLimit", mc.options.framerateLimit().get());
            data.put("chunks", mc.options.getEffectiveRenderDistance());
            data.put("focused", true);
            System.out.println("Smoke ready " + data);
        }
        if (!loaded || !focused) throw new IllegalStateException("Lost focus or scene");
        if (WORLD) {
            Gameplay.frame(mc, now);
        } else if (now - ready >= 2_000_000_000L) {
            if (!data.containsKey("capture")) {
                data.put("capture", true);
                capture(mc, "menu");
            } else if (!capturing) finish(mc);
        }
    }

    static void capture(Minecraft mc, String name) {
        capturing = true;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(OUT.resolve(name + ".png"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            capturing = false;
        });
    }

    static void finish(Minecraft mc) {
        done = true;
        try {
            Files.writeString(OUT.resolve("evidence.json"), new Gson().toJson(data));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        mc.stop();
    }
}
