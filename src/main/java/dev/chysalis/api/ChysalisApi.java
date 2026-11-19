package dev.chysalis.api;

import dev.chysalis.Chysalis;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.logic.ChiselOps;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public, stable entry point for add-ons (both sides). Everything outside {@code dev.chysalis.api} and
 * {@link VoxelGrid} / {@link Voxels} is internal and may change in any release.
 *
 * <p>Compatibility promise: methods here keep their names and meaning within an API {@link #VERSION};
 * additions bump the minor Chysalis version, a breaking change bumps {@code VERSION}. Check it at start-up
 * if you need a feature added later ({@code ChysalisApi.VERSION >= 2}).
 *
 * <p>Voxel coordinates: 16 x 16 x 16 per block, index via {@link Voxels#index(int, int, int)}, x = east,
 * y = up, z = south, world-oriented (the grid of a placed block is already in world orientation).
 */
public final class ChysalisApi {
    /** API level. 1 = Chysalis 0.3.0. */
    public static final int VERSION = 1;

    /** Every Chysalis block whose shape is carved (chiseled and shaped blocks). Data-pack extendable. */
    public static final TagKey<Block> CARVED = TagKey.create(Registries.BLOCK, Chysalis.id("carved"));

    /**
     * Save / network format of a voxel grid (the same Chysalis uses for chiseled blocks and items), for
     * add-on data components and block entities. Stable: worlds saved with it keep loading.
     * @since 0.3.1
     */
    public static final com.mojang.serialization.Codec<VoxelGrid<BlockState>> GRID_CODEC = dev.chysalis.block.ChiselCodecs.GRID;

    /** Network form of {@link #GRID_CODEC}. @since 0.3.1 */
    public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, VoxelGrid<BlockState>> GRID_STREAM_CODEC =
            dev.chysalis.block.ChiselCodecs.GRID_STREAM;

    private ChysalisApi() {}

    // ---- what a block is -------------------------------------------------------------------------

    /** A chiseled (voxel) block. */
    public static boolean isChiseled(BlockState state) {
        return ChiselRules.isChiseled(state);
    }

    /** A smooth shaped block (Block Shaper). */
    public static boolean isShaped(BlockState state) {
        return ChiselRules.isShaped(state);
    }

    /** Chiseled or shaped. */
    public static boolean isCarved(BlockState state) {
        return isChiseled(state) || isShaped(state);
    }

    /**
     * Why a plain block can't be chiseled, or null if it can (same rules and deny lists as the tools).
     * allowPartial accepts slabs, stairs and other box-shaped partial blocks (what the Chisel accepts).
     */
    public static @Nullable Component whyNotChiselable(BlockGetter level, BlockPos pos, BlockState state, boolean allowPartial) {
        return ChiselRules.whyNot(level, pos, state, allowPartial);
    }

    // ---- reading and writing bits ----------------------------------------------------------------

    /**
     * A copy of the block's voxels: the grid of a chiseled block, a plain chiselable block as its
     * full (or, with allowPartial, partial) grid, otherwise null. Changing the copy changes nothing.
     */
    public static @Nullable VoxelGrid<BlockState> readBits(Level level, BlockPos pos, boolean allowPartial) {
        return ChiselOps.read(level, pos, allowPartial);
    }

    /**
     * Stores voxels at pos (server side): an empty grid becomes air, a grid that is exactly a plain
     * block becomes that block again, anything else a chiseled block. Does not pay or hand out bits.
     */
    public static void writeBits(Level level, BlockPos pos, VoxelGrid<BlockState> grid) {
        ChiselOps.write(level, pos, grid.copy());
    }

    /**
     * Runs an action for a player with Chysalis' safety net: if it throws, it is cancelled, logged and
     * the player told, and the material goes on the deny list. Use it around your own tool actions.
     */
    public static void runGuarded(ServerPlayer player, BlockPos pos, Runnable action) {
        ChiselRules.runAs(player, pos, action);
    }

    // ---- materials -------------------------------------------------------------------------------

    /**
     * The main material of a carved block (most bits of a chiseled block, the material of a shaped
     * block), null for anything else. Works on both sides (client block entities are synced).
     */
    public static @Nullable BlockState mainMaterial(BlockGetter level, BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if (be instanceof ChiseledBlockEntity c) return c.gridView().dominantMaterial();
        if (be instanceof ShapedBlockEntity s && s.data() != null) return s.data().material();
        return null;
    }

    /** Material of one voxel of a chiseled block (null: empty or not chiseled). */
    public static @Nullable BlockState materialAt(BlockGetter level, BlockPos pos, int x, int y, int z) {
        if (!Voxels.inside(x, y, z)) return null;
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity c ? c.gridView().material(Voxels.index(x, y, z)) : null;
    }

    /** Bits per material of a chiseled block, largest first (empty map for anything else). */
    public static Map<BlockState, Integer> bitCounts(BlockGetter level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ChiseledBlockEntity c)) return Collections.emptyMap();
        VoxelGrid<BlockState> g = c.gridView();
        int[] counts = g.counts();
        Map<BlockState, Integer> out = new LinkedHashMap<>();
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 1; i < counts.length; i++) if (counts[i] > 0) order.add(i);
        order.sort((a, b) -> counts[b] - counts[a]);
        for (int i : order) out.put(g.palette().get(i - 1), counts[i]);
        return out;
    }

    // ---- bits in the player's inventory (0.3.4) --------------------------------------------------

    /**
     * Whether actions cost / give bits for this player (survival with bit drops on; false in creative or
     * with drop_bits=false). Check it before {@link #missingBits} / {@link #takeBits} / {@link #giveBits}.
     * @since 0.3.4
     */
    public static boolean paysBits(net.minecraft.world.entity.player.Player player) {
        return dev.chysalis.logic.BitInventory.pays(player);
    }

    /** Bits of a material the player carries (inventory and bit bags). @since 0.3.4 */
    public static int bitsCarried(net.minecraft.world.entity.player.Player player, BlockState material) {
        return dev.chysalis.logic.BitInventory.count(player, material);
    }

    /**
     * A message like Chysalis' own "Need N more bits of X" if the player lacks any of the bits, else null.
     * @since 0.3.4
     */
    public static @Nullable Component missingBits(net.minecraft.world.entity.player.Player player, Map<BlockState, Integer> cost) {
        for (var e : cost.entrySet()) {
            int have = bitsCarried(player, e.getKey());
            if (have < e.getValue()) {
                return Component.translatable("chysalis.msg.need_more", e.getValue() - have, e.getKey().getBlock().getName());
            }
        }
        return null;
    }

    /** Takes bits from the inventory and bags (check {@link #missingBits} first). @since 0.3.4 */
    public static void takeBits(net.minecraft.world.entity.player.Player player, Map<BlockState, Integer> cost) {
        for (var e : cost.entrySet()) dev.chysalis.logic.BitInventory.take(player, e.getKey(), e.getValue());
    }

    /** Gives bits (bags first, then inventory, the rest dropped). @since 0.3.4 */
    public static void giveBits(net.minecraft.world.entity.player.Player player, Map<BlockState, Integer> bits) {
        dev.chysalis.logic.BitInventory.give(player, bits);
    }
}
