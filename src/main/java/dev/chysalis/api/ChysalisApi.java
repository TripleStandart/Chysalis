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
        if (be instanceof ChiseledBlockEntity c) return c.mainMaterial();
        if (be instanceof ShapedBlockEntity s && s.data() != null) return s.data().material();
        if (be instanceof BitHolder h) return largest(h.chysalisBits());
        return null;
    }

    private static @Nullable BlockState largest(Map<BlockState, Integer> bits) {
        BlockState best = null;
        int n = 0;
        for (var e : bits.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }

    private static Map<BlockState, Integer> sorted(Map<BlockState, Integer> bits) {
        java.util.List<Map.Entry<BlockState, Integer>> l = new java.util.ArrayList<>(bits.entrySet());
        l.removeIf(e -> e.getValue() <= 0);
        l.sort((a, b) -> b.getValue() - a.getValue());
        Map<BlockState, Integer> out = new LinkedHashMap<>();
        for (var e : l) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** Material of one voxel of a chiseled block (null: empty or not chiseled). */
    public static @Nullable BlockState materialAt(BlockGetter level, BlockPos pos, int x, int y, int z) {
        if (!Voxels.inside(x, y, z)) return null;
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity c ? c.gridView().material(Voxels.index(x, y, z)) : null;
    }

    /**
     * Bits per material of a chiseled block or an add-on {@link BitHolder} block, largest first (empty map
     * for anything else).
     */
    public static Map<BlockState, Integer> bitCounts(BlockGetter level, BlockPos pos) {
        var be0 = level.getBlockEntity(pos);
        if (be0 instanceof BitHolder h) return sorted(h.chysalisBits());
        if (!(be0 instanceof ChiseledBlockEntity c)) return Collections.emptyMap();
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

    // ---- bits of items (0.3.5) ---------------------------------------------------------------------

    private static final Map<net.minecraft.world.item.Item, java.util.function.Function<net.minecraft.world.item.ItemStack, Map<BlockState, Integer>>>
            BIT_SOURCES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Tells Chysalis what bits an add-on item is made of (the Bitcrusher turns it back into them). The
     * function returns bits per material, or null / empty if this particular stack holds none. One item.
     * @since 0.3.5
     */
    public static void registerBitSource(net.minecraft.world.level.ItemLike item,
                                         java.util.function.Function<net.minecraft.world.item.ItemStack, Map<BlockState, Integer>> bits) {
        BIT_SOURCES.put(item.asItem(), bits);
    }

    /**
     * Adds a stage source for {@code config/chysalis-skills.json}: stage names written {@code prefix:name}
     * are asked here (server side). Built in: {@code tag:}, {@code advancement:}, {@code hs:} (History Stages).
     * @since 0.4.0
     */
    public static void registerStageProvider(String prefix,
                                             java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> hasStage) {
        dev.chysalis.logic.Skills.registerProvider(prefix, hasStage);
    }

    /**
     * Natural chiseling intensity (0-100) the player's next action with this tool would use; tool keys:
     * chisel, bits, shaper, stamp, wand, wrench, beam, blueprint. 0 for unknown tools.
     * @since 0.4.0
     */
    public static int naturalIntensity(net.minecraft.server.level.ServerPlayer player, String tool) {
        for (var t : dev.chysalis.logic.Skills.Tool.values()) if (t.key().equals(tool)) return dev.chysalis.logic.Skills.natural(player, t);
        return 0;
    }

    private static final java.util.List<WrenchHandler> WRENCH_HANDLERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Adds a handler for Wrench clicks on blocks Chysalis cannot turn (not chiseled, not shaped).
     * @since 0.3.9
     */
    public static void registerWrenchHandler(WrenchHandler handler) {
        WRENCH_HANDLERS.add(handler);
    }

    /** Internal (not API): offers a wrench click to the add-on handlers. */
    public static boolean offerWrench(net.minecraft.server.level.ServerPlayer player, net.minecraft.server.level.ServerLevel level,
                                      net.minecraft.core.BlockPos pos, BlockState state, net.minecraft.core.Direction face,
                                      WrenchHandler.Action action) {
        for (WrenchHandler h : WRENCH_HANDLERS) {
            try {
                if (h.onWrench(player, level, pos, state, face, action)) return true;
            } catch (RuntimeException e) {
                dev.chysalis.Chysalis.LOG.warn("Chysalis: wrench handler failed", e);
            }
        }
        return false;
    }

    /**
     * Bits one item of this stack is made of (chiseled blocks, shaped blocks, bits, registered add-on
     * items), largest first; null if it holds none. Plain blocks are not counted here.
     * @since 0.3.5
     */
    public static @Nullable Map<BlockState, Integer> bitsOf(net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) return null;
        var fn = BIT_SOURCES.get(stack.getItem());
        if (fn != null) {
            Map<BlockState, Integer> m = fn.apply(stack);
            return m == null || m.isEmpty() ? null : sorted(m);
        }
        BlockState bit = stack.get(dev.chysalis.registry.ModComponents.BIT_MATERIAL);
        if (bit != null) return Map.of(dev.chysalis.logic.Variants.material(bit), 1);
        VoxelGrid<BlockState> g = stack.get(dev.chysalis.registry.ModComponents.VOXELS);
        if (g != null) {
            int[] counts = g.counts();
            Map<BlockState, Integer> out = new LinkedHashMap<>();
            for (int i = 1; i < counts.length; i++) if (counts[i] > 0) out.merge(g.palette().get(i - 1), counts[i], Integer::sum);
            return out.isEmpty() ? null : sorted(out);
        }
        dev.chysalis.item.ShapedData sd = stack.get(dev.chysalis.registry.ModComponents.SHAPED);
        if (sd != null) return Map.of(sd.material(), dev.chysalis.logic.ShapeTrade.smoothValue(sd.shape()));
        return null;
    }

    // ---- recipe blocks (0.5.0) ---------------------------------------------------------------------

    /**
     * Collision / outline shape of a source's recipe blocks, computed from the recipe without building
     * the bits (both sides). Much cheaper for blocks that are only walked on. Optional.
     * @since 0.5.1
     */
    public static void registerRecipeShape(net.minecraft.resources.Identifier id,
                                           java.util.function.BiFunction<java.util.List<BlockState>, int[], net.minecraft.world.phys.shapes.VoxelShape> shape) {
        dev.chysalis.block.GridRecipe.registerShape(id, shape);
    }

    /**
     * Registers a grid source for recipe blocks (both sides: the client builds the bits for drawing).
     * @since 0.5.0
     */
    public static void registerGridSource(net.minecraft.resources.Identifier id, GridSource source) {
        dev.chysalis.block.GridRecipe.register(id, source);
    }

    /**
     * Places a recipe chiseled block: it stores only the source id, materials and params (tens of bytes)
     * and builds its bits from them when they are needed. Works on a world-generation chunk (ProtoChunk,
     * any world-gen thread; no light / neighbour updates) and on a live chunk (use the Level overload to
     * get client updates). The first player edit turns it into a normal chiseled block.
     * @param materials main material first; never empty
     * @since 0.5.0
     */
    public static void placeRecipe(net.minecraft.world.level.chunk.ChunkAccess chunk, BlockPos pos, net.minecraft.resources.Identifier source,
                                   java.util.List<BlockState> materials, int[] params) {
        BlockState st = dev.chysalis.registry.ModBlocks.CHISELED.defaultBlockState();
        chunk.setBlockState(pos, st, 0);
        ChiseledBlockEntity be = new ChiseledBlockEntity(pos.immutable(), st);
        be.setRecipe(new dev.chysalis.block.GridRecipe(source, java.util.List.copyOf(materials), params.clone()));
        chunk.setBlockEntity(be);
    }

    /** Live-level form of {@link #placeRecipe(net.minecraft.world.level.chunk.ChunkAccess, BlockPos, net.minecraft.resources.Identifier, java.util.List, int[])}
     *  (server side, sends the block to clients). @since 0.5.0 */
    public static void placeRecipe(Level level, BlockPos pos, net.minecraft.resources.Identifier source,
                                   java.util.List<BlockState> materials, int[] params) {
        BlockState st = dev.chysalis.registry.ModBlocks.CHISELED.defaultBlockState();
        level.setBlock(pos, st, Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof ChiseledBlockEntity be)
            be.setRecipe(new dev.chysalis.block.GridRecipe(source, java.util.List.copyOf(materials), params.clone()));
    }

    /**
     * Source id of a recipe block that nobody has edited since it was placed (world generation), else null.
     * @since 0.5.0
     */
    public static net.minecraft.resources.@Nullable Identifier recipeSource(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be && be.recipe() != null ? be.recipe().source() : null;
    }

    /** Params of an unedited recipe block (a copy), else null. @since 0.5.0 */
    public static int @Nullable [] recipeParams(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be && be.recipe() != null ? be.recipe().params().clone() : null;
    }

    /** Materials of an unedited recipe block (main first), else null. @since 0.5.0 */
    public static java.util.@Nullable List<BlockState> recipeMaterials(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be && be.recipe() != null ? be.recipe().materials() : null;
    }

    // ---- state-shaped blocks (0.6.0) ---------------------------------------------------------------

    private static final Map<Block, BlockBits> BLOCK_BITS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Lets Chysalis tools work a block whose shape is stored in its block state (no block entity): it is
     * read as {@link BlockBits#material} bits in the shape of {@link BlockBits#mask} and becomes a normal
     * chiseled block on the first edit.
     * @since 0.6.0
     */
    public static void registerBlockBits(Block block, BlockBits bits) {
        BLOCK_BITS.put(block, bits);
    }

    /** The bit description of a state-shaped block, or null. @since 0.6.0 */
    public static @Nullable BlockBits blockBits(BlockState state) {
        return BLOCK_BITS.isEmpty() ? null : BLOCK_BITS.get(state.getBlock());
    }
}
