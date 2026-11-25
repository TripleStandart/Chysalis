package dev.chysalis.logic;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BitBagItem;
import dev.chysalis.item.BitItem;
import dev.chysalis.item.ChiselItem;
import dev.chysalis.item.WrenchItem;
import dev.chysalis.net.ChiselActionPayload;
import dev.chysalis.net.ChiselActionPayload.Action;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.Brush;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.VoxelTransforms;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server-side editing operations (tools.lua {@code carve / fill_brush / add_voxels / pay_fill} and
 * {@code wrench_apply}). Every action is validated here; the client only reports where it clicked.
 */
public final class ChiselOps {
    private ChiselOps() {}

    /** Brush as sent by the client, sanitised. */
    public record BrushSettings(int size, Brush.Shape shape, int extrude) {
        static BrushSettings of(ChiselActionPayload p) {
            return of(p.size(), p.shape(), p.extrude());
        }

        public static BrushSettings of(int size, int shape, int extrude) {
            return new BrushSettings(Brush.validSize(size) ? size : 1, Brush.Shape.byId(shape),
                    Brush.validExtrude(extrude) ? extrude : 0);
        }
    }

    public static void handle(ServerPlayer player, ChiselActionPayload p) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos pos = p.pos();
        if (player.isSpectator() || !player.mayBuild()) return;
        if (!ServerCompat.inReach(player, pos)) return;
        if (!level.mayInteract(player, pos)) return;
        if (!new AABB(pos).inflate(0.02).contains(p.hit())) return;

