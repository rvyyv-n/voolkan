/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.screenshot;

import com.mojang.blaze3d.platform.NativeImage;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Platform;
import net.vulkanmod.vulkan.Vulkan;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.windows.Kernel32;
import org.lwjgl.system.windows.User32;

import java.io.File;
import java.util.concurrent.TimeUnit;

/**
 * Native OS image clipboard bridge with zero {@code java.awt.*} / {@code javax.swing.*} dependencies
 * (avoiding macOS {@code -XstartOnFirstThread} deadlocks).
 * <p>
 * Always invoked from the background screenshot worker thread — never on the main/render thread.
 * Failures are logged and return {@code false} without interrupting screenshot saving.
 */
public final class NativeClipboard {

    private static final int CF_DIB = 8;
    private static final int GMEM_MOVEABLE = 0x0002;
    private static final int BITMAPINFOHEADER_SIZE = 40;
    private static final int BI_RGB = 0;
    private static final int WIN32_OPEN_RETRIES = 5;
    private static final long WIN32_OPEN_RETRY_MS = 15L;
    private static final long SUBPROCESS_TIMEOUT_SECONDS = 5L;

    // Lazily resolved Win32 function pointers (only initialized on Windows).
    private static volatile boolean win32Initialized = false;
    private static long fnOpenClipboard;
    private static long fnEmptyClipboard;
    private static long fnSetClipboardData;
    private static long fnCloseClipboard;
    private static long fnGlobalAlloc;
    private static long fnGlobalLock;
    private static long fnGlobalUnlock;
    private static long fnGlobalFree;

    private NativeClipboard() {
    }

    /**
     * Resolves the native Win32 {@code HWND} owner handle on the main/render thread before
     * dispatching a clipboard copy task to the background worker. Returns {@code 0L} on non-Windows
     * platforms or if the GLFW window handle is unavailable.
     */
    public static long resolveWin32OwnerHwnd() {
        if (!Platform.isWindows()) {
            return 0L;
        }
        long glfwWindow = Vulkan.window;
        if (glfwWindow == 0L) {
            return 0L;
        }
        try {
            return GLFWNativeWin32.glfwGetWin32Window(glfwWindow);
        } catch (Throwable t) {
            Initializer.LOGGER.warn("Failed to resolve Win32 HWND for clipboard ownership", t);
            return 0L;
        }
    }

    /**
     * Copies the screenshot to the native OS clipboard.
     *
     * @param image          top-down RGBA {@link NativeImage} (must still be open when called)
     * @param pngFile        saved PNG file on disk (used on macOS/Linux)
     * @param win32OwnerHwnd native Win32 {@code HWND} captured on the main thread (ignored on non-Windows)
     * @return {@code true} if the image was successfully placed on the clipboard
     */
    public static boolean copyImage(NativeImage image, File pngFile, long win32OwnerHwnd) {
        try {
            if (Platform.isWindows()) {
                return copyWindowsDib(image, win32OwnerHwnd);
            }
            if (Platform.isMacOS()) {
                return copyMacOsPng(pngFile);
            }
            if (Platform.isLinux()) {
                return copyLinuxPng(pngFile);
            }
        } catch (Throwable t) {
            Initializer.LOGGER.warn("Failed to copy screenshot to OS clipboard", t);
        }
        return false;
    }

    private static boolean ensureWin32Functions() {
        if (!win32Initialized) {
            synchronized (NativeClipboard.class) {
                if (!win32Initialized) {
                    try {
                        SharedLibrary user32 = User32.getLibrary();
                        SharedLibrary kernel32 = Kernel32.getLibrary();
                        fnOpenClipboard = user32.getFunctionAddress("OpenClipboard");
                        fnEmptyClipboard = user32.getFunctionAddress("EmptyClipboard");
                        fnSetClipboardData = user32.getFunctionAddress("SetClipboardData");
                        fnCloseClipboard = user32.getFunctionAddress("CloseClipboard");
                        fnGlobalAlloc = kernel32.getFunctionAddress("GlobalAlloc");
                        fnGlobalLock = kernel32.getFunctionAddress("GlobalLock");
                        fnGlobalUnlock = kernel32.getFunctionAddress("GlobalUnlock");
                        fnGlobalFree = kernel32.getFunctionAddress("GlobalFree");
                    } catch (Throwable t) {
                        Initializer.LOGGER.warn("Failed to resolve Win32 clipboard functions", t);
                    } finally {
                        win32Initialized = true;
                    }
                }
            }
        }
        return fnOpenClipboard != 0L
                && fnEmptyClipboard != 0L
                && fnSetClipboardData != 0L
                && fnCloseClipboard != 0L
                && fnGlobalAlloc != 0L
                && fnGlobalLock != 0L
                && fnGlobalUnlock != 0L
                && fnGlobalFree != 0L;
    }

