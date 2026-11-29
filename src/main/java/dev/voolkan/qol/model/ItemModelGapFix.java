/*
 * voolkan: unofficial fork of VulkanMod (https://github.com/xCollateral/VulkanMod).
 * Licensed under the GNU LGPL-3.0.
 */
package dev.voolkan.qol.model;

import com.mojang.math.Quadrant;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Clean-room bake-time fix for sub-pixel hairline seams on 2D generated item models.
 * <p>
 * Runs strictly once during model baking ({@code 0.00 ms} per-frame render cost) and only
 * affects {@code ItemModelGenerator}-synthesized side strips—never custom JSON item models
 * or 3D block models.
 * <p>
 * Geometry strategy:
 * <ul>
 *   <li>Recess each exposed side strip slightly inward along its face normal (toward the
 *       opaque pixel interior), capped to a small fraction of the sprite's actual pixel size
 *       so HD / non-square sprites never invert or distort outer silhouettes.</li>
 *   <li>Expand depth ({@code Z}) by a tiny sub-texel margin around {@code [7.5, 8.5]} to
 *       seal seams at grazing viewing angles without z-fighting against perpendicular faces.</li>
 *   <li>Extend span endpoints only at concave inner corners so recessed perpendicular strips
 *       meet cleanly without overlapping coplanar neighbors along straight edges.</li>
 *   <li>Inset per-pixel side UVs cleanly using independent {@code width} and {@code height}
 *       scales (also fixing vanilla 1.21.11's swapped {@code xScale}/{@code yScale} UV axes on
 *       non-square sprites) and clamp strictly to {@code [0, 16]}.</li>
 * </ul>
 */
public final class ItemModelGapFix {

    private static final float MIN_Z = 7.5f;
    private static final float MAX_Z = 8.5f;

    /** Inward normal recess in 0..16 model units for standard 16x16 sprites. */
    private static final float BASE_RECESS = 0.007f;
    /** Cap recess to 8% of one sprite pixel so HD sprites (256x256+) can never invert. */
    private static final float MAX_PIXEL_RECESS_FRACTION = 0.08f;
    /** Tiny depth expansion around [7.5, 8.5] to seal seams at grazing angles. */
    private static final float BASE_Z_EXPAND = 0.002f;
    /** Texel-space UV inset (10% of one pixel) to prevent transparent neighbor bleed. */
    private static final float UV_INSET = 0.1f;

    private static final int BIT_UP = 1;
    private static final int BIT_DOWN = 1 << 1;
    private static final int BIT_LEFT = 1 << 2;
    private static final int BIT_RIGHT = 1 << 3;

    private ItemModelGapFix() {
    }

