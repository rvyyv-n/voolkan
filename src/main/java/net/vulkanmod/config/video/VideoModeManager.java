package net.vulkanmod.config.video;

/*
 * This file is part of VulkanMod (https://github.com/xCollateral/VulkanMod),
 * licensed under the GNU LGPL-3.0. Modified by the voolkan project, 2026:
 * prefer the selected monitor for video-mode fallbacks, deduplicate resolutions
 * across bit depths, and read the live OS video mode for windowed fullscreen.
 */

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Config;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static java.lang.Math.clamp;
import static org.lwjgl.glfw.GLFW.*;

public abstract class VideoModeManager {
    public static Long2ObjectMap<Monitor> monitors;
    public static Long2ObjectMap<VideoModeSet[]> monitorToVideoModeSets = new Long2ObjectOpenHashMap<>();
    public static Long2ObjectMap<VideoModeSet.VideoMode> osVideoModes = new Long2ObjectOpenHashMap<>();

    public static long selectedMonitor;
    public static VideoModeSet.VideoMode selectedVideoMode;

    public static void init(Long2ObjectMap<Monitor> monitors) {
        VideoModeManager.monitors = monitors;
        monitorToVideoModeSets.clear();

        for (long monitor : VideoModeManager.monitors.keySet()) {
            addMonitorVideoModes(monitor);
        }
    }

    public static void addMonitorVideoModes(long monitor) {
        monitorToVideoModeSets.put(monitor, getVideoResolutions(monitor));
        osVideoModes.put(monitor, getCurrentVideoMode(monitor));
    }

    public static void removeMonitor(long monitor) {
        monitorToVideoModeSets.remove(monitor);
        osVideoModes.remove(monitor);
    }

    public static void applySelectedVideoMode() {
        Initializer.CONFIG.videoMode = selectedVideoMode;
    }

    public static VideoModeSet[] getVideoResolutions() {
        return monitorToVideoModeSets.get(selectedMonitor);
    }

    public static VideoModeSet getFirstAvailable() {
        VideoModeSet[] videoModeSets = selectedMonitor != 0L
                ? monitorToVideoModeSets.get(selectedMonitor)
                : null;
        if (videoModeSets == null || videoModeSets.length == 0) {
            videoModeSets = monitorToVideoModeSets.get(glfwGetPrimaryMonitor());
        }

        if (videoModeSets != null && videoModeSets.length > 0)
            return videoModeSets[videoModeSets.length - 1];
        else
            return null;
    }

    public static VideoModeSet.VideoMode getOsVideoMode() {
        if (selectedMonitor != 0L) {
            GLFWVidMode vidMode = GLFW.glfwGetVideoMode(selectedMonitor);
            if (vidMode != null) {
                VideoModeSet.VideoMode current = new VideoModeSet.VideoMode(
                        vidMode.width(), vidMode.height(), vidMode.redBits(), vidMode.refreshRate());
                osVideoModes.put(selectedMonitor, current);
                return current;
            }
        }
        return osVideoModes.get(selectedMonitor);
    }

    public static VideoModeSet.VideoMode getCurrentVideoMode(long monitor){
        GLFWVidMode vidMode = GLFW.glfwGetVideoMode(monitor);

        if (vidMode == null)
            throw new NullPointerException("Unable to get current video mode");

        return new VideoModeSet.VideoMode(vidMode.width(), vidMode.height(), vidMode.redBits(), vidMode.refreshRate());
    }