    /**
     * Places a bottom-up 32-bit BGRA {@code CF_DIB} ({@code BITMAPINFOHEADER} + pixels) onto the
     * Windows clipboard via {@code user32.dll} and {@code kernel32.dll}.
     */
    private static boolean copyWindowsDib(NativeImage image, long ownerHwnd) {
        if (ownerHwnd == 0L) {
            // Microsoft docs: OpenClipboard(NULL) + EmptyClipboard() leaves no clipboard owner and
            // causes SetClipboardData() to fail after erasing existing clipboard contents.
            Initializer.LOGGER.warn("Skipping Windows clipboard copy: valid owner HWND unavailable");
            return false;
        }
        if (image == null || image.format() != NativeImage.Format.RGBA || !ensureWin32Functions()) {
            return false;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        long srcBase = image.getPointer();
        if (width <= 0 || height <= 0 || srcBase == 0L) {
            return false;
        }

        long pixelBytes = (long) width * (long) height * 4L;
        long totalBytes = BITMAPINFOHEADER_SIZE + pixelBytes;
        if (pixelBytes <= 0L || totalBytes > Integer.MAX_VALUE) {
            return false;
        }

        long hGlobal = JNI.invokePP(GMEM_MOVEABLE, totalBytes, fnGlobalAlloc);
        if (hGlobal == 0L) {
            Initializer.LOGGER.warn("Win32 GlobalAlloc failed for {}x{} clipboard DIB", width, height);
            return false;
        }

        boolean ownedByClipboard = false;
        try {
            long dstBase = JNI.invokePP(hGlobal, fnGlobalLock);
            if (dstBase == 0L) {
                Initializer.LOGGER.warn("Win32 GlobalLock failed for clipboard DIB");
                return false;
            }

            try {
                // 40-byte BITMAPINFOHEADER (little-endian, positive biHeight = bottom-up DIB).
                MemoryUtil.memPutInt(dstBase, BITMAPINFOHEADER_SIZE);        // biSize
                MemoryUtil.memPutInt(dstBase + 4L, width);                   // biWidth
                MemoryUtil.memPutInt(dstBase + 8L, height);                  // biHeight (bottom-up)
                MemoryUtil.memPutShort(dstBase + 12L, (short) 1);            // biPlanes
                MemoryUtil.memPutShort(dstBase + 14L, (short) 32);           // biBitCount
                MemoryUtil.memPutInt(dstBase + 16L, BI_RGB);                 // biCompression
                MemoryUtil.memPutInt(dstBase + 20L, (int) pixelBytes);       // biSizeImage
                MemoryUtil.memPutInt(dstBase + 24L, 0);                      // biXPelsPerMeter
                MemoryUtil.memPutInt(dstBase + 28L, 0);                      // biYPelsPerMeter
                MemoryUtil.memPutInt(dstBase + 32L, 0);                      // biClrUsed
                MemoryUtil.memPutInt(dstBase + 36L, 0);                      // biClrImportant

                long dstPixels = dstBase + BITMAPINFOHEADER_SIZE;
                long rowBytes = (long) width * 4L;
                for (int y = 0; y < height; y++) {
                    long srcRow = srcBase + (long) y * rowBytes;
                    long dstRow = dstPixels + (long) (height - 1 - y) * rowBytes;
                    for (int x = 0; x < width; x++) {
                        long off = (long) x << 2;
                        // NativeImage stores [R, G, B, A] -> little-endian int 0xAABBGGRR.
                        // Win32 32-bit BI_RGB DIB expects [B, G, R, 0xFF] -> little-endian int 0xFFRRGGBB.
                        int abgr = MemoryUtil.memGetInt(srcRow + off);
                        int bgra = 0xFF000000
                                | ((abgr & 0x000000FF) << 16)
                                | (abgr & 0x0000FF00)
                                | ((abgr >>> 16) & 0x000000FF);
                        MemoryUtil.memPutInt(dstRow + off, bgra);
                    }
                }
            } finally {
                JNI.invokePI(hGlobal, fnGlobalUnlock);
            }

            boolean opened = false;
            for (int attempt = 0; attempt < WIN32_OPEN_RETRIES; attempt++) {
                if (JNI.invokePI(ownerHwnd, fnOpenClipboard) != 0) {
                    opened = true;
                    break;
                }
                try {
                    Thread.sleep(WIN32_OPEN_RETRY_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            if (!opened) {
                Initializer.LOGGER.warn("Win32 OpenClipboard failed after {} attempts", WIN32_OPEN_RETRIES);
                return false;
            }

            try {
                if (JNI.invokeI(fnEmptyClipboard) == 0) {
                    Initializer.LOGGER.warn("Win32 EmptyClipboard failed");
                    return false;
                }
                long result = JNI.invokePP(CF_DIB, hGlobal, fnSetClipboardData);
                if (result == 0L) {
                    Initializer.LOGGER.warn("Win32 SetClipboardData(CF_DIB) failed");
                    return false;
                }
                // Ownership transferred to the Windows clipboard; MUST NOT call GlobalFree.
                ownedByClipboard = true;
                return true;
            } finally {
                JNI.invokeI(fnCloseClipboard);
            }
        } finally {
            if (!ownedByClipboard) {
                JNI.invokePP(hGlobal, fnGlobalFree);
            }
        }
    }

    /**
     * Copies the saved PNG file to the macOS pasteboard via {@code osascript} on the background
     * worker thread. Passing the path via {@code argv} avoids all shell/AppleScript escaping issues.
     */
    private static boolean copyMacOsPng(File pngFile) {
        if (pngFile == null || !pngFile.isFile()) {
            return false;
        }
        ProcessBuilder pb = new ProcessBuilder(
                "osascript",
                "-e", "on run argv",
                "-e", "set the clipboard to (read (POSIX file (item 1 of argv)) as \u00abclass PNGf\u00bb)",
                "-e", "end run",
                "--", pngFile.getAbsolutePath()
        );
        pb.environment().putIfAbsent("LC_CTYPE", "UTF-8");
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        return runSubprocess(pb, "osascript");
    }

    /**
     * Best-effort Linux clipboard copy using {@code wl-copy} (Wayland) or {@code xclip} (X11).
     */
    private static boolean copyLinuxPng(File pngFile) {
        if (pngFile == null || !pngFile.isFile()) {
            return false;
        }
        String waylandDisplay = System.getenv("WAYLAND_DISPLAY");
        if (waylandDisplay != null && !waylandDisplay.isEmpty()) {
            ProcessBuilder wlCopy = new ProcessBuilder("wl-copy", "--type", "image/png");
            wlCopy.redirectInput(pngFile);
            wlCopy.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            wlCopy.redirectError(ProcessBuilder.Redirect.DISCARD);
            if (runSubprocess(wlCopy, "wl-copy")) {
                return true;
            }
        }

        String x11Display = System.getenv("DISPLAY");
        if (x11Display != null && !x11Display.isEmpty()) {
            ProcessBuilder xclip = new ProcessBuilder(
                    "xclip", "-selection", "clipboard", "-t", "image/png", "-i", pngFile.getAbsolutePath());
            xclip.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            xclip.redirectError(ProcessBuilder.Redirect.DISCARD);
            if (runSubprocess(xclip, "xclip")) {
                return true;
            }
        }

        return false;
    }

    private static boolean runSubprocess(ProcessBuilder pb, String toolName) {
        Process process = null;
        try {
            process = pb.start();
            boolean finished = process.waitFor(SUBPROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                Initializer.LOGGER.warn("Clipboard helper '{}' timed out after {}s", toolName, SUBPROCESS_TIMEOUT_SECONDS);
                return false;
            }
            int exit = process.exitValue();
            if (exit != 0) {
                Initializer.LOGGER.debug("Clipboard helper '{}' exited with code {}", toolName, exit);
                return false;
            }
            return true;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return false;
        } catch (Exception e) {
            Initializer.LOGGER.debug("Clipboard helper '{}' unavailable: {}", toolName, e.getMessage());
            return false;
        }
    }
}
