package dev.chysalis.logic;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.voxel.ShapeExpr;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bit accounting of the Block Shaper, shared by the server (paying) and the shape menu (hover info).
 * Every block form is worth a number of bits of its material: a full block 4096, a chiseled block its
 * voxels, a stepped shape its voxels, a smooth shape the voxels of its finest stepped form when
 * {@link ChysalisConfig#shapesUseBits} is on and a whole block (so smooth shapes are free) when off.
 * Going from one form to another costs or refunds the difference.
 */
public final class ShapeTrade {
    /** What a block is made of right now. shapedId != null for a smooth shaped block. */
    public record Source(BlockState main, Map<BlockState, Integer> counts, boolean chiseled, String shapedId) {
        public int mainCount() { return counts.getOrDefault(main, 0); }
    }

    private static final Map<String, Integer> SHAPE_VOXELS = new ConcurrentHashMap<>();

    private ShapeTrade() {}

    /** Voxels of a shape's finest stepped form (orientation independent count). */
    public static int shapeVoxels(String id) {
        return SHAPE_VOXELS.computeIfAbsent(id, k -> {
            ShapeExpr.Shape s = ShapeExpr.get(k);
            if (s == null) return Voxels.SIZE;
            int n = 0;
            for (byte b : ShapeExpr.oriented(s, 0, false, 1)) n += b;
            return n;
        });
    }

    /** Bits a smooth shape is worth under the current setting. */
    public static int smoothValue(String id) {
        return ChysalisConfig.shapesUseBits ? shapeVoxels(id) : Voxels.SIZE;
    }

    /** Bits the target form holds: smooth shape value, or the voxels of the oriented stepped mask. */
    public static int targetCount(String id, boolean smooth, int turn, boolean flip) {
        if (id.equals("full")) return Voxels.SIZE;
        ShapeExpr.Shape s = ShapeExpr.get(id);
        if (s == null) return Voxels.SIZE;
        if (smooth && s.smooth()) return smoothValue(id);
        int n = 0;
        for (byte b : ShapeExpr.oriented(s, turn, flip, ChysalisConfig.shaperDetail)) n += b;
        return n;
    }

    /** The block as shaper input, or null when the shaper cannot work on it. */
    public static Source source(Level level, BlockPos pos, BlockState state) {
        if (ChiselRules.isShaped(state) && level.getBlockEntity(pos) instanceof ShapedBlockEntity be && be.data() != null) {
            BlockState mat = be.data().material();
            return new Source(mat, Map.of(mat, smoothValue(be.data().shape())), false, be.data().shape());
        }
        if (ChiselRules.isChiseled(state) && level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) {
            VoxelGrid<BlockState> g = be.gridView();
            BlockState main = g.dominantMaterial();
            if (main == null) return null;
            int[] counts = g.counts();
            Map<BlockState, Integer> out = new LinkedHashMap<>();
            for (int i = 1; i < counts.length; i++) if (counts[i] > 0) out.put(g.palette().get(i - 1), counts[i]);
            return new Source(main, out, true, null);
        }
        if (ChiselRules.whyNot(level, pos, state, true) != null || !ChiselRules.isFull(level, pos, state)) return null;
        return new Source(state, Map.of(state, Voxels.SIZE), false, null);
    }

    /** Main-material bits the change costs (> 0) or refunds (< 0). */
    public static int mainDelta(Source s, int target) {
        return target - s.mainCount();
    }

    /** Other materials of a mixed chiseled block, refunded when it is shaped. */
    public static Map<BlockState, Integer> others(Source s) {
        Map<BlockState, Integer> out = new LinkedHashMap<>(s.counts());
        out.remove(s.main());
        return out;
    }
}