    public static VideoModeSet[] getVideoResolutions(long monitor) {
        GLFWVidMode.Buffer buffer = GLFW.glfwGetVideoModes(monitor);
        if (buffer == null) {
            return new VideoModeSet[0];
        }

        Map<Long, VideoModeSet> byResolution = new LinkedHashMap<>();

        for (int i = 0; i < buffer.limit(); i++) {
            buffer.position(i);
            int bitDepth = buffer.redBits();
            if (bitDepth < 8 || buffer.greenBits() != bitDepth || buffer.blueBits() != bitDepth)
                continue;

            int width = buffer.width();
            int height = buffer.height();
            int refreshRate = buffer.refreshRate();

            long key = (((long) width) << 32) | (height & 0xFFFFFFFFL);
            VideoModeSet existing = byResolution.get(key);
            if (existing == null) {
                existing = new VideoModeSet(width, height, bitDepth);
                byResolution.put(key, existing);
            } else if (bitDepth > existing.bitDepth) {
                // Keep the higher bit depth while preserving already-collected refresh rates.
                VideoModeSet upgraded = new VideoModeSet(width, height, bitDepth);
                for (int r : existing.getRefreshRates()) {
                    upgraded.addRefreshRate(r);
                }
                byResolution.put(key, upgraded);
                existing = upgraded;
            }

            if (!existing.hasRefreshRate(refreshRate)) {
                existing.addRefreshRate(refreshRate);
            }
        }

        for (VideoModeSet set : byResolution.values()) {
            Collections.sort(set.getRefreshRates());
        }

        return byResolution.values().toArray(new VideoModeSet[0]);
    }

    public static VideoModeSet getVideoModeSet(VideoModeSet.VideoMode videoMode) {
        var videoModeSets = monitorToVideoModeSets.get(selectedMonitor);
        if (videoModeSets == null || videoMode == null) {
            return null;
        }
        for (var set : videoModeSets) {
            if (set.width == videoMode.width && set.height == videoMode.height)
                return set;
        }

        return null;
    }

    public static void selectBestMonitor(Window window) {
        Monitor best = findBestMonitor(window);
        selectedMonitor = best != null ? best.getMonitor() : 0L;

        if (selectedMonitor == 0L) {
            // Fallback to primary in case of null handle
            selectedMonitor = GLFW.glfwGetPrimaryMonitor();
        }
    }

    public static void checkConfigVideoMode(Config config) {
        var videoMode = config.videoMode;
        if (videoMode == null || videoMode.width <= 0 || videoMode.height <= 0 || videoMode.refreshRate <= 0) {
            VideoModeSet fallback = getFirstAvailable();
            if (fallback != null) {
                config.videoMode = fallback.getVideoMode();
                config.write();
            }
        }
    }



    public static Monitor findBestMonitor(final Window window) {
        long windowMonitor = GLFW.glfwGetWindowMonitor(window.handle());
        if (windowMonitor != 0L) {
            return monitors.get(windowMonitor);
        } else {
            int winMinX = window.getX();
            int winMaxX = winMinX + window.getScreenWidth();
            int winMinY = window.getY();
            int winMaxY = winMinY + window.getScreenHeight();
            int maxArea = -1;
            Monitor result = null;
            long primaryMonitor = GLFW.glfwGetPrimaryMonitor();
            Initializer.LOGGER.debug("Selecting monitor - primary: {}, current monitors: {}", primaryMonitor, monitors);

            for (Monitor monitor : monitors.values()) {
                int monMinX = monitor.getX();
                int monMaxX = monMinX + monitor.getCurrentMode().getWidth();
                int monMinY = monitor.getY();
                int monMaxY = monMinY + monitor.getCurrentMode().getHeight();
                int minX = clamp(winMinX, monMinX, monMaxX);
                int maxX = clamp(winMaxX, monMinX, monMaxX);
                int minY = clamp(winMinY, monMinY, monMaxY);
                int maxY = clamp(winMaxY, monMinY, monMaxY);
                int sx = Math.max(0, maxX - minX);
                int sy = Math.max(0, maxY - minY);
                int area = sx * sy;
                if (area > maxArea) {
                    result = monitor;
                    maxArea = area;
                } else if (area == maxArea && primaryMonitor == monitor.getMonitor()) {
                    Initializer.LOGGER.debug("Primary monitor {} is preferred to monitor {}", monitor, result);
                    result = monitor;
                }
            }

            Initializer.LOGGER.debug("Selected monitor: {}", result);
            return result;
        }
    }

    public static Long2ObjectMap<Monitor> getMonitors() {
        return monitors;
    }
}
