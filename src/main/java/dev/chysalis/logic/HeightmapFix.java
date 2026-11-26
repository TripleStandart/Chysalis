package dev.chysalis.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Chiseled and shaped blocks block rain since 0.3.8 (tag #minecraft:blocks_motion_in_heightmap). Heightmaps saved before that
 * still let rain through until the column changes, so every loaded chiseled / shaped block re-checks its
 * column once, a tick after it loads (never while its chunk is still loading).
 */
public final class HeightmapFix {
    private record Pending(Level level, BlockPos pos, int tries) {}

    private static final Queue<Pending> SERVER = new ConcurrentLinkedQueue<>(), CLIENT = new ConcurrentLinkedQueue<>();

    private HeightmapFix() {}

    public static void queue(Level level, BlockPos pos) {
        (level.isClientSide() ? CLIENT : SERVER).add(new Pending(level, pos.immutable(), 0));
    }

    public static void runServer() {
        run(SERVER);
    }

    public static void runClient() {
        run(CLIENT);
    }

    private static void run(Queue<Pending> q) {
        int n = Math.min(q.size(), 4096);
        for (int i = 0; i < n; i++) {
            Pending p = q.poll();
            if (p == null) return;
            try {
                var source = p.level().getChunkSource();
                LevelChunk chunk = source.getChunkNow(p.pos().getX() >> 4, p.pos().getZ() >> 4);
                if (chunk == null) {
                    if (p.tries() < 40) q.add(new Pending(p.level(), p.pos(), p.tries() + 1));
                    continue;
                }
                BlockState st = chunk.getBlockState(p.pos());
                // blocks saved before glowing bits shone (0.3.9): set their light once
                if (!p.level().isClientSide()) {
                    var be = chunk.getBlockEntity(p.pos());
                    if (be instanceof dev.chysalis.block.ChiseledBlockEntity c) {
                        c.syncLight();
                        c.markHeightmapChecked();
                    }
                    else if (be instanceof dev.chysalis.block.ShapedBlockEntity s) s.syncLight();
                    st = chunk.getBlockState(p.pos());
                }
                if (!Heightmap.Types.MOTION_BLOCKING.isOpaque().test(st)) continue;
                int x = p.pos().getX() & 15, z = p.pos().getZ() & 15;
                chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING).update(x, p.pos().getY(), z, st);
                chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES).update(x, p.pos().getY(), z, st);
            } catch (RuntimeException e) {
                // a heightmap is cosmetic here; never break the tick for it
            }
        }
    }
}
