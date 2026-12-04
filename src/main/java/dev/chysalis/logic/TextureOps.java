package dev.chysalis.logic;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.StampData;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.TextureStyle;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The texture stamp: gives a texture style (rims / no rims / block grid, texture rotation) to the bits of
 * one material connected to the clicked bit (6-connected, on into neighbouring chiseled blocks), and picks
 * the style of clicked bits up. Free: no bits change hands.
 */
public final class TextureOps {
    private TextureOps() {}

    /** Right-click: style the connected bits. */
    public static void apply(ServerPlayer player, ServerLevel level, ToolPayload p, int style) {
        BlockPos pos = p.pos();
        if (!level.mayInteract(player, pos)) return;
        VoxelGrid<BlockState> first = ChiselOps.read(level, pos, true);
        if (first == null) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.stamp_cant"));
            return;
        }
        int[] v = ChiselOps.insideVoxel(pos, p.hit(), p.face());
        int idx = Voxels.index(v[0], v[1], v[2]);
        BlockState mat = first.material(idx);
        if (mat == null) {
            ToolOps.flash(player, Component.translatable("chysalis.msg.texture_nothing"));
            return;
        }
        Map<BlockPos, VoxelGrid<BlockState>> grids = new HashMap<>();
        grids.put(pos.immutable(), first.copy());
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        int ox = pos.getX() * 16, oy = pos.getY() * 16, oz = pos.getZ() * 16;
        q.add(new int[]{ox + v[0], oy + v[1], oz + v[2]});
        int limit = Math.max(16, ChysalisConfig.wandMaxBits);
        Map<BlockPos, Set<Integer>> hit = new LinkedHashMap<>();
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty() && seen.size() < limit) {
            int[] c = q.poll();
            long key = BlockPos.asLong(c[0], c[1], c[2]);
            if (!seen.add(key)) continue;
            BlockPos bp = new BlockPos(Math.floorDiv(c[0], 16), Math.floorDiv(c[1], 16), Math.floorDiv(c[2], 16));
            VoxelGrid<BlockState> g = grids.get(bp);
            if (g == null && !grids.containsKey(bp)) {
                // other blocks: only chiseled ones (a plain wall next to the clicked block is not converted)
                g = ChiselRules.isChiseled(level.getBlockState(bp)) && level.mayInteract(player, bp)
                        ? ChiselOps.read(level, bp, true) : null;
                if (g != null) g = g.copy();
                grids.put(bp.immutable(), g);
            }
            if (g == null) continue;
            int i = Voxels.index(Math.floorMod(c[0], 16), Math.floorMod(c[1], 16), Math.floorMod(c[2], 16));
            if (!mat.equals(g.material(i))) continue;
            hit.computeIfAbsent(bp.immutable(), k -> new HashSet<>()).add(i);
            for (int[] d : dirs) q.add(new int[]{c[0] + d[0], c[1] + d[1], c[2] + d[2]});
        }
        int changed = 0;
        for (var e : hit.entrySet()) {
            VoxelGrid<BlockState> g = grids.get(e.getKey());
            int to = g.materialIndex(mat, style);
            if (to < 0) continue; // palette full
            for (int i : e.getValue()) {
                if (g.get(i) != to) {
                    g.set(i, to);
                    changed++;
                }
            }
            ChiselOps.write(level, e.getKey(), g);
        }
        if (changed > 0) level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 0.6f, 1.2f);
        else ToolOps.flash(player, Component.translatable("chysalis.msg.texture_same"));
    }

    /** Left-click: the stamp takes the style of the clicked bits. */
    public static void pick(ServerPlayer player, ServerLevel level, ToolPayload p, ItemStack stack) {
        VoxelGrid<BlockState> g = ChiselOps.read(level, p.pos(), true);
        if (g == null) return;
        int[] v = ChiselOps.insideVoxel(p.pos(), p.hit(), p.face());
        int m = g.get(Voxels.index(v[0], v[1], v[2]));
        if (m == 0) return;
        int style = g.style(m);
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        stack.set(ModComponents.STAMP, d.withTexture(style));
        ToolOps.flash(player, Component.translatable("chysalis.msg.texture_picked",
                Component.translatable("chysalis.texture.mode." + TextureStyle.mode(style)), TextureStyle.rotation(style) * 90));
    }
}
