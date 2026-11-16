package dev.chysalis.logic;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which plain blocks a player turned into chiseled blocks (last 32, this session), so
 * /chysalis undo can put the original block back when a block turns out not to play nicely.
 */
public final class UndoLog {
    private record Entry(ResourceKey<Level> dimension, BlockPos pos, BlockState original) {}

    private static final Map<UUID, Deque<Entry>> LOG = new ConcurrentHashMap<>();

    private UndoLog() {}

    static void record(Level level, BlockPos pos, BlockState original) {
        UUID actor = ChiselRules.actor();
        if (actor == null) return;
        Deque<Entry> d = LOG.computeIfAbsent(actor, k -> new ArrayDeque<>());
        d.removeIf(e -> e.pos().equals(pos) && e.dimension().equals(level.dimension()));
        d.addLast(new Entry(level.dimension(), pos.immutable(), original));
        while (d.size() > 32) d.removeFirst();
    }

    /** Restores the most recently chiseled block of this player. Returns the block restored, or null. */
    public static Block undo(ServerPlayer player) {
        Deque<Entry> d = LOG.get(player.getUUID());
        ServerLevel level = (ServerLevel) player.level();
        while (d != null && !d.isEmpty()) {
            Entry e = d.pollLast();
            if (!e.dimension().equals(level.dimension())) continue;
            if (!(level.getBlockEntity(e.pos()) instanceof ChiseledBlockEntity be)) continue; // already gone / restored
            VoxelGrid<BlockState> g = be.copyGrid();
            if (g.palette().size() != 1 || !g.palette().get(0).equals(e.original())) {
                ServerCompat.actionBar(player, Component.translatable("chysalis.msg.undo_changed"));
                return null;
            }
            int expected = 0;
            if (ChiselRules.isFull(level, e.pos(), e.original())) expected = Voxels.SIZE;
            else for (byte b : ChiselRules.shapeMask(level, e.pos(), e.original())) expected += b;
            int missing = Math.max(0, expected - g.filledCount());
            Component need = ToolOps.missingBits(player, Map.of(e.original(), missing));
            if (missing > 0 && need != null) {
                d.addLast(e);
                ServerCompat.actionBar(player, need);
                return null;
            }
            if (missing > 0) ToolOps.pay(player, Map.of(e.original(), missing));
            level.setBlock(e.pos(), e.original(), Block.UPDATE_ALL);
            return e.original().getBlock();
        }
        ServerCompat.actionBar(player, Component.translatable("chysalis.msg.undo_nothing"));
        return null;
    }
}
