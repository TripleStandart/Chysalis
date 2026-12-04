package dev.chysalis.logic;

import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Slabs and stairs are made of their full block: chiseling one gives bits of the full block, and bits of
 * a full block carved (or built) into a slab or stair shape turn into that slab / stair. The pairs are
 * found by name (x_slab / x_stairs to x, x_planks, xs, x_block), which covers vanilla and most mods.
 */
public final class Variants {
    private Variants() {}

    private record Partials(List<BlockState> states, List<byte[]> masks) {}

    private static volatile Map<Block, Block> baseOf;
    private static volatile Map<Block, List<Block>> partialsOf;
    private static final Map<Block, Partials> MASKS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The full block a slab or stair is made of (default state), or null. */
    public static BlockState base(BlockState state) {
        Block b = maps().get(state.getBlock());
        return b == null ? null : b.defaultBlockState();
    }

    /** state, or its full block if it is a slab / stair. */
    public static BlockState material(BlockState state) {
        BlockState b = base(state);
        return b == null ? state : b;
    }

    /**
     * The slab or stair (state) of this full block whose shape is exactly these voxels, or null.
     * Not waterlogged.
     */
    public static BlockState shaped(BlockState full, byte[] raw) {
        maps();
        List<Block> parts = partialsOf.get(full.getBlock());
        if (parts == null) return null;
        for (Block p : parts) {
            Partials ps = MASKS.computeIfAbsent(p, Variants::masksOf);
            for (int i = 0; i < ps.states().size(); i++) {
                if (same(ps.masks().get(i), raw)) return ps.states().get(i);
            }
        }
        return null;
    }

    private static boolean same(byte[] mask, byte[] raw) {
        for (int i = 0; i < Voxels.SIZE; i++) if ((mask[i] != 0) != (raw[i] != 0)) return false;
        return true;
    }

    private static Partials masksOf(Block block) {
        List<BlockState> states = new ArrayList<>();
        List<byte[]> masks = new ArrayList<>();
        List<byte[]> seen = new ArrayList<>();
        for (BlockState s : block.getStateDefinition().getPossibleStates()) {
            if (s.hasProperty(BlockStateProperties.WATERLOGGED) && s.getValue(BlockStateProperties.WATERLOGGED)) continue;
            if (s.hasProperty(SlabBlock.TYPE) && s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) continue;
            byte[] m;
            try {
                m = ChiselRules.shapeMask(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, s);
            } catch (RuntimeException e) {
                continue;
            }
            boolean dup = false;
            for (byte[] o : seen) if (Arrays.equals(o, m)) { dup = true; break; }
            if (dup) continue;
            seen.add(m);
            states.add(s);
            masks.add(m);
        }
        return new Partials(states, masks);
    }

    private static Map<Block, Block> maps() {
        Map<Block, Block> m = baseOf;
        if (m != null) return m;
        synchronized (Variants.class) {
            if (baseOf != null) return baseOf;
            Map<Block, Block> base = new HashMap<>();
            Map<Block, List<Block>> parts = new HashMap<>();
            for (Block b : BuiltInRegistries.BLOCK) {
                if (!(b instanceof SlabBlock) && !(b instanceof StairBlock)) continue;
                Identifier id = BuiltInRegistries.BLOCK.getKey(b);
                String path = id.getPath();
                String stem = path.endsWith("_slab") ? path.substring(0, path.length() - 5)
                        : path.endsWith("_stairs") ? path.substring(0, path.length() - 7) : null;
                if (stem == null) continue;
                Block full = find(id.getNamespace(), stem);
                if (full == null) continue;
                base.put(b, full);
                parts.computeIfAbsent(full, k -> new ArrayList<>()).add(b);
            }
            partialsOf = parts;
            baseOf = base;
            return base;
        }
    }

    private static Block find(String ns, String stem) {
        for (String c : new String[]{stem, stem + "_planks", stem + "s", stem + "_block", stem.replace("_brick", "_bricks"),
                stem.replace("_tile", "_tiles")}) {
            for (String n : new String[]{ns, "minecraft"}) {
                Identifier id = Identifier.tryBuild(n, c);
                if (id == null) continue;
                var b = BuiltInRegistries.BLOCK.getOptional(id);
                if (b.isPresent() && b.get() != Blocks.AIR && full(b.get())) return b.get();
            }
        }
        return null;
    }

    private static boolean full(Block b) {
        try {
            BlockState s = b.defaultBlockState();
            return Block.isShapeFullBlock(s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
