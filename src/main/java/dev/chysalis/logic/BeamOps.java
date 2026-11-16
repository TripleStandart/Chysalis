package dev.chysalis.logic;

import dev.chysalis.beam.Beam;
import dev.chysalis.beam.BeamData;
import dev.chysalis.beam.BeamRegistry;
import dev.chysalis.block.BeamBlockEntity;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.BeamToolItem;
import dev.chysalis.item.CrowbarItem;
import dev.chysalis.item.WrenchItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.BeamMath;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Beams (spec 17, 18): placing, settings, breaking with the Crowbar (exact refund), Wrench texture
 * orientation. The per-world registry is the source of truth; collision cells mirror it.
 */
public final class BeamOps {
    private BeamOps() {}

    static void handle(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        switch (p.op()) {
            case ToolPayload.BEAM_SYNC -> BeamRegistry.sendTo(player);
            case ToolPayload.BEAM_SET -> {
                if (stack.getItem() instanceof BeamToolItem) settings(p, stack);
            }
            case ToolPayload.BEAM_PICK -> {
                if (stack.getItem() instanceof BeamToolItem && ToolOps.aimed(player, level, p)) pick(player, level, p.pos(), stack);
            }
            case ToolPayload.BEAM_PLACE -> {
                if (stack.getItem() instanceof BeamToolItem && p.nums().length >= 6 && player.mayBuild()) place(player, level, p.nums(), stack);
            }
            case ToolPayload.BEAM_BREAK -> {
                if (stack.getItem() instanceof CrowbarItem && ServerCompat.inReach(player, p.pos())) {
                    if (breakAt(player, level, p.pos(), p.hit())) ToolOps.wear(player, stack, p.hand());
                }
            }
            case ToolPayload.BEAM_WRENCH -> {
                if (stack.getItem() instanceof WrenchItem && ServerCompat.inReach(player, p.pos())) {
                    wrench(player, level, p.pos(), p.hit(), p.arg(0, 1), p.arg(1, 0) != 0);
                }
            }
            default -> { }
        }
    }

    static void settings(ToolPayload p, ItemStack stack) {
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        int matId = p.arg(0, -2);
        Optional<BlockState> mat = matId == -2 ? s.material()
                : matId < 0 ? Optional.empty() : Optional.of(Block.stateById(matId));
        stack.set(ModComponents.BEAM_SETTINGS, new BeamSettings(mat, p.arg(1, s.width()), p.arg(2, s.snap())));
    }