    /**
     * Generates gap-free side {@link BlockElement}s for a 2D item layer sprite.
     */
    public static List<BlockElement> createSideElements(SpriteContents sprite, String texture, int layerIndex) {
        int width = sprite.width();
        int height = sprite.height();
        if (width <= 0 || height <= 0) {
            return List.of();
        }

        byte[] mask = buildSideFaceMask(sprite, width, height);

        float xScale = 16.0f / width;
        float yScale = 16.0f / height;

        float recessX = Math.min(BASE_RECESS, xScale * MAX_PIXEL_RECESS_FRACTION);
        float recessY = Math.min(BASE_RECESS, yScale * MAX_PIXEL_RECESS_FRACTION);
        float zExpand = Math.min(BASE_Z_EXPAND, Math.min(recessX, recessY) * 0.5f);
        float minZ = MIN_Z - zExpand;
        float maxZ = MAX_Z + zExpand;

        List<BlockElement> elements = new ArrayList<>();

        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            float yTop = 16.0f - y * yScale;
            float yBot = 16.0f - (y + 1) * yScale;

            float vMinHoriz = clampUv((y + UV_INSET) * yScale);
            float vMaxHoriz = clampUv((y + 1.0f - UV_INSET) * yScale);
            // Vertical faces use inverted from.y > to.y winding in vanilla 1.21.11, so V is reversed.
            float vMinVert = vMaxHoriz;
            float vMaxVert = vMinHoriz;

            for (int x = 0; x < width; x++) {
                int bits = mask[rowOffset + x] & 0xFF;
                if (bits == 0) {
                    continue;
                }

                float xLeft = x * xScale;
                float xRight = (x + 1) * xScale;

                float uMin = clampUv((x + UV_INSET) * xScale);
                float uMax = clampUv((x + 1.0f - UV_INSET) * xScale);

                if ((bits & BIT_UP) != 0) {
                    float yPlane = yTop - recessY;
                    float x0 = hasFace(mask, width, height, x - 1, y - 1, BIT_RIGHT) ? xLeft - recessX : xLeft;
                    float x1 = hasFace(mask, width, height, x + 1, y - 1, BIT_LEFT) ? xRight + recessX : xRight;
                    BlockElementFace.UVs uvs = new BlockElementFace.UVs(uMin, vMinHoriz, uMax, vMaxHoriz);
                    Map<Direction, BlockElementFace> faces = Map.of(
                            Direction.UP,
                            new BlockElementFace(null, layerIndex, texture, uvs, Quadrant.R0)
                    );
                    elements.add(new BlockElement(
                            new Vector3f(x0, yPlane, minZ),
                            new Vector3f(x1, yPlane, maxZ),
                            faces
                    ));
                }

                if ((bits & BIT_DOWN) != 0) {
                    float yPlane = yBot + recessY;
                    float x0 = hasFace(mask, width, height, x - 1, y + 1, BIT_RIGHT) ? xLeft - recessX : xLeft;
                    float x1 = hasFace(mask, width, height, x + 1, y + 1, BIT_LEFT) ? xRight + recessX : xRight;
                    BlockElementFace.UVs uvs = new BlockElementFace.UVs(uMin, vMinHoriz, uMax, vMaxHoriz);
                    Map<Direction, BlockElementFace> faces = Map.of(
                            Direction.DOWN,
                            new BlockElementFace(null, layerIndex, texture, uvs, Quadrant.R0)
                    );
                    elements.add(new BlockElement(
                            new Vector3f(x0, yPlane, minZ),
                            new Vector3f(x1, yPlane, maxZ),
                            faces
                    ));
                }

                if ((bits & BIT_LEFT) != 0) {
                    float xPlane = xLeft + recessX;
                    // Preserve vanilla 1.21.11 from.y > to.y winding so Direction.EAST flips to outward -X.
                    float y0 = hasFace(mask, width, height, x - 1, y - 1, BIT_DOWN) ? yTop + recessY : yTop;
                    float y1 = hasFace(mask, width, height, x - 1, y + 1, BIT_UP) ? yBot - recessY : yBot;
                    BlockElementFace.UVs uvs = new BlockElementFace.UVs(uMin, vMinVert, uMax, vMaxVert);
                    Map<Direction, BlockElementFace> faces = Map.of(
                            Direction.EAST,
                            new BlockElementFace(null, layerIndex, texture, uvs, Quadrant.R0)
                    );
                    elements.add(new BlockElement(
                            new Vector3f(xPlane, y0, minZ),
                            new Vector3f(xPlane, y1, maxZ),
                            faces
                    ));
                }

                if ((bits & BIT_RIGHT) != 0) {
                    float xPlane = xRight - recessX;
                    // Preserve vanilla 1.21.11 from.y > to.y winding so Direction.WEST flips to outward +X.
                    float y0 = hasFace(mask, width, height, x + 1, y - 1, BIT_DOWN) ? yTop + recessY : yTop;
                    float y1 = hasFace(mask, width, height, x + 1, y + 1, BIT_UP) ? yBot - recessY : yBot;
                    BlockElementFace.UVs uvs = new BlockElementFace.UVs(uMin, vMinVert, uMax, vMaxVert);
                    Map<Direction, BlockElementFace> faces = Map.of(
                            Direction.WEST,
                            new BlockElementFace(null, layerIndex, texture, uvs, Quadrant.R0)
                    );
                    elements.add(new BlockElement(
                            new Vector3f(xPlane, y0, minZ),
                            new Vector3f(xPlane, y1, maxZ),
                            faces
                    ));
                }
            }
        }

        return elements;
    }

    private static byte[] buildSideFaceMask(SpriteContents sprite, int width, int height) {
        byte[] mask = new byte[width * height];
        sprite.getUniqueFrames().forEach(frame -> {
            for (int y = 0; y < height; y++) {
                int rowOffset = y * width;
                for (int x = 0; x < width; x++) {
                    if (isTransparent(sprite, frame, x, y, width, height)) {
                        continue;
                    }
                    int bits = mask[rowOffset + x] & 0xFF;
                    if (isTransparent(sprite, frame, x, y - 1, width, height)) {
                        bits |= BIT_UP;
                    }
                    if (isTransparent(sprite, frame, x, y + 1, width, height)) {
                        bits |= BIT_DOWN;
                    }
                    if (isTransparent(sprite, frame, x - 1, y, width, height)) {
                        bits |= BIT_LEFT;
                    }
                    if (isTransparent(sprite, frame, x + 1, y, width, height)) {
                        bits |= BIT_RIGHT;
                    }
                    mask[rowOffset + x] = (byte) bits;
                }
            }
        });
        return mask;
    }

    private static boolean isTransparent(SpriteContents sprite, int frame, int x, int y, int width, int height) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return true;
        }
        return sprite.isTransparent(frame, x, y);
    }

    private static boolean hasFace(byte[] mask, int width, int height, int x, int y, int bit) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return false;
        }
        return (mask[y * width + x] & bit) != 0;
    }

    private static float clampUv(float value) {
        return Math.max(0.0f, Math.min(16.0f, value));
    }
}