        ItemStack stack = player.getItemInHand(p.hand());
        BrushSettings brush0 = BrushSettings.of(p);
        boolean wrenching = p.action() == Action.ROTATE || p.action() == Action.ROTATE_BACK || p.action() == Action.MIRROR;
        Skills.Tool tool = wrenching ? Skills.Tool.WRENCH : p.action() == Action.PLACE ? Skills.Tool.BITS : Skills.Tool.CHISEL;
        String mode = switch (p.action()) {
            case CARVE -> "carve";
            case RESTORE -> "add";
            case PLACE -> "place";
            case MIRROR -> "mirror";
            default -> "turn";
        };
        if (!Skills.allow(player, tool, mode, wrenching ? null : brush0.shape().name())) return;
        if (!wrenching && brush0.extrude() > 0 && !Skills.allow(player, tool, "extrude", null)) return;
        Vec3 hit = p.hit();
        int natural = 0;
        net.minecraft.util.RandomSource random = Skills.random(player);
        if (!wrenching) {
            Skills.Skill skill = Skills.of(player, tool);
            int size = skill.fitSize(brush0.size(), Brush.SIZES);
            if (size < 0) {
                flash(player, Component.translatable("chysalis.msg.skill_size"));
                return;
            }
            natural = Skills.natural(player, tool);
            size = Natural.size(size, Brush.SIZES, skill::size, natural, random);
            hit = Natural.aim(pos, hit, p.face(), size, natural, random);
            brush0 = new BrushSettings(size, brush0.shape(), brush0.extrude());
        }
        BrushSettings brush = brush0;
        Vec3 aim = hit;
        Natural.run(natural, random, () -> dispatch(player, level, pos, aim, p, brush, stack));
    }

    private static void dispatch(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit, ChiselActionPayload p,
                                 BrushSettings brush, ItemStack stack) {
        switch (p.action()) {
            case CARVE -> {
                if (stack.getItem() instanceof ChiselItem && carve(player, level, pos, hit, p.face(), brush) > 0) {
                    stack.hurtAndBreak(1, player, ServerCompat.slot(p.hand()));
                }
            }
            case RESTORE -> {
                if (stack.getItem() instanceof ChiselItem && restore(player, level, pos, hit, p.face(), brush) > 0) {
                    stack.hurtAndBreak(1, player, ServerCompat.slot(p.hand()));
                }
            }
            case PLACE -> place(player, level, pos, hit, p.face(), brush, stack);
            case ROTATE, ROTATE_BACK, MIRROR -> {
                if (stack.getItem() instanceof WrenchItem && wrench(player, level, pos, p.face(), p.action())) {
                    stack.hurtAndBreak(1, player, ServerCompat.slot(p.hand()));
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Reading / writing chiseled data
    // ------------------------------------------------------------------------------------------------

    /** Voxel data of the block at pos: chiseled data, a plain full chiselable block as a full grid, else null. */
    public static VoxelGrid<BlockState> read(Level level, BlockPos pos) {
        return read(level, pos, false);
    }

    /** As {@link #read(Level, BlockPos)}; allowPartial also reads slabs, stairs etc. (Chisel only). */
    public static VoxelGrid<BlockState> read(Level level, BlockPos pos, boolean allowPartial) {
        BlockState state = level.getBlockState(pos);
        if (ChiselRules.isChiseled(state)) {
            return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be ? be.copyGrid() : null;
        }
        if (ChiselRules.whyNot(level, pos, state, allowPartial) != null) return null;
        return ChiselRules.gridOf(level, pos, state);
    }

    /**
     * Stores voxel data at pos (spec 2.2). An empty grid becomes air. A grid of one single material that
     * is exactly that block's own shape turns back into the plain original block: all 4096 voxels for a
     * full cube (same block state, so log axis, colours etc. are kept), or the slab / stair shape for a
     * partial block that was carved and restored again.
     */
    public static void write(Level level, BlockPos pos, VoxelGrid<BlockState> grid) {
        int filled = grid.normalize();
        if (filled == 0) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        BlockState original = originalBlock(level, pos, grid, filled);
        if (original != null) {
            level.setBlock(pos, original, Block.UPDATE_ALL);
            return;
        }
        BlockState before = level.getBlockState(pos);
        if (!ChiselRules.isChiseled(before)) {
            if (!before.isAir() && !before.canBeReplaced()) UndoLog.record(level, pos, before);
            level.setBlock(pos, ModBlocks.CHISELED.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) {
            be.setGrid(grid);
        }
    }

    /** The plain block this (normalized) grid is identical to, or null if it must stay chiseled. */
    static BlockState originalBlock(Level level, BlockPos pos, VoxelGrid<BlockState> grid, int filled) {
        if (grid.palette().size() != 1) return null;
        BlockState only = grid.palette().get(0);
        if (ChiselRules.isFull(level, pos, only)) return filled == Voxels.SIZE ? only : null;
        byte[] mask = ChiselRules.shapeMask(level, pos, only);
        byte[] raw = grid.raw();
        for (int i = 0; i < Voxels.SIZE; i++) {
            if ((mask[i] != 0) != (raw[i] != 0)) return null;
        }
        return only;
    }

    // ------------------------------------------------------------------------------------------------
    // Picking
    // ------------------------------------------------------------------------------------------------

    /** The voxel just inside the clicked surface: {x, y, z}, each 0..15. */
    public static int[] insideVoxel(BlockPos pos, Vec3 hit, Direction face) {
        double e = 0.05; // a twentieth of a voxel, pushes the point off the surface into the block
        return new int[]{
                clamp((int) Math.floor((hit.x - pos.getX()) * 16 - face.getStepX() * e)),
                clamp((int) Math.floor((hit.y - pos.getY()) * 16 - face.getStepY() * e)),
                clamp((int) Math.floor((hit.z - pos.getZ()) * 16 - face.getStepZ() * e)),
        };
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(Voxels.M, v));
    }

    static int sign(Direction d) {
        return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
    }

    public static int axisOf(Direction face) {
        return switch (face.getAxis()) {
            case X -> Voxels.AXIS_X;
            case Y -> Voxels.AXIS_Y;
            case Z -> Voxels.AXIS_Z;
        };
    }

    static void flash(ServerPlayer player, Component msg) {
        ServerCompat.actionBar(player, msg);
    }

    static void sound(Level level, BlockPos pos, BlockState mat, boolean place) {
        SoundEvent ev = place ? mat.getSoundType().getPlaceSound() : mat.getSoundType().getBreakSound();
        level.playSound(null, pos, ev, SoundSource.BLOCKS, 0.6f, 1.0f);
    }

    // ------------------------------------------------------------------------------------------------
    // Chisel
    // ------------------------------------------------------------------------------------------------

    /**
     * Carves the brush at the clicked voxel. With extrude on, the brush is swept through the block and
     * on through the next blocks in that row (away from the clicked face). Returns voxels removed.
     */
    public static int carve(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit, Direction face, BrushSettings brush) {
        BlockState target = level.getBlockState(pos);
        if (!ChiselRules.isChiseled(target)) {
            Component why = ChiselRules.whyNot(level, pos, target, true);
            if (why != null) {
                flash(player, Component.translatable("chysalis.msg.cant_chisel", why));
                return 0;
            }
        }
        int[] v = insideVoxel(pos, hit, face);
        int axis = axisOf(face);
        int[] brushSet = Brush.indices(v[0], v[1], v[2], axis, brush.size(), brush.shape());
        if (Natural.active() && brush.extrude() == 0) brushSet = naturalIndices(brushSet, axis, v, brush.size());
        int[] set = brushSet, behind = brushSet;
        int blocks = 1;
        if (brush.extrude() > 0) {
            // from the clicked voxel deeper into the block only, then right through the blocks behind
            Direction into = face.getOpposite();
            set = Brush.extrudeToward(brushSet, axis, sign(into));
            behind = Brush.extrude(brushSet, axis);
            blocks = brush.extrude();
        }

        Map<BlockState, Integer> counts = new LinkedHashMap<>();
        int total = 0;
        boolean sounded = false;
        for (int i = 0; i < blocks; i++) {
            BlockPos bp = pos.relative(face, -i);
            if (i > 0 && !level.mayInteract(player, bp)) break;
            VoxelGrid<BlockState> grid = read(level, bp, true);
            if (grid == null) break;
            int removed = 0;
            BlockState firstMat = null;
            for (int idx : i == 0 ? set : behind) {
                BlockState m = grid.material(idx);
                if (m == null) continue;
                if (Natural.active() && brush.extrude() > 0
                        && Natural.skip(Natural.edge(Voxels.x(idx), Voxels.y(idx), Voxels.z(idx), v[0], v[1], v[2], brush.size()))) continue;
                counts.merge(m, 1, Integer::sum);
                grid.set(idx, 0);
                removed++;
                if (firstMat == null) firstMat = m;
            }
            if (removed > 0) {
                write(level, bp, grid);
                total += removed;
                if (!sounded) {
                    sound(level, bp, firstMat, false);
                    sounded = true;
                }
            }
        }
        if (total > 0 && BitInventory.pays(player)) BitInventory.give(player, counts);
        return total;
    }

    /** Natural outline for an index set inside one block (cells pushed outside the block are dropped). */
    private static int[] naturalIndices(int[] idx, int axis, int[] v, int size) {
        int[] packed = new int[idx.length];
        for (int i = 0; i < idx.length; i++) packed[i] = Brush.pack(Voxels.x(idx[i]), Voxels.y(idx[i]), Voxels.z(idx[i]));
        int[] out = Natural.outline(packed, axis, v[0], v[1], v[2], size);
        java.util.List<Integer> res = new java.util.ArrayList<>();
        for (int p : out) {
            int x = Brush.px(p), y = Brush.py(p), z = Brush.pz(p);
            if (Voxels.inside(x, y, z)) res.add(Voxels.index(x, y, z));
        }
        return res.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Chisel right-click: add voxels of the clicked voxel's material on the clicked face, with the brush
     * size; on the block's edge it grows into the neighbouring block (air, or chiseled / chiselable).
     */
    public static int restore(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit, Direction face, BrushSettings brush) {
        BlockState here = level.getBlockState(pos);
        if (!ChiselRules.isChiseled(here) && !ChiselRules.canChisel(level, pos, here)) return 0;
        VoxelGrid<BlockState> grid = read(level, pos, true);
        if (grid == null) return 0;
        int[] v = insideVoxel(pos, hit, face);
        BlockState mat = grid.material(Voxels.index(v[0], v[1], v[2]));
        if (mat == null) return 0;
        int tx = v[0] + face.getStepX(), ty = v[1] + face.getStepY(), tz = v[2] + face.getStepZ();
        BlockPos target = pos;
        if (!Voxels.inside(tx, ty, tz)) {
            target = pos.relative(face);
            tx = Math.floorMod(tx, Voxels.N);
            ty = Math.floorMod(ty, Voxels.N);
            tz = Math.floorMod(tz, Voxels.N);
            if (!ServerCompat.inReach(player, target) || !level.mayInteract(player, target)) return 0;
        }
        return payFill(player, level, target, tx, ty, tz, axisOf(face), mat, face, brush);
    }

    /** Bits / bag right-click: add voxels on the clicked face, possibly in the neighbouring block. */
    public static void place(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit, Direction face,
                             BrushSettings brush, ItemStack stack) {
        BlockState mat;
        if (stack.getItem() instanceof BitItem) {
            mat = stack.get(ModComponents.BIT_MATERIAL);
        } else if (stack.getItem() instanceof BitBagItem) {
            mat = stack.getOrDefault(ModComponents.BAG, BagContents.EMPTY).selectedState();
            if (mat == null) {
                flash(player, Component.translatable("chysalis.msg.bag_empty"));
                return;
            }
        } else {
            return;
        }
        if (mat == null) return;
        if (stack.getItem() instanceof BitBagItem && BitInventory.pays(player) && BitInventory.count(player, mat) == 0) {
            // the selection is sticky: never silently switch material, just tell the player
            flash(player, Component.translatable("chysalis.msg.bag_ran_out", mat.getBlock().getName()));
            return;
        }
        int[] v = insideVoxel(pos, hit, face);
        int tx = v[0] + face.getStepX(), ty = v[1] + face.getStepY(), tz = v[2] + face.getStepZ();
        BlockPos target = pos;
        if (!Voxels.inside(tx, ty, tz)) {
            target = pos.relative(face);
            tx = Math.floorMod(tx, Voxels.N);
            ty = Math.floorMod(ty, Voxels.N);
            tz = Math.floorMod(tz, Voxels.N);
            if (!ServerCompat.inReach(player, target) || !level.mayInteract(player, target)) return;
        }
        // an extruded brush grows outward from the clicked face (and on into the next blocks)
        int placed = payFill(player, level, target, tx, ty, tz, axisOf(face), mat, face, brush);
        if (placed > 0 && stack.getItem() instanceof BitBagItem && BitInventory.pays(player)
                && BitInventory.count(player, mat) == 0) {
            flash(player, Component.translatable("chysalis.msg.bag_ran_out", mat.getBlock().getName()));
        }
    }

    /**
     * Fill paid with bits (unless creative / drop_bits off). All or nothing: if the bits carried can't make
     * the whole shape, nothing is placed and the player is told how many are missing. Returns voxels placed.
     */
    public static int payFill(ServerPlayer player, ServerLevel level, BlockPos pos, int tx, int ty, int tz, int axis,
                       BlockState mat, Direction dir, BrushSettings brush) {
        Map<BlockPos, VoxelGrid<BlockState>> plan = new LinkedHashMap<>();
        int need = planFill(player, level, pos, tx, ty, tz, axis, mat, dir, brush, plan);
        if (need <= 0) return 0;
        boolean paying = BitInventory.pays(player);
        if (paying) {
            int have = BitInventory.count(player, mat);
            if (have < need) {
                flash(player, Component.translatable("chysalis.msg.not_enough_bits", need, mat.getBlock().getName(), have));
                level.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.VILLAGER_NO,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.4f);
                return 0;
            }
        }
        commit(level, plan, mat, true);
        if (paying) BitInventory.take(player, mat, need);
        return need;
    }

    /** Writes planned grids; one sound at the first changed block. */
    static void commit(ServerLevel level, Map<BlockPos, VoxelGrid<BlockState>> plan, BlockState mat, boolean place) {
        boolean sounded = false;
        for (var e : plan.entrySet()) {
            write(level, e.getKey(), e.getValue());
            if (!sounded) {
                sound(level, e.getKey(), mat, place);
                sounded = true;
            }
        }
    }

    /** The grid at bp for adding bits (a copy), or null if bits can't go there. */
    static VoxelGrid<BlockState> gridForAdding(ServerPlayer player, ServerLevel level, BlockPos bp) {
        if (!level.mayInteract(player, bp)) return null;
        BlockState here = level.getBlockState(bp);
        if (ChiselRules.isChiseled(here) || ChiselRules.canChisel(level, bp, here)) return read(level, bp);
        if (here.canBeReplaced() && here.getFluidState().isEmpty()) return VoxelGrid.empty();
        if (here.isAir()) return VoxelGrid.empty();
        return null;
    }

    /**
     * Works out the brush fill around voxel (tx, ty, tz) of the block at pos without changing the world:
     * changed grids go into plan, returns the number of voxels it would place. Free and sphere brushes
     * spill into neighbouring blocks; an extruded brush sweeps on in direction dir through the next blocks.
     */
    static int planFill(ServerPlayer player, ServerLevel level, BlockPos pos, int tx, int ty, int tz, int axis,
                        BlockState mat, Direction dir, BrushSettings brush, Map<BlockPos, VoxelGrid<BlockState>> plan) {
        int total = 0;
        if (brush.extrude() > 0) {
            int[] brushSet = Brush.indices(tx, ty, tz, axis, brush.size(), brush.shape());
            int[] set = Brush.extrudeToward(brushSet, axis, sign(dir));
            int[] behind = Brush.extrude(brushSet, axis);
            for (int i = 0; i < brush.extrude(); i++) {
                BlockPos bp = pos.relative(dir, i);
                VoxelGrid<BlockState> grid = plan.containsKey(bp) ? plan.get(bp) : gridForAdding(player, level, bp);
                if (grid == null) break;
                int mi = grid.materialIndex(mat);
                if (mi < 0) {
                    flash(player, Component.translatable("chysalis.msg.palette_full"));
                    break;
                }
                int placed = 0;
                for (int idx : i == 0 ? set : behind) {
                    if (Natural.active() && Natural.skip(Natural.edge(Voxels.x(idx), Voxels.y(idx), Voxels.z(idx), tx, ty, tz, brush.size()))) continue;
                    if (grid.isEmpty(idx)) {
                        grid.set(idx, mi);
                        placed++;
                    }
                }
                if (placed > 0) {
                    plan.put(bp.immutable(), grid);
                    total += placed;
                }
            }
            return total;
        }
        Map<BlockPos, VoxelGrid<BlockState>> grids = new java.util.HashMap<>();
        java.util.Set<BlockPos> refused = new java.util.HashSet<>();
        int[] cells = Natural.outline(Brush.cells(tx, ty, tz, axis, brush.size(), brush.shape()), axis, tx, ty, tz, brush.size());
        for (int p : cells) {
            int x = Brush.px(p), y = Brush.py(p), z = Brush.pz(p);
            BlockPos bp = pos.offset(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16));
            if (refused.contains(bp)) continue;
            VoxelGrid<BlockState> grid = grids.get(bp);
            if (grid == null) {
                grid = bp.equals(pos) || ServerCompat.inReach(player, bp) ? gridForAdding(player, level, bp) : null;
                if (grid == null) {
                    refused.add(bp);
                    continue;
                }
                grids.put(bp, grid);
            }
            int idx = Voxels.index(Math.floorMod(x, 16), Math.floorMod(y, 16), Math.floorMod(z, 16));
            if (!grid.isEmpty(idx)) continue;
            int mi = grid.materialIndex(mat);
            if (mi < 0) {
                flash(player, Component.translatable("chysalis.msg.palette_full"));
                continue;
            }
            grid.set(idx, mi);
            plan.put(bp.immutable(), grid);
            total++;
        }
        return total;
    }

    // ------------------------------------------------------------------------------------------------
    // Wrench
    // ------------------------------------------------------------------------------------------------

    /** Rotate 90 degrees around the clicked face's axis (or back), or mirror along it. Chiseled blocks only. */
    public static boolean wrench(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Action action) {
        BlockState state = level.getBlockState(pos);
        if (ChiselRules.isShaped(state) && level.getBlockEntity(pos) instanceof dev.chysalis.block.ShapedBlockEntity sbe) {
            var d = sbe.data();
            sbe.setData(switch (action) {
                case MIRROR -> d.turned(d.turn(), !d.flip());
                case ROTATE_BACK -> d.turned(d.turn() - 1, d.flip());
                default -> d.turned(d.turn() + 1, d.flip());
            });
            sound(level, pos, d.material(), true);
            return true;
        }
        if (!ChiselRules.isChiseled(state)) {
            dev.chysalis.api.WrenchHandler.Action a = switch (action) {
                case MIRROR -> dev.chysalis.api.WrenchHandler.Action.MIRROR;
                case ROTATE_BACK -> dev.chysalis.api.WrenchHandler.Action.TURN_BACK;
                default -> dev.chysalis.api.WrenchHandler.Action.TURN;
            };
            if (dev.chysalis.api.ChysalisApi.offerWrench(player, level, pos, state, face, a)) return false;
            Component msg = ChiselRules.validTargetMessage(level, pos, state);
            flash(player, msg != null ? msg : Component.translatable("chysalis.msg.wrench_plain"));
            return false;
        }
        VoxelGrid<BlockState> grid = read(level, pos);
        if (grid == null) return false;
        int axis = axisOf(face);
        byte[] out = switch (action) {
            case MIRROR -> VoxelTransforms.mirror(grid.raw(), axis);
            case ROTATE_BACK -> VoxelTransforms.rotate(grid.raw(), axis, 3);
            default -> VoxelTransforms.rotate(grid.raw(), axis, 1);
        };
        grid.replaceVoxels(out);
        write(level, pos, grid);
        return true;
    }

    /** Used by the give command. */
    public static ItemStack bits(BlockState mat, int count) {
        return BitInventory.makeBits(mat, count);
    }
}
