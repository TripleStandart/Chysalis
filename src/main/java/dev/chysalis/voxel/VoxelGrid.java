package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A chiseled block's data: a palette of materials plus 4096 palette indices (0 = empty).
 * Port of the data part of {@code voxel.lua}. Generic over the material type so it can be
 * tested without Minecraft (the mod uses {@code BlockState}).
 *
 * <p>Mutable; callers that share instances across threads must copy first.
 */
public final class VoxelGrid<T> {
    private final List<T> palette;
    private final byte[] vox;
    /**
     * Texture style per palette entry (same order as the palette; missing = 0): bits 0-2 frame mode, bits 3-4
     * texture rotation (see {@link TextureStyle}). The same material may appear twice with different styles.
     */
    private byte[] styles = new byte[0];

    private VoxelGrid(List<T> palette, byte[] vox) {
        this.palette = palette;
        this.vox = vox;
    }

    public static <T> VoxelGrid<T> empty() {
        return new VoxelGrid<>(new ArrayList<>(), new byte[Voxels.SIZE]);
    }

    public static <T> VoxelGrid<T> filled(T material) {
        VoxelGrid<T> g = empty();
        g.palette.add(Objects.requireNonNull(material));
        Arrays.fill(g.vox, (byte) 1);
        return g;
    }

    /** Builds a grid from raw data. Indices outside the palette are cleared. */
    public static <T> VoxelGrid<T> of(List<T> palette, byte[] vox) {
        if (vox.length != Voxels.SIZE) throw new IllegalArgumentException("need " + Voxels.SIZE + " voxels");
        List<T> pal = new ArrayList<>(palette.subList(0, Math.min(palette.size(), Voxels.MAX_PALETTE)));
        byte[] v = vox.clone();
        for (int i = 0; i < v.length; i++) {
            if ((v[i] & 0xFF) > pal.size()) v[i] = 0;
        }
        return new VoxelGrid<>(pal, v);
    }

    /** Texture style of a 1-based palette index (0 = default). */
    public int style(int paletteIndex) {
        int i = paletteIndex - 1;
        return i >= 0 && i < styles.length ? styles[i] & 0xFF : 0;
    }

    public boolean hasStyles() {
        for (byte b : styles) if (b != 0) return true;
        return false;
    }

    /** Styles of all palette entries, one byte each. */
    public byte[] styles() {
        byte[] out = new byte[palette.size()];
        for (int i = 0; i < out.length; i++) out[i] = (byte) style(i + 1);
        return out;
    }

    /** As {@link #of}, with a style per palette entry (null / short = default). */
    public static <T> VoxelGrid<T> of(List<T> palette, byte[] styles, byte[] vox) {
        VoxelGrid<T> g = of(palette, vox);
        if (styles != null) g.styles = Arrays.copyOf(styles, g.palette.size());
        return g;
    }

    /** Same palette and styles, other voxels. */
    public VoxelGrid<T> withVoxels(byte[] newVox) {
        return of(palette, styles(), newVox);
    }

    /** 1-based palette index of (material, style), adding it if needed; -1 if the palette is full. */
    public int materialIndex(T material, int style) {
        for (int i = 0; i < palette.size(); i++) {
            if (palette.get(i).equals(material) && style(i + 1) == style) return i + 1;
        }
        if (palette.size() >= Voxels.MAX_PALETTE) return -1;
        palette.add(material);
        styles = Arrays.copyOf(styles, palette.size());
        styles[palette.size() - 1] = (byte) style;
        return palette.size();
    }

    public VoxelGrid<T> copy() {
        VoxelGrid<T> g = new VoxelGrid<>(new ArrayList<>(palette), vox.clone());
        g.styles = styles.clone();
        return g;
    }

    public List<T> palette() { return Collections.unmodifiableList(palette); }

    /** Direct access to the voxel array (palette indices, unsigned). Do not keep references. */
    public byte[] raw() { return vox; }

    public int get(int index) { return vox[index] & 0xFF; }

    public int get(int x, int y, int z) { return get(Voxels.index(x, y, z)); }

    public void set(int index, int paletteIndex) { vox[index] = (byte) paletteIndex; }

    public boolean isEmpty(int index) { return vox[index] == 0; }

    /** Material at a voxel, or null if empty. */
    public T material(int index) {
        int m = get(index);
        return m == 0 ? null : palette.get(m - 1);
    }

