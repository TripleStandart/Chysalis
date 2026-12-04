package dev.chysalis.logic;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BitBagItem;
import dev.chysalis.item.BitItem;
import dev.chysalis.item.BlockShaperItem;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.item.ChiselItem;
import dev.chysalis.item.StampData;
import dev.chysalis.item.StampItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import dev.chysalis.voxel.ShapeExpr;
import dev.chysalis.voxel.StampPattern;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.VoxelTransforms;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server side of the Block Shaper, Stamp, Blueprint, Bit Bag screen, bit compaction and Chisel Pad "Add".
 * Beams live in {@link BeamOps}. Every request is re-validated here.
 */
public final class ToolOps {
    private ToolOps() {}

    public static void handle(ServerPlayer player, ToolPayload p) {
        if (player.isSpectator()) return;
        ItemStack stack = player.getItemInHand(p.hand());
        Skills.Tool tool = null;
        String mode = null, shape = null;
        switch (p.op()) {
            case ToolPayload.WAND -> {
                tool = Skills.Tool.WAND;
                mode = Skills.Tool.WAND.modes.get(Math.floorMod(p.arg(0, 0), WandOps.MODES));
            }
            case ToolPayload.WRENCH_MOVE -> { tool = Skills.Tool.WRENCH; mode = "move"; }
            case ToolPayload.WRENCH_REGION -> { tool = Skills.Tool.WRENCH; mode = "box"; }
            case ToolPayload.SHAPE -> {
                tool = Skills.Tool.SHAPER;
                mode = p.arg(1, 1) != 0 ? "smooth" : "stepped";
                int idx = p.arg(0, 0);
                if (idx >= 0 && idx < ShapeExpr.STEPPED_PAGE.size()) shape = ShapeExpr.STEPPED_PAGE.get(idx);
            }
            case ToolPayload.STAMP_COPY -> {
                tool = Skills.Tool.STAMP;
                mode = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY).textures() ? "texture" : "copy";
            }
            case ToolPayload.STAMP_APPLY -> {
                tool = Skills.Tool.STAMP;
                StampData sd = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
                mode = sd.textures() ? "texture" : sd.reset() ? "reset" : "carve";
            }
            case ToolPayload.BP_COPY -> { tool = Skills.Tool.BLUEPRINT; mode = "copy"; }
            case ToolPayload.BP_PLACE -> { tool = Skills.Tool.BLUEPRINT; mode = "place"; }
            case ToolPayload.PAD_ADD -> {
                tool = Skills.Tool.CHISEL;
                mode = "pad";
                shape = dev.chysalis.voxel.Brush.Shape.byId(p.arg(1, 0)).name();
            }
            case ToolPayload.SKILL_NATURAL -> {
                Skills.choose(player, Skills.Tool.byIndex(p.arg(0, -1)), p.arg(1, -1));
                return;
            }
            default -> {
                if (stack.getItem() instanceof dev.chysalis.item.BeamToolItem) { tool = Skills.Tool.BEAM; mode = "place"; }
            }
        }
        int natural = 0;
        if (tool != null) {
            if (!Skills.allow(player, tool, mode, shape)) return;
            if (p.op() == ToolPayload.PAD_ADD && p.arg(2, 0) > 0 && !Skills.allow(player, tool, "extrude", null)) return;
            natural = Natural.roll(Skills.natural(player, tool), Skills.random(player));
        }
        Natural.run(natural, Skills.random(player), () -> dispatch(player, p, stack));
    }

    /** Natural chiseling for the stamp: the whole imprint slips a voxel or so sideways (cells pushed out of the block are lost). */
    private static int[] slipped(int[] set, Direction face, ServerPlayer player) {
        if (!Natural.active()) return set;
        int[] o = Natural.wobble(face, 4, Natural.intensity(), player.getRandom());
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int i : set) {
            int x = Voxels.x(i) + o[0], y = Voxels.y(i) + o[1], z = Voxels.z(i) + o[2];
            if (Voxels.inside(x, y, z)) out.add(Voxels.index(x, y, z));
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    private static void dispatch(ServerPlayer player, ToolPayload p, ItemStack stack) {
        ServerLevel level = (ServerLevel) player.level();
        switch (p.op()) {
            case ToolPayload.VOUCH -> {
                for (int id : p.ints()) {
                    net.minecraft.world.level.block.Block b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.byId(id);
                    if (b != null) ChiselRules.vouch(player, b);
                }
            }
            case ToolPayload.CRUSHER_BLOCKS, ToolPayload.CRUSHER_BITS, ToolPayload.CRUSHER_TOGGLE, ToolPayload.CRUSHER_INPUT -> {
                if (near(player, p.pos(), 8) && level.mayInteract(player, p.pos())
                        && level.getBlockEntity(p.pos()) instanceof dev.chysalis.block.BitcrusherBlockEntity be) {
                    switch (p.op()) {
                        case ToolPayload.CRUSHER_BLOCKS -> be.takeBlocks(player);
                        case ToolPayload.CRUSHER_BITS -> be.takeBits(player, Block.stateById(p.arg(0, 0)));
                        case ToolPayload.CRUSHER_TOGGLE -> be.toggle(p.arg(0, 0));
                        default -> be.takeInput(player);
                    }
                }
            }
            case ToolPayload.VAULT_TAKE, ToolPayload.VAULT_OUTPUT, ToolPayload.VAULT_STORE -> {
                if (near(player, p.pos(), 8) && level.mayInteract(player, p.pos())
                        && level.getBlockEntity(p.pos()) instanceof dev.chysalis.block.BitVaultBlockEntity v) {
                    switch (p.op()) {
                        case ToolPayload.VAULT_TAKE -> v.takeBits(player, Block.stateById(p.arg(0, 0)));
                        case ToolPayload.VAULT_OUTPUT -> v.setOutput(p.arg(0, -1) < 0 ? null : Block.stateById(p.arg(0, 0)));
                        default -> v.storeInventory(player);
                    }
                }
            }
            case ToolPayload.WAND -> {
                if (!(player.getItemInHand(p.hand()).getItem() instanceof dev.chysalis.item.WandItem) || !near(player, p.pos(), 8)) break;
                int[] v = ChiselOps.insideVoxel(p.pos(), p.hit(), p.face());
                int size = Skills.of(player, Skills.Tool.WAND).fitSize(p.arg(1, 1), dev.chysalis.voxel.Brush.SIZES);
                if (size < 0) {
                    flash(player, Component.translatable("chysalis.msg.skill_size"));
                    break;
                }
                WandOps.use(player, level, p.pos(), v, p.face(), Math.floorMod(p.arg(0, 0), WandOps.MODES), size);
            }
            case ToolPayload.WRENCH_MOVE, ToolPayload.WRENCH_REGION -> {
                if (!(player.getItemInHand(p.hand()).getItem() instanceof dev.chysalis.item.WrenchItem) || !near(player, p.pos(), 8)) break;
                int base = p.op() == ToolPayload.WRENCH_MOVE ? 3 : 3;
                BlockPos a = p.pos(), b = p.pos();
                if (p.ints().length >= base + 6) {
                    BlockPos ca = new BlockPos(p.ints()[base], p.ints()[base + 1], p.ints()[base + 2]);
                    BlockPos cb = new BlockPos(p.ints()[base + 3], p.ints()[base + 4], p.ints()[base + 5]);
                    net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(ca, cb);
                    if (box.isInside(p.pos())) {
                        a = ca;
                        b = cb;
                    }
                }
                int lim = 16 * dev.chysalis.config.ChysalisConfig.wrenchMaxBlocks;
                if (p.op() == ToolPayload.WRENCH_MOVE) {
                    int dx = Math.max(-lim, Math.min(lim, p.arg(0, 0))), dy = Math.max(-lim, Math.min(lim, p.arg(1, 0))),
                            dz = Math.max(-lim, Math.min(lim, p.arg(2, 0)));
                    RegionOps.move(player, level, a, b, dx, dy, dz);
                } else {
                    RegionOps.turn(player, level, a, b, Math.floorMod(p.arg(0, 1), 3), p.arg(1, 1), p.arg(2, 0) != 0);
                }
            }
            case ToolPayload.SHAPE -> {
                if (stack.getItem() instanceof BlockShaperItem && aimed(player, level, p)) shape(player, level, p, stack);
            }
            case ToolPayload.STAMP_COPY -> {
                if (stack.getItem() instanceof StampItem && aimed(player, level, p)) {
                    if (stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY).textures()) TextureOps.pick(player, level, p, stack);
                    else stampCopy(player, level, p, stack);
                }
            }
            case ToolPayload.STAMP_APPLY -> {
                if (stack.getItem() instanceof StampItem && aimed(player, level, p)) {
                    StampData sd = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
                    if (sd.textures()) TextureOps.apply(player, level, p, sd.texture());
                    else stampApply(player, level, p, stack);
                }
            }
            case ToolPayload.STAMP_KIND, ToolPayload.STAMP_TEXTURE -> {
                if (stack.getItem() instanceof StampItem) {
                    StampData sd = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
                    int t = p.op() == ToolPayload.STAMP_KIND ? (sd.textures() ? -1 : 0)
                            : dev.chysalis.voxel.TextureStyle.of(dev.chysalis.voxel.TextureStyle.mode(p.arg(0, 0)),
                                    dev.chysalis.voxel.TextureStyle.rotation(p.arg(0, 0)));
                    stack.set(ModComponents.STAMP, sd.withTexture(t));
                }
            }
            case ToolPayload.STAMP_TURN, ToolPayload.STAMP_MIRROR, ToolPayload.STAMP_MODE, ToolPayload.STAMP_CLEAR -> {
                if (stack.getItem() instanceof StampItem) stampEdit(player, p.op(), stack);
            }
            case ToolPayload.BP_COPY -> {
                if (stack.getItem() instanceof BlueprintItem && aimed(player, level, p)) blueprintCopy(player, level, p, stack);
            }
            case ToolPayload.BP_PLACE -> {
                if (stack.getItem() instanceof BlueprintItem && near(player, p.pos(), 12)) blueprintPlace(player, level, p.pos(), stack);
            }
            case ToolPayload.BP_ROTATE, ToolPayload.BP_MIRROR, ToolPayload.BP_CLEAR -> {
                if (stack.getItem() instanceof BlueprintItem) blueprintEdit(player, p, stack);
            }
            case ToolPayload.BAG_USE, ToolPayload.BAG_TAKE, ToolPayload.BAG_STORE, ToolPayload.BAG_FILTER_MODE,
                 ToolPayload.BAG_FILTER -> {
                if (stack.getItem() instanceof BitBagItem) bag(player, p, stack);
            }
            case ToolPayload.BIT_COMPACT -> {
                if (stack.getItem() instanceof BitItem) compact(player, stack);
            }
            case ToolPayload.PAD_ADD -> {
                if (near(player, p.pos(), 8) && level.mayInteract(player, p.pos())) padAdd(player, level, p);
            }
            default -> BeamOps.handle(player, level, p, stack);
        }
    }

    /** Standard check for actions on an aimed block: reach, protection, hit point inside the block. */
    static boolean aimed(ServerPlayer player, ServerLevel level, ToolPayload p) {
        return player.mayBuild() && ServerCompat.inReach(player, p.pos()) && level.mayInteract(player, p.pos())
                && new AABB(p.pos()).inflate(0.02).contains(p.hit());
    }

    static boolean near(ServerPlayer player, BlockPos pos, double dist) {
        return player.mayBuild() && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= dist * dist;
    }

    static void flash(ServerPlayer player, Component msg) {
        ServerCompat.actionBar(player, msg);
    }

    static void wear(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (stack.isDamageableItem()) stack.hurtAndBreak(1, player, ServerCompat.slot(hand));
    }

    /** FaceMesher face index of a direction (0 +Y, 1 -Y, 2 +X, 3 -X, 4 +Z, 5 -Z). */
    public static int faceIndex(Direction d) {
        return switch (d) {
            case UP -> 0;
            case DOWN -> 1;
            case EAST -> 2;
            case WEST -> 3;
            case SOUTH -> 4;
            case NORTH -> 5;
        };
    }

    static Component name(BlockState s) {
        return s.getBlock().getName();
    }

    /**
     * All-or-nothing payment check (spec 3.3): null if the player can pay every material, else the
     * "Need N more bits of X" message.
     */
    static Component missingBits(ServerPlayer player, Map<BlockState, Integer> cost) {
        if (!BitInventory.pays(player)) return null;
        for (Map.Entry<BlockState, Integer> e : cost.entrySet()) {
            int have = BitInventory.count(player, e.getKey());
            if (have < e.getValue()) {
                return Component.translatable("chysalis.msg.need_more", e.getValue() - have, name(e.getKey()));
            }
        }
        return null;
    }

    static void pay(ServerPlayer player, Map<BlockState, Integer> cost) {
        if (!BitInventory.pays(player)) return;
        for (Map.Entry<BlockState, Integer> e : cost.entrySet()) BitInventory.take(player, e.getKey(), e.getValue());
    }

    // ------------------------------------------------------------------------------------------------
    // Block Shaper (spec 12)
    // ------------------------------------------------------------------------------------------------

    static void shape(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        int idx = p.arg(0, 0);
        boolean smoothPage = p.arg(1, 1) != 0;
        if (idx < 0 || idx >= ShapeExpr.STEPPED_PAGE.size()) return;
        ShapeExpr.Shape shape = ShapeExpr.get(ShapeExpr.STEPPED_PAGE.get(idx));
        BlockPos pos = p.pos();
        BlockState state = level.getBlockState(pos);

        if (shape.id().equals("full")) {
            if (restoreFull(player, level, pos, state)) wear(player, stack, p.hand());
            return;
        }
        ShapeTrade.Source src = ShapeTrade.source(level, pos, state);
        if (src == null) {
            Component why = ChiselRules.whyNot(level, pos, state, true);
            flash(player, why != null ? Component.translatable("chysalis.msg.cant_shape", why)
                    : Component.translatable("chysalis.msg.shaper_full_only"));
            return;
        }
        BlockState mat = src.main();
        int turn = ShapeExpr.turnFromYaw(player.getYRot());
        boolean flip = p.face() == Direction.DOWN;
        boolean smooth = smoothPage && shape.smooth();
        int target = ShapeTrade.targetCount(shape.id(), smooth, turn, flip);
        int delta = ShapeTrade.mainDelta(src, target);
        if (delta > 0) {
            Component need = missingBits(player, Map.of(mat, delta));
            if (need != null) {
                flash(player, need);
                return;
            }
        }
        if (smooth) {
            level.setBlock(pos, ModBlocks.SHAPED.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof ShapedBlockEntity be) {
                // natural chiseling: the smooth surface comes out dented (seeded per block)
                be.setData(new ShapedBlockEntity.Data(mat, shape.id(), turn, flip, Natural.intensity(), player.getRandom().nextInt()));
            }
        } else {
            byte[] mask = ShapeExpr.oriented(shape, turn, flip, ChysalisConfig.shaperDetail);
            VoxelGrid<BlockState> grid = VoxelGrid.filled(mat);
            for (int i = 0; i < Voxels.SIZE; i++) if (mask[i] == 0) grid.set(i, 0);
            if (Natural.active()) WandOps.roughen(grid);
            ChiselOps.write(level, pos, grid);
        }
        // bits: pay the missing part, or hand out what was cut away (plus any other materials of a mixed block)
        if (BitInventory.pays(player)) {
            if (delta > 0) pay(player, Map.of(mat, delta));
            Map<BlockState, Integer> back = new LinkedHashMap<>(ShapeTrade.others(src));
            if (delta < 0) back.merge(mat, -delta, Integer::sum);
            if (!back.isEmpty()) BitInventory.give(player, back);
        }
        ChiselOps.sound(level, pos, mat, delta > 0);
        wear(player, stack, p.hand());
    }

    /** Bits a smooth shape is worth when shapes use bits; see {@link ShapeTrade}. */
    static int shapeVoxels(String id) {
        return ShapeTrade.shapeVoxels(id);
    }

    /** "Full block (restore)": shaped or chiseled -> full block; the missing part is paid in bits. */
    static boolean restoreFull(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        if (ChiselRules.isShaped(state) && level.getBlockEntity(pos) instanceof ShapedBlockEntity be) {
            BlockState mat = be.data().material();
            // filling the cut-away part back in costs the bits that shaping handed out
            Map<BlockState, Integer> cost = Map.of(mat, Voxels.SIZE - ShapeTrade.smoothValue(be.data().shape()));
            Component need = missingBits(player, cost);
            if (need != null) {
                flash(player, need);
                return false;
            }
            pay(player, cost);
            level.setBlock(pos, mat, Block.UPDATE_ALL);
            ChiselOps.sound(level, pos, mat, true);
            return true;
        }
        if (ChiselRules.isChiseled(state) && level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) {
            VoxelGrid<BlockState> g = be.copyGrid();
            BlockState main = g.dominantMaterial();
            if (main == null) return false;
            int[] counts = g.counts();
            int missing = Voxels.SIZE - counts[g.materialIndex(main)];
            Map<BlockState, Integer> refund = new LinkedHashMap<>();
            for (int i = 1; i < counts.length; i++) {
                BlockState m = g.palette().get(i - 1);
                if (!m.equals(main) && counts[i] > 0) refund.put(m, counts[i]);
            }
            Component need = missingBits(player, Map.of(main, missing));
            if (need != null) {
                flash(player, need);
                return false;
            }
            pay(player, Map.of(main, missing));
            if (BitInventory.pays(player) && !refund.isEmpty()) BitInventory.give(player, refund);
            VoxelGrid<BlockState> full = VoxelGrid.filled(main);
            ChiselOps.write(level, pos, full);
            ChiselOps.sound(level, pos, main, true);
            return true;
        }
        Component why = ChiselRules.validTargetMessage(level, pos, state);
        flash(player, why != null ? why : Component.translatable("chysalis.msg.already_full"));
        return false;
    }

    // ------------------------------------------------------------------------------------------------
    // Stamp (spec 14)
    // ------------------------------------------------------------------------------------------------

    static void stampCopy(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        BlockState state = level.getBlockState(p.pos());
        Component why = ChiselRules.validTargetMessage(level, p.pos(), state);
        if (why != null) {
            flash(player, state.isAir() ? Component.translatable("chysalis.msg.stamp_copy_hint") : why);
            return;
        }
        VoxelGrid<BlockState> g = ChiselOps.read(level, p.pos());
        if (g == null) return;
        byte[] pattern = StampPattern.copy(g.raw(), faceIndex(p.face()));
        if (StampPattern.isEmpty(pattern)) {
            flash(player, Component.translatable("chysalis.msg.stamp_nothing_carved"));
            return;
        }
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        stack.set(ModComponents.STAMP, d.withPattern(pattern));
        flash(player, Component.translatable("chysalis.msg.stamp_copied"));
    }

    static void stampApply(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        BlockPos pos = p.pos();
        BlockState state = level.getBlockState(pos);
        Component why = ChiselRules.validTargetMessage(level, pos, state);
        if (why != null) {
            flash(player, why);
            return;
        }
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        VoxelGrid<BlockState> g = ChiselOps.read(level, pos);
        if (g == null) {
            flash(player, Component.translatable("chysalis.msg.stamp_cant"));
            return;
        }
        int face = faceIndex(p.face());
        if (!d.reset()) {
            if (!d.hasPattern()) {
                flash(player, Component.translatable("chysalis.msg.stamp_no_pattern"));
                return;
            }
            int[] set = StampPattern.carveSet(g.raw(), d.pattern(), face);
            if (set.length == 0) {
                flash(player, Component.translatable("chysalis.msg.stamp_nothing_remove"));
                return;
            }
            Map<BlockState, Integer> counts = new LinkedHashMap<>();
            BlockState first = null;
            for (int i : slipped(set, p.face(), player)) {
                BlockState m = g.material(i);
                if (m == null) continue;
                if (first == null) first = m;
                counts.merge(m, 1, Integer::sum);
                g.set(i, 0);
            }
            ChiselOps.write(level, pos, g);
            if (first != null) ChiselOps.sound(level, pos, first, false);
            if (BitInventory.pays(player)) BitInventory.give(player, counts);
        } else {
            BlockState main = g.dominantMaterial();
            int fallback = main == null ? 0 : g.materialIndex(main);
            int[][] plan = StampPattern.resetPlan(g.raw(), face, fallback);
            if (plan[0].length == 0) {
                flash(player, Component.translatable("chysalis.msg.stamp_nothing_restore"));
                return;
            }
            if (Natural.active()) {
                // the stamp slipped a little: the restore lands one voxel or so beside the pattern
                int[] o = Natural.wobble(p.face(), 4, Natural.intensity(), player.getRandom());
                java.util.List<int[]> keep = new java.util.ArrayList<>();
                for (int k = 0; k < plan[0].length; k++) {
                    int x = Voxels.x(plan[0][k]) + o[0], y = Voxels.y(plan[0][k]) + o[1], z = Voxels.z(plan[0][k]) + o[2];
                    if (Voxels.inside(x, y, z) && g.isEmpty(Voxels.index(x, y, z))) keep.add(new int[]{Voxels.index(x, y, z), plan[1][k]});
                }
                plan = new int[][]{keep.stream().mapToInt(a -> a[0]).toArray(), keep.stream().mapToInt(a -> a[1]).toArray()};
            }
            Map<BlockState, Integer> cost = new LinkedHashMap<>();
            for (int k = 0; k < plan[0].length; k++) cost.merge(g.palette().get(plan[1][k] - 1), 1, Integer::sum);
            Component need = missingBits(player, cost);
            if (need != null) {
                flash(player, need);
                return;
            }
            pay(player, cost);
            for (int k = 0; k < plan[0].length; k++) g.set(plan[0][k], plan[1][k]);
            ChiselOps.write(level, pos, g);
            if (main != null) ChiselOps.sound(level, pos, main, true);
        }
    }

    static void stampEdit(ServerPlayer player, int op, ItemStack stack) {
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        switch (op) {
            case ToolPayload.STAMP_TURN -> {
                if (d.pattern() != null) stack.set(ModComponents.STAMP, d.withPattern(StampPattern.turn(d.pattern())));
            }
            case ToolPayload.STAMP_MIRROR -> {
                if (d.pattern() != null) stack.set(ModComponents.STAMP, d.withPattern(StampPattern.mirror(d.pattern())));
            }
            case ToolPayload.STAMP_MODE -> stack.set(ModComponents.STAMP, d.withReset(!d.reset()));
            case ToolPayload.STAMP_CLEAR -> stack.set(ModComponents.STAMP, d.withPattern(null));
            default -> { }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Blueprint (spec 15)
    // ------------------------------------------------------------------------------------------------

    static void blueprintCopy(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        BlockState state = level.getBlockState(p.pos());
        if (!ChiselRules.isChiseled(state) || !(level.getBlockEntity(p.pos()) instanceof ChiseledBlockEntity be)) {
            flash(player, Component.translatable("chysalis.msg.bp_copy_hint"));
            return;
        }
        stack.set(ModComponents.VOXELS, be.copyGrid());
        flash(player, Component.translatable("chysalis.msg.bp_copied"));
    }

    static void blueprintPlace(ServerPlayer player, ServerLevel level, BlockPos pos, ItemStack stack) {
        VoxelGrid<BlockState> design = stack.get(ModComponents.VOXELS);
        if (design == null) {
            flash(player, Component.translatable("chysalis.msg.bp_empty"));
            return;
        }
        if (!level.getBlockState(pos).canBeReplaced() || !level.mayInteract(player, pos)) {
            flash(player, Component.translatable("chysalis.msg.bp_blocked"));
            return;
        }
        if (Natural.active()) {
            design = design.copy();
            WandOps.roughen(design);
        }
        Map<BlockState, Integer> cost = new LinkedHashMap<>();
        int[] counts = design.counts();
        for (int i = 1; i < counts.length; i++) if (counts[i] > 0) cost.put(design.palette().get(i - 1), counts[i]);
        Component need = missingBits(player, cost);
        if (need != null) {
            flash(player, need);
            return;
        }
        pay(player, cost);
        ChiselOps.write(level, pos, design.copy());
        BlockState main = design.dominantMaterial();
        if (main != null) ChiselOps.sound(level, pos, main, true);
    }

    static void blueprintEdit(ServerPlayer player, ToolPayload p, ItemStack stack) {
        if (p.op() == ToolPayload.BP_CLEAR) {
            stack.remove(ModComponents.VOXELS);
            return;
        }
        VoxelGrid<BlockState> design = stack.get(ModComponents.VOXELS);
        if (design == null) {
            flash(player, Component.translatable("chysalis.msg.bp_copy_first"));
            return;
        }
        int axis = Math.floorMod(p.arg(0, 1), 3);
        VoxelGrid<BlockState> g = design.copy();
        g.replaceVoxels(p.op() == ToolPayload.BP_MIRROR
                ? VoxelTransforms.mirror(g.raw(), axis)
                : VoxelTransforms.rotate(g.raw(), axis, Math.floorMod(p.arg(1, 1), 4)));
        stack.set(ModComponents.VOXELS, g);
    }

    // ------------------------------------------------------------------------------------------------
    // Bit Bag screen and compaction (spec 8, 9)
    // ------------------------------------------------------------------------------------------------

    static void bag(ServerPlayer player, ToolPayload p, ItemStack bagStack) {
        BagContents bag = bagStack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        switch (p.op()) {
            case ToolPayload.BAG_USE -> {
                BlockState s = Block.stateById(p.arg(0, 0));
                bagStack.set(ModComponents.BAG, bag.withSelected(s));
            }
            case ToolPayload.BAG_TAKE -> {
                BlockState s = Block.stateById(p.arg(0, 0));
                int n = Math.min(bag.count(s), ModItems.BIT.getDefaultMaxStackSize());
                if (n <= 0) return;
                ItemStack bits = BitInventory.makeBits(s, n);
                player.getInventory().add(bits);
                int given = n - bits.getCount();
                if (given <= 0) {
                    flash(player, Component.translatable("chysalis.msg.inventory_full"));
                    return;
                }
                bagStack.set(ModComponents.BAG, bag.withCount(s, bag.count(s) - given));
            }
            case ToolPayload.BAG_STORE -> {
                Inventory inv = player.getInventory();
                BagContents b = bag;
                int moved = 0;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (!s.is(ModItems.BIT)) continue;
                    BlockState m = s.get(ModComponents.BIT_MATERIAL);
                    if (m == null || !b.accepts(m)) continue;
                    int room = ChysalisConfig.bagCapacity - b.total();
                    int n = Math.min(room, s.getCount());
                    if (n <= 0) break;
                    b = b.withCount(m, b.count(m) + n);
                    s.shrink(n);
                    moved += n;
                }
                if (moved == 0) {
                    flash(player, Component.translatable("chysalis.msg.nothing_to_store"));
                    return;
                }
                bagStack.set(ModComponents.BAG, b);
                inv.setChanged();
            }
            case ToolPayload.BAG_FILTER_MODE -> bagStack.set(ModComponents.BAG, bag.withFiltered(p.arg(0, 0) != 0));
            case ToolPayload.BAG_FILTER -> {
                BlockState s = Block.stateById(p.arg(0, 0));
                if (!s.isAir()) bagStack.set(ModComponents.BAG, bag.withFilter(s, p.arg(1, 1) != 0));
            }
            default -> { }
        }
    }

    /** Aux1 + right-click with bits: 4096 bits of one full-cube material become one block. */
    static void compact(ServerPlayer player, ItemStack stack) {
        BlockState mat = stack.get(ModComponents.BIT_MATERIAL);
        if (mat == null) return;
        Item blockItem = mat.getBlock().asItem();
        if (blockItem == net.minecraft.world.item.Items.AIR || !ChiselRules.isFull(player.level(), player.blockPosition(), mat)) {
            flash(player, Component.translatable("chysalis.msg.cant_compact"));
            return;
        }
        int have = BitInventory.count(player, mat);
        if (have < Voxels.SIZE && !player.isCreative()) {
            flash(player, Component.translatable("chysalis.msg.need_more", Voxels.SIZE - have, name(mat)));
            return;
        }
        if (!player.isCreative()) BitInventory.take(player, mat, Voxels.SIZE);
        ItemStack block = new ItemStack(blockItem);
        if (!player.getInventory().add(block)) ServerCompat.dropAt(player, block);
        flash(player, Component.translatable("chysalis.msg.compacted", name(mat)));
    }

    // ------------------------------------------------------------------------------------------------
    // Chisel Pad "Add" (spec 16.3)
    // ------------------------------------------------------------------------------------------------

    static void padAdd(ServerPlayer player, ServerLevel level, ToolPayload p) {
        BlockState mat = null;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = player.getItemInHand(h);
            if (s.getItem() instanceof BitItem) { mat = s.get(ModComponents.BIT_MATERIAL); break; }
        }
        if (mat == null) {
            for (InteractionHand h : InteractionHand.values()) {
                ItemStack s = player.getItemInHand(h);
                if (s.getItem() instanceof BitBagItem) {
                    mat = s.getOrDefault(ModComponents.BAG, BagContents.EMPTY).selectedState();
                    if (mat != null) break;
                }
            }
        }
        if (mat == null) {
            VoxelGrid<BlockState> g = ChiselOps.read(level, p.pos(), true);
            if (g != null) mat = g.dominantMaterial();
        }
        if (mat == null) {
            flash(player, Component.translatable("chysalis.msg.pad_hold_bits"));
            return;
        }
        Skills.Skill skill = Skills.of(player, Skills.Tool.CHISEL);
        int size = skill.fitSize(ChiselOps.BrushSettings.of(p.arg(0, 1), 0, 0).size(), dev.chysalis.voxel.Brush.SIZES);
        if (size < 0) {
            flash(player, Component.translatable("chysalis.msg.skill_size"));
            return;
        }
        size = Natural.size(size, dev.chysalis.voxel.Brush.SIZES, skill::size, Natural.intensity(), player.getRandom());
        int[] o = Natural.wobble(p.face(), size, Natural.intensity(), player.getRandom());
        int vx = Math.floorMod(p.arg(3, 0) + o[0], 16), vy = Math.floorMod(p.arg(4, 0) + o[1], 16), vz = Math.floorMod(p.arg(5, 0) + o[2], 16);
        ChiselOps.BrushSettings brush = ChiselOps.BrushSettings.of(size, p.arg(1, 0), p.arg(2, 0));
        BlockState here = level.getBlockState(p.pos());
        if (!ChiselRules.isChiseled(here) && !here.canBeReplaced() && !ChiselRules.canChisel(level, p.pos(), here)) {
            flash(player, Component.translatable("chysalis.msg.cant_chisel", ChiselRules.whyNot(level, p.pos(), here)));
            return;
        }
        ChiselOps.payFill(player, level, p.pos(), vx, vy, vz, ChiselOps.axisOf(p.face()), mat, p.face().getOpposite(), brush);
        if (player.getMainHandItem().getItem() instanceof ChiselItem) wear(player, player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }
}
