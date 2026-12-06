package dev.chysalis.voxel;

/**
 * Texture style of a group of bits (stored per palette entry, see {@link VoxelGrid#style}):
 * bits 0-2 the frame mode, bits 3-4 the texture rotation in quarter turns.
 */
public final class TextureStyle {
    private TextureStyle() {}

    /** Use the material's setting (glass: the client's glass frame setting; others: block grid). */
    public static final int DEFAULT = 0;
    /** The texture's border runs around each connected flat region, across blocks. */
    public static final int OUTLINE = 1;
    /** The border runs around each region, but stops at every block border. */
    public static final int PER_BLOCK = 2;
    /** Vanilla: the texture is laid on the block grid (borders where the block's texture has them). */
    public static final int GRID = 3;
    /** No border at all: only the inside of the texture is used. */
    public static final int NONE = 4;
    /**
     * Like OUTLINE on top and bottom faces; side faces only get the border along their top and bottom edges
     * (no vertical rims at corners and ends), so stacked layers read as bands.
     */
    public static final int BANDS = 5;
    public static final int MODES = 6;

    public static int mode(int style) {
        return Math.min(style & 7, MODES - 1);
    }

    public static int rotation(int style) {
        return (style >> 3) & 3;
    }

    public static int of(int mode, int rotation) {
        return (Math.floorMod(mode, MODES) & 7) | (Math.floorMod(rotation, 4) << 3);
    }
}