    /** "Use the block I look at". */
    static void pick(ServerPlayer player, ServerLevel level, BlockPos pos, ItemStack stack) {
        BlockState state = level.getBlockState(pos);
        BlockState mat = null;
        if (ChiselRules.isChiseled(state) && level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) {
            mat = be.gridView().dominantMaterial();
        } else if (ChiselRules.canChisel(level, pos, state)) {
            mat = state;
        }
        if (mat == null) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.beam_no_bits"));
            return;
        }
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        stack.set(ModComponents.BEAM_SETTINGS, new BeamSettings(Optional.of(mat), s.width(), s.snap()));
        ToolOps.flash(player, Component.translatable("chysalis.msg.beam_material", mat.getBlock().getName()));
    }

    static void place(ServerPlayer player, ServerLevel level, double[] n, ItemStack stack) {
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        BlockState mat = s.materialOrNull();
        if (mat == null) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.beam_choose_material"));
            return;
        }
        double[] a = {n[0], n[1], n[2]}, b = {n[3], n[4], n[5]};
        Vec3 eye = player.getEyePosition();
        double reach = 8 + ChysalisConfig.beamMaxLength;
        if (eye.distanceTo(new Vec3(a[0], a[1], a[2])) > reach || eye.distanceTo(new Vec3(b[0], b[1], b[2])) > 10) return;

        int len = BeamMath.lengthBits(a, b, ChysalisConfig.beamMaxLength * 16);
        if (len < BeamMath.MIN_LENGTH_BITS) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.beam_short"));
            return;
        }
        b = BeamMath.exactEnd(a, b, len);
        long cost = BeamMath.cost(s.width(), len);
        boolean paying = BitInventory.pays(player);
        if (paying) {
            int have = BitInventory.count(player, mat);
            if (have < cost) {
                ToolOps.flash(player, Component.translatable("chysalis.msg.beam_needs", cost, have));
                return;
            }
        }
        BeamData data = BeamRegistry.get(level);
        int id = data.nextId();
        BeamMath.Geom g = BeamMath.of(a[0], a[1], a[2], b[0], b[1], b[2], s.width(), id);
        if (g == null) return;

        List<BlockPos> cells = new ArrayList<>();
        for (int[] c : BeamMath.cells(g)) {
            BlockPos cp = new BlockPos(c[0], c[1], c[2]);
            BlockState here = level.getBlockState(cp);
            if (!here.isAir() && !ChiselRules.isBeam(here)) continue; // the beam passes visually through blocks
            if (!level.mayInteract(player, cp)) {
                ToolOps.flash(player, Component.translatable("chysalis.msg.protected"));
                return;
            }
            cells.add(cp);
        }
        if (paying) BitInventory.take(player, mat, (int) cost);
        Beam beam = new Beam(id, Beam.list(a), Beam.list(b), s.width(), mat, len, paying, 0, false, cells);
        BeamData next = data.with(beam);
        for (BlockPos cp : cells) rebuildCell(level, cp, next);
        BeamRegistry.set(level, next);
        level.playSound(null, BlockPos.containing(a[0], a[1], a[2]), mat.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8f, 1f);
        ToolOps.flash(player, Component.translatable("chysalis.msg.beam_placed", s.width(), s.width(), len, cost));
    }

    /** Recomputes one collision cell from every beam of the registry that claims it. */
    static void rebuildCell(ServerLevel level, BlockPos cp, BeamData data) {
        List<Integer> ids = new ArrayList<>();
        byte[] occ = new byte[Voxels.SIZE];
        for (Beam b : data.beams()) {
            if (!b.cells().contains(cp)) continue;
            BeamMath.Geom g = b.geom();
            if (g == null) continue;
            if (BeamMath.occupancy(g, cp.getX(), cp.getY(), cp.getZ(), occ)) ids.add(b.id());
        }
        BlockState here = level.getBlockState(cp);
        if (ids.isEmpty()) {
            if (ChiselRules.isBeam(here)) level.setBlock(cp, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (!ChiselRules.isBeam(here)) {
            if (!here.isAir()) return;
            level.setBlock(cp, ModBlocks.BEAM.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(cp) instanceof BeamBlockEntity be) be.set(ids, occ);
    }

    /** The beam of a collision cell closest to the hit point, or null. Orphan cells are cleaned up. */
    static Beam beamAt(ServerLevel level, BlockPos pos, Vec3 hit) {
        if (!(level.getBlockEntity(pos) instanceof BeamBlockEntity be)) return null;
        BeamData data = BeamRegistry.get(level);
        Beam best = null;
        double bestD = Double.MAX_VALUE;
        for (int id : be.ids()) {
            Beam b = data.get(id);
            if (b == null || b.geom() == null) continue;
            double d = b.geom().distance(hit.x, hit.y, hit.z);
            if (d < bestD) { bestD = d; best = b; }
        }
        if (best == null) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        return best;
    }

    static boolean breakAt(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit) {
        Beam beam = beamAt(level, pos, hit);
        if (beam == null) return false;
        double[] a = beam.start(), b = beam.end();
        BlockPos mid = BlockPos.containing((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2);
        if (!level.mayInteract(player, mid)) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.protected"));
            return false;
        }
        BeamData next = BeamRegistry.get(level).without(beam.id());
        for (BlockPos cp : beam.cells()) rebuildCell(level, cp, next);
        BeamRegistry.set(level, next);
        level.playSound(null, pos, beam.material().getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8f, 1f);
        if (beam.paid() && !player.isCreative()) {
            int n = (int) beam.cost();
            BitInventory.give(player, Map.of(beam.material(), n));
            ToolOps.flash(player, Component.translatable("chysalis.msg.beam_broken_bits", n));
        } else {
            ToolOps.flash(player, Component.translatable("chysalis.msg.beam_broken"));
        }
        return true;
    }

    static void wrench(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 hit, int delta, boolean mirror) {
        Beam beam = beamAt(level, pos, hit);
        if (beam == null) return;
        if (!level.mayInteract(player, pos)) return;
        Beam changed = mirror ? beam.withOrient(beam.orient(), !beam.mirror()) : beam.withOrient(beam.orient() + delta, beam.mirror());
        BeamRegistry.set(level, BeamRegistry.get(level).with(changed));
        ToolOps.flash(player, mirror ? Component.translatable("chysalis.msg.beam_mirrored")
                : Component.translatable("chysalis.msg.beam_orient", changed.orient() + 1));
    }
}
