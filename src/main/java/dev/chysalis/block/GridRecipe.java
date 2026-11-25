package dev.chysalis.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.Chysalis;
import dev.chysalis.api.GridSource;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A chiseled block described by a recipe instead of stored bits: an add-on's {@link GridSource} id,
 * materials and a few numbers (~40 bytes instead of ~1 KB). Used for world generation: thousands of
 * natural chiseled blocks per chunk stay as cheap to save, load and send as normal blocks. The first
 * edit by a player turns a recipe block into a normal chiseled block (the recipe is dropped), so
 * "still has its recipe" also means "untouched since world generation".
 *
 * <p>If the source isn't installed (add-on removed), the block shows its main material as a full block.
 */
public record GridRecipe(Identifier source, List<BlockState> materials, int[] params) {
    public static final Codec<GridRecipe> CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.fieldOf("src").forGetter(GridRecipe::source),
            BlockState.CODEC.listOf().fieldOf("m").forGetter(GridRecipe::materials),
            Codec.INT_STREAM.xmap(s -> s.toArray(), a -> Arrays.stream(a)).fieldOf("p").forGetter(GridRecipe::params)
    ).apply(i, GridRecipe::new));

    private static final Map<Identifier, GridSource> SOURCES = new ConcurrentHashMap<>();
    private static final Map<Identifier, java.util.function.BiFunction<List<BlockState>, int[], net.minecraft.world.phys.shapes.VoxelShape>> SHAPES = new ConcurrentHashMap<>();
    /** Sources with a client recipe renderer: their blocks hand the recipe (not bits) to the chunk mesher. */
    private static final java.util.Set<Identifier> RENDERED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void registerShape(Identifier id, java.util.function.BiFunction<List<BlockState>, int[], net.minecraft.world.phys.shapes.VoxelShape> shape) {
        SHAPES.put(id, shape);
    }

    public static void markRendered(Identifier id) {
        RENDERED.add(id);
    }

    public boolean rendered() {
        return RENDERED.contains(source);
    }

    /** Collision / outline shape straight from the recipe, or null (then it is built from the bits). */
    public net.minecraft.world.phys.shapes.VoxelShape shape() {
        var f = SHAPES.get(source);
        if (f == null) return null;
        try {
            return f.apply(materials, params);
        } catch (RuntimeException e) {
            Chysalis.LOG.error("Chysalis: recipe shape {} failed", source, e);
            return null;
        }
    }
    private static volatile boolean warnedMissing;

    public static void register(Identifier id, GridSource source) {
        SOURCES.put(id, source);
    }

    public BlockState mainMaterial() {
        return materials.isEmpty() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : materials.get(0);
    }

    /** Builds the bits (never null; falls back to a full block of the main material). */
    public VoxelGrid<BlockState> build() {
        GridSource s = SOURCES.get(source);
        if (s != null) {
            try {
                VoxelGrid<BlockState> g = s.build(materials, params);
                if (g != null && g.filledCount() > 0) return g;
            } catch (RuntimeException e) {
                Chysalis.LOG.error("Chysalis: grid source {} failed; showing a full block", source, e);
            }
        } else if (!warnedMissing) {
            warnedMissing = true;
            Chysalis.LOG.warn("Chysalis: grid source {} is not installed; recipe blocks show as full blocks", source);
        }
        return VoxelGrid.filled(mainMaterial());
    }
}
