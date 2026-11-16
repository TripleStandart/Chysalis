package dev.chysalis.client;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.VoxelTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Client-side targeting helpers (spec 4). */
public final class ClientAim {
    private ClientAim() {}

    /** Aimed voxel: block, voxel (0..15) and entry face. */
    public record Target(BlockPos pos, int vx, int vy, int vz, Direction face, Vec3 hit) {}

    public static BlockHitResult blockHit() {
        HitResult hr = ClientCompat.crosshairHit();
        return hr instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
    }

    public static BlockHitResult blockHit(double range) {
        HitResult hr = ClientCompat.pick(range);
        return hr instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
    }

    /** Voxel data of a block as seen by the client (chiseled grid, plain chiselable block incl. partial), or null. */
    public static VoxelGrid<BlockState> grid(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (ChiselRules.isChiseled(st)) {
            return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be ? be.gridView() : null;
        }
        if (ChiselRules.whyNot(level, pos, st, true) != null) return null;
        return ChiselRules.gridOf(level, pos, st);
    }

    /** The voxel under the crosshair (exact voxel trace for chiseled blocks). */
    public static Target target() {
        BlockHitResult hit = blockHit();
        var mc = Minecraft.getInstance();
        if (hit == null || mc.level == null || mc.player == null) return null;
        BlockPos pos = hit.getBlockPos();
        Vec3 h = hit.getLocation();
        Direction face = hit.getDirection();
        VoxelGrid<BlockState> g = grid(mc.level, pos);
        if (g != null && ChiselRules.isChiseled(mc.level.getBlockState(pos))) {
            Vec3 eye = mc.player.getEyePosition();
            Vec3 d = mc.player.getLookAngle();
            VoxelTrace.Hit t = VoxelTrace.trace(g.raw(), (eye.x - pos.getX()) * 16, (eye.y - pos.getY()) * 16,
                    (eye.z - pos.getZ()) * 16, d.x, d.y, d.z, 16 * 8);
            if (t != null) {
                Direction f = dir(t.nx(), t.ny(), t.nz(), face);
                return new Target(pos, t.x(), t.y(), t.z(), f, h);
            }
        }
        double e = 0.05;
        int vx = clamp((int) Math.floor((h.x - pos.getX()) * 16 - face.getStepX() * e));
        int vy = clamp((int) Math.floor((h.y - pos.getY()) * 16 - face.getStepY() * e));
        int vz = clamp((int) Math.floor((h.z - pos.getZ()) * 16 - face.getStepZ() * e));
        return new Target(pos, vx, vy, vz, face, h);
    }

    static Direction dir(int nx, int ny, int nz, Direction fallback) {
        if (nx > 0) return Direction.EAST;
        if (nx < 0) return Direction.WEST;
        if (ny > 0) return Direction.UP;
        if (ny < 0) return Direction.DOWN;
        if (nz > 0) return Direction.SOUTH;
        if (nz < 0) return Direction.NORTH;
        return fallback;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(15, v));
    }
}