    /** 1-based palette index of {@code material}, adding it if needed; -1 if the palette is full. */
    public int materialIndex(T material) {
        return materialIndex(material, 0);
    }

    public void replaceVoxels(byte[] newVox) {
        if (newVox.length != Voxels.SIZE) throw new IllegalArgumentException();
        System.arraycopy(newVox, 0, vox, 0, Voxels.SIZE);
    }

    public int filledCount() {
        int n = 0;
        for (byte b : vox) if (b != 0) n++;
        return n;
    }

    /**
     * Drops unused palette entries and remaps indices (port of {@code V.normalize}).
     * @return the number of filled voxels
     */
    public int normalize() {
        int[] counts = new int[palette.size() + 1];
        int filled = 0;
        for (byte b : vox) {
            int m = b & 0xFF;
            if (m != 0) { counts[m]++; filled++; }
        }
        int[] remap = new int[palette.size() + 1];
        List<T> newPal = new ArrayList<>();
        byte[] newStyles = new byte[palette.size()];
        for (int i = 1; i <= palette.size(); i++) {
            if (counts[i] > 0) {
                newStyles[newPal.size()] = (byte) style(i);
                newPal.add(palette.get(i - 1));
                remap[i] = newPal.size();
            }
        }
        styles = Arrays.copyOf(newStyles, newPal.size());
        for (int i = 0; i < vox.length; i++) {
            int m = vox[i] & 0xFF;
            if (m != 0) vox[i] = (byte) remap[m];
        }
        palette.clear();
        palette.addAll(newPal);
        return filled;
    }

    /**
     * A copy with every material passed through f (equal results are merged into one palette entry).
     * Returns this grid itself when f changes nothing.
     */
    public VoxelGrid<T> mapMaterials(java.util.function.UnaryOperator<T> f) {
        boolean changed = false;
        List<T> mapped = new ArrayList<>(palette.size());
        for (T t : palette) {
            T m = f.apply(t);
            changed |= m != t;
            mapped.add(m);
        }
        if (!changed) return this;
        List<T> pal = new ArrayList<>();
        List<Integer> st = new ArrayList<>();
        int[] remap = new int[palette.size() + 1];
        for (int i = 0; i < mapped.size(); i++) {
            int at = -1;
            for (int k = 0; k < pal.size(); k++) {
                if (pal.get(k).equals(mapped.get(i)) && st.get(k) == style(i + 1)) { at = k; break; }
            }
            if (at < 0) {
                pal.add(mapped.get(i));
                st.add(style(i + 1));
                at = pal.size() - 1;
            }
            remap[i + 1] = at + 1;
        }
        byte[] v = vox.clone();
        for (int i = 0; i < v.length; i++) {
            int m = v[i] & 0xFF;
            if (m != 0) v[i] = (byte) remap[m];
        }
        byte[] sb = new byte[st.size()];
        for (int i = 0; i < sb.length; i++) sb[i] = (byte) (int) st.get(i);
        return of(pal, sb, v);
    }

    /** If every voxel is filled with one material, that material; else null. Call after {@link #normalize()}. */
    public T uniformMaterial() {
        if (palette.size() != 1) return null;
        for (byte b : vox) if (b == 0) return null;
        return palette.get(0);
    }

    /** Most frequent material, or null if empty (ties: lowest palette index). */
    public T dominantMaterial() {
        int[] counts = new int[palette.size() + 1];
        for (byte b : vox) counts[b & 0xFF]++;
        int best = 0, bestN = 0;
        for (int i = 1; i < counts.length; i++) {
            if (counts[i] > bestN) { best = i; bestN = counts[i]; }
        }
        return best == 0 ? null : palette.get(best - 1);
    }

    /** Number of voxels per 1-based palette index (index 0 = empty count). */
    public int[] counts() {
        int[] counts = new int[palette.size() + 1];
        for (byte b : vox) counts[b & 0xFF]++;
        return counts;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof VoxelGrid<?> g && palette.equals(g.palette) && Arrays.equals(vox, g.vox)
                && Arrays.equals(styles(), g.styles());
    }

    @Override
    public int hashCode() {
        return 31 * (31 * palette.hashCode() + Arrays.hashCode(vox)) + (hasStyles() ? Arrays.hashCode(styles()) : 0);
    }
}
