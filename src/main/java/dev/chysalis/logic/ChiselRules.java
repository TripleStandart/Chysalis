package dev.chysalis.logic;

import dev.chysalis.api.ChysalisApi;

import dev.chysalis.Chysalis;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Which blocks may be chiseled (spec 3.1, nodes.lua {@code analyze/why_not}, blocks.lua {@code valid_target}).
 * Rule of thumb from the user: interactive blocks must never be chiselable.
 * <ul>
 *   <li>{@code #chysalis:not_chiselable} - always refused (crafting tables, note blocks, TNT, ...)</li>
 *   <li>{@code #chysalis:chiselable} - treated like a full block even if its collision isn't one</li>
 * </ul>
 * Partial box blocks (slabs, stairs, paths) work with the Chisel only; whole-block tools need full blocks.
 */
public final class ChiselRules {
    public static final TagKey<Block> NOT_CHISELABLE = TagKey.create(Registries.BLOCK, Chysalis.id("not_chiselable"));
    public static final TagKey<Block> CHISELABLE = TagKey.create(Registries.BLOCK, Chysalis.id("chiselable"));

    private ChiselRules() {}

    public static boolean isChiseled(BlockState state) {
        return state.is(ModBlocks.CHISELED);
    }

    public static boolean isShaped(BlockState state) {
        return state.is(ModBlocks.SHAPED);
    }

    public static boolean isBeam(BlockState state) {
        return state.is(ModBlocks.BEAM);
    }

    // ------------------------------------------------------------------------------------------------
    // Who is acting (for per-player confirmations and the undo log)
    // ------------------------------------------------------------------------------------------------

    private static final ThreadLocal<java.util.UUID> ACTOR = new ThreadLocal<>();
    private static final java.util.Map<java.util.UUID, java.util.Set<Block>> VOUCHED = new java.util.concurrent.ConcurrentHashMap<>();
    /** Client side: the local player's own confirmations (set by the client; null on a dedicated server). */
    public static volatile java.util.function.Predicate<Block> localVouch;

    public static java.util.UUID actor() {
        return ACTOR.get();
    }

    /** The player confirmed that this unusual block may be chiseled (client asked them, or checked its model). */
    public static void vouch(net.minecraft.server.level.ServerPlayer player, Block block) {
        VOUCHED.computeIfAbsent(player.getUUID(), k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(block);
    }

    private static boolean vouched(Block block) {
        java.util.UUID a = ACTOR.get();
        if (a != null) {
            java.util.Set<Block> set = VOUCHED.get(a);
            return set != null && set.contains(block);
        }
        java.util.function.Predicate<Block> local = localVouch;
        return local == null || local.test(block);
    }

    /**
     * Runs a player's tool action. Safety net: if anything throws, the action is dropped instead of
     * crashing the game, the block (or the chiseled block's main material) goes on the deny list so it
     * can't happen again, and the player is told.
     */
    public static void runAs(net.minecraft.server.level.ServerPlayer player, BlockPos pos, Runnable action) {
        ACTOR.set(player.getUUID());
        try {
            action.run();
        } catch (Throwable t) {
            Chysalis.LOG.error("Chysalis: a tool action failed at {} and was cancelled", pos, t);
            try {
                net.minecraft.world.level.Level level = player.level();
                BlockState st = level.getBlockState(pos);
                if (isChiseled(st) && level.getBlockEntity(pos) instanceof dev.chysalis.block.ChiseledBlockEntity be) {
                    st = be.mainMaterial();
                }
                if (st != null && !st.isAir() && !isChiseled(st) && !isShaped(st) && !isBeam(st)) {
                    BlockRules.set(st.getBlock(), false);
                    ServerCompat.actionBar(player, Component.translatable("chysalis.msg.quarantined", st.getBlock().getName()));
                } else {
                    ServerCompat.actionBar(player, Component.translatable("chysalis.msg.action_failed"));
                }
            } catch (Throwable ignored) {
                // nothing more we can do
            }
        } finally {
            ACTOR.remove();
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Detection
    // ------------------------------------------------------------------------------------------------

    public enum Kind { ALLOW, DENY, UNSURE }

    /**
     * Result of the detection. flags: why the block is "unsure" (see lang keys chysalis.flag.*);
     * explicit: allowed by the block list or the #chysalis:chiselable tag (no further questions).
     */
    public record Verdict(Kind kind, Component reason, java.util.List<String> flags, boolean explicit) {
        static Verdict deny(String key) {
            return new Verdict(Kind.DENY, Component.translatable(key), java.util.List.of(), false);
        }
    }

    private static final Verdict OK = new Verdict(Kind.ALLOW, null, java.util.List.of(), false);
    private static final Verdict OK_EXPLICIT = new Verdict(Kind.ALLOW, null, java.util.List.of(), true);

    /** Full chiselable block (or already chiseled). */
    public static boolean canChisel(BlockGetter level, BlockPos pos, BlockState state) {
        return whyNot(level, pos, state, false) == null;
    }

    /** Full-block rule (bits, stamp, shaper, blueprint, extrude neighbours). */
    public static Component whyNot(BlockGetter level, BlockPos pos, BlockState state) {
        return whyNot(level, pos, state, false);
    }

    /**
     * Null if the (plain) block can be converted into a chiseled block, else a short readable reason.
     * allowPartial: slabs, stairs and other box-shaped blocks are accepted (Chisel only).
     */
    public static Component whyNot(BlockGetter level, BlockPos pos, BlockState state, boolean allowPartial) {
        Verdict v = verdict(level, pos, state, allowPartial);
        if (v.kind() == Kind.DENY) return v.reason();
        if (v.kind() == Kind.UNSURE && !vouched(state.getBlock())) return Component.translatable("chysalis.why.unconfirmed");
        return null;
    }

    /**
     * The detection, in order: hard facts first (never chiselable whatever a list says), then the
     * owner's lists, then what the block's class and shape tell, then "unsure" flags.
     */
    public static Verdict verdict(BlockGetter level, BlockPos pos, BlockState state, boolean allowPartial) {
        if (state.isAir()) return Verdict.deny("chysalis.why.air");
        if (isChiseled(state)) return OK_EXPLICIT;
        if (ChysalisApi.blockBits(state) != null) return OK_EXPLICIT; // state-shaped add-on block (0.6.0)
        if (isShaped(state)) return Verdict.deny("chysalis.why.shaped");
        if (isBeam(state)) return Verdict.deny("chysalis.why.beam");
        if (!state.getFluidState().isEmpty()) return Verdict.deny("chysalis.why.fluid");
        // a block entity holds data a voxel can't carry; non-model blocks have no faces to cut
        if (state.hasBlockEntity()) return Verdict.deny("chysalis.why.interactive");
        if (state.getRenderShape() != RenderShape.MODEL) return Verdict.deny("chysalis.why.special");
        if (state.getDestroySpeed(level, pos) < 0) return Verdict.deny("chysalis.why.unbreakable");

        Block b = state.getBlock();
        Boolean rule = BlockRules.get(b);
        if (Boolean.FALSE.equals(rule) || state.is(NOT_CHISELABLE)) return Verdict.deny("chysalis.why.denied");
        boolean explicit = Boolean.TRUE.equals(rule) || state.is(CHISELABLE);

        if (!explicit) {
            if (isInteractive(state)) return Verdict.deny("chysalis.why.interactive");
            if (b instanceof FenceBlock || b instanceof WallBlock || b instanceof IronBarsBlock) {
                return Verdict.deny("chysalis.why.connecting");
            }
        }
        VoxelShape shape = state.getShape(level, pos);
        if (shape.isEmpty()) return Verdict.deny("chysalis.why.not_solid");
        boolean full = state.is(CHISELABLE) || Block.isShapeFullBlock(shape);
        if (!full) {
            if (!onBitGrid(shape)) return Verdict.deny("chysalis.why.off_grid");
            if (!allowPartial) return Verdict.deny("chysalis.why.not_full");
        }
        if (explicit) return OK_EXPLICIT;

        java.util.List<String> flags = new java.util.ArrayList<>(BlockInspector.of(b).soft());
        boolean vanilla = "minecraft".equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getNamespace());
        if (!vanilla) {
            // typical for blocks with a 3D model; the client checks the model and answers this one itself
            if (!state.canOcclude() && !(b instanceof net.minecraft.world.level.block.HalfTransparentBlock)
                    && !(b instanceof net.minecraft.world.level.block.LeavesBlock)) flags.add("see_through");
            if (state.getLightEmission() > 0) flags.add("light");
        }
        return flags.isEmpty() ? OK : new Verdict(Kind.UNSURE, null, java.util.List.copyOf(flags), false);
    }

    /** Every box of the shape lies on the 1/16 grid. */
    private static boolean onBitGrid(VoxelShape shape) {
        for (AABB box : shape.toAabbs()) {
            for (double c : new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ}) {
                if (Math.abs(c * 16 - Math.round(c * 16)) > 1e-4) return false;
            }
        }
        return true;
    }

    /**
     * Interactive blocks keep their own right-click and are never chiseled (spec 3.1 rule 8): anything with
     * a block entity, redstone parts, and any block whose class overrides a right-click or menu method
     * (found by reflection, so it also covers blocks of other mods), plus the classic list.
     */
    public static boolean isInteractive(BlockState state) {
        if (isChiseled(state) || isShaped(state) || isBeam(state)) return false;
        if (state.hasBlockEntity() || state.isSignalSource()) return true;
        Block b = state.getBlock();
        if (BlockInspector.of(b).interactive()) return true;
        return b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
                || b instanceof BedBlock || b instanceof ButtonBlock || b instanceof LeverBlock
                || b instanceof BasePressurePlateBlock || b instanceof BaseRailBlock;
    }

    /** Whether the block counts as a full cube for whole-block tools (its visible shape, e.g. soul sand is full). */
    public static boolean isFull(BlockGetter level, BlockPos pos, BlockState state) {
        return state.is(CHISELABLE) || Block.isShapeFullBlock(state.getShape(level, pos));
    }

    /**
     * Whole-block tools (Stamp, Wrench, Blueprint copy) accept chiseled blocks or chiselable full cubes.
     * Null if valid, else the message to show (spec 3.2).
     */
    public static Component validTargetMessage(BlockGetter level, BlockPos pos, BlockState state) {
        if (isChiseled(state)) return null;
        Component why = whyNot(level, pos, state, true);
        if (why != null) return Component.translatable("chysalis.msg.cant_be_chiseled", why);
        if (!isFull(level, pos, state)) return Component.translatable("chysalis.msg.only_full");
        return null;
    }

    public static boolean isValidToolTarget(BlockGetter level, BlockPos pos, BlockState state) {
        return validTargetMessage(level, pos, state) == null;
    }

    /** Voxel mask (1 = solid) of a block's visible (outline) shape, rounded to the voxel grid. */
    public static byte[] shapeMask(BlockGetter level, BlockPos pos, BlockState state) {
        var bits = ChysalisApi.blockBits(state);
        if (bits != null) return bits.mask(level, pos, state).clone();
        byte[] v = new byte[Voxels.SIZE];
        for (AABB box : state.getShape(level, pos).toAabbs()) {
            int x0 = r(box.minX), x1 = r(box.maxX), y0 = r(box.minY), y1 = r(box.maxY), z0 = r(box.minZ), z1 = r(box.maxZ);
            for (int z = z0; z < z1; z++)
                for (int y = y0; y < y1; y++)
                    for (int x = x0; x < x1; x++) v[Voxels.index(x, y, z)] = 1;
        }
        return v;
    }

    private static int r(double c) {
        return Math.max(0, Math.min(16, (int) Math.round(c * 16)));
    }

    /** Voxel data of a plain chiselable block: full grid, or its shape for partial blocks. */
    public static VoxelGrid<BlockState> gridOf(BlockGetter level, BlockPos pos, BlockState state) {
        var bits = ChysalisApi.blockBits(state);
        if (bits != null) {
            VoxelGrid<BlockState> g = VoxelGrid.empty();
            int mi = g.materialIndex(bits.material(state));
            byte[] mask = bits.mask(level, pos, state);
            for (int i = 0; i < Voxels.SIZE; i++) if (mask[i] != 0) g.set(i, mi);
            return g;
        }
        // slabs and stairs are made of their full block (bits of stone, not of stone slab)
        BlockState material = Variants.material(state);
        if (isFull(level, pos, state)) return VoxelGrid.filled(material);
        VoxelGrid<BlockState> g = VoxelGrid.empty();
        int mi = g.materialIndex(material);
        byte[] mask = shapeMask(level, pos, state);
        for (int i = 0; i < Voxels.SIZE; i++) if (mask[i] != 0) g.set(i, mi);
        return g;
    }
}
