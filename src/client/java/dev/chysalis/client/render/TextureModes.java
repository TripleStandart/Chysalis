package dev.chysalis.client.render;

import dev.chysalis.client.ClientBrush;
import dev.chysalis.voxel.TextureStyle;
import dev.chysalis.voxel.VoxelGrid;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How each material's texture is laid on carved bits when the bits themselves have no style (set in game,
 * per material, from the Bit Bag screen; saved in {@code config/chysalis-textures.properties}).
 * Glass without an entry follows the old glass frame setting; everything else defaults to the block grid.
 */
public final class TextureModes {
    private TextureModes() {}

    private static final Map<String, Integer> MODES = new ConcurrentHashMap<>();
    private static volatile boolean loaded;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("chysalis-textures.properties");
    }

    private static void load() {
        if (loaded) return;
        synchronized (TextureModes.class) {
            if (loaded) return;
            Path f = file();
            if (Files.exists(f)) {
                Properties p = new Properties();
                try (Reader r = Files.newBufferedReader(f)) {
                    p.load(r);
                    for (String k : p.stringPropertyNames()) {
                        try {
                            MODES.put(k, Math.floorMod(Integer.parseInt(p.getProperty(k).trim()), TextureStyle.MODES));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                } catch (IOException ignored) {
                }
            }
            loaded = true;
        }
    }

    private static void save() {
        Properties p = new Properties();
        MODES.forEach((k, v) -> p.setProperty(k, Integer.toString(v)));
        try (Writer w = Files.newBufferedWriter(file())) {
            p.store(w, "Chysalis: texture mode per material (1 outline, 2 per block, 3 block grid, 4 no rims)");
        } catch (IOException ignored) {
        }
    }

    private static String key(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    /** The material's own setting, DEFAULT if none was chosen. */
    public static int chosen(BlockState material) {
        load();
        return MODES.getOrDefault(key(material), TextureStyle.DEFAULT);
    }

    /** Sets (DEFAULT clears) the material's mode and redraws chiseled blocks. */
    public static void choose(BlockState material, int mode) {
        load();
        if (mode == TextureStyle.DEFAULT) MODES.remove(key(material));
        else MODES.put(key(material), mode);
        save();
        BakedShape.clearCache();
        ItemPreviews.clearCache();
        dev.chysalis.client.ClientCompat.reloadChunks();
    }

    /** What DEFAULT means for this material. */
    public static int fallback(BlockState material) {
        int c = chosen(material);
        if (c != TextureStyle.DEFAULT) return c;
        if (MaterialAppearance.framed(material)) {
            return switch (ClientBrush.glassFrames) {
                case 1 -> TextureStyle.PER_BLOCK;
                case 2 -> TextureStyle.GRID;
                case 3 -> TextureStyle.NONE;
                default -> TextureStyle.OUTLINE;
            };
        }
        return TextureStyle.GRID;
    }

    /** Effective frame mode per 1-based palette index (index 0 unused). */
    public static int[] modes(VoxelGrid<BlockState> grid) {
        int n = grid.palette().size();
        int[] out = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            int m = TextureStyle.mode(grid.style(i));
            out[i] = m == TextureStyle.DEFAULT ? fallback(grid.palette().get(i - 1)) : m;
        }
        return out;
    }

    /** True if some bits join their texture border with the neighbouring blocks (the mesh depends on them). */
    public static boolean outlines(VoxelGrid<BlockState> grid) {
        int[] m = modes(grid);
        for (int i = 1; i < m.length; i++) if (m[i] == TextureStyle.OUTLINE) return true;
        return false;
    }

    /** Turns texture coordinates (corners in 0..1) by quarter turns around the texture's centre. */
    public static void rotate(float[][] tex, int quarters) {
        for (int q = 0; q < (quarters & 3); q++) {
            for (float[] t : tex) {
                float a = t[0], b = t[1];
                t[0] = 1 - b;
                t[1] = a;
            }
        }
    }
}
