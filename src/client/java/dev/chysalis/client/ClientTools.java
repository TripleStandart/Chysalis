package dev.chysalis.client;

import dev.chysalis.voxel.BeamMath;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Transient client tool state: the pending beam start (spec 17.2). */
public final class ClientTools {
    /** Start point of the beam being placed, or null. */
    public static double[] beamStart;

    // ---- wrench: mode, step and the box selection (corners a, b; b null while choosing)
    public enum WrenchMode { TURN, MOVE }
    public static WrenchMode wrenchMode = WrenchMode.TURN;
    public static int wrenchStep = 1;
    /** Chysalis Wand mode (WandOps.BLOCKS ...). */
    public static int wandMode = 0;
    public static net.minecraft.core.BlockPos selA, selB;

    /** The selection's corners as payload ints (empty if there is no complete box). */
    public static int[] selection() {
        if (selA == null) return new int[0];
        net.minecraft.core.BlockPos b = selB != null ? selB : selA;
        return new int[]{selA.getX(), selA.getY(), selA.getZ(), b.getX(), b.getY(), b.getZ()};
    }

    private ClientTools() {}

    /**
     * Beam aim point: where the look ray hits a block surface within 6 blocks, or 3 blocks in front of the
     * eye when aiming at air; then snapped.
     */
    public static double[] beamAim(int snap) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        BlockHitResult hit = ClientAim.blockHit(6.0);
        if (hit != null) {
            Vec3 h = hit.getLocation();
            var bp = hit.getBlockPos();
            return BeamMath.snap(snap, new double[]{h.x, h.y, h.z}, new int[]{bp.getX(), bp.getY(), bp.getZ()},
                    ScreenBasis.axis(hit.getDirection()));
        }
        Vec3 p = mc.player.getEyePosition().add(mc.player.getLookAngle().scale(3));
        return BeamMath.snap(snap == BeamMath.SNAP_FACE ? BeamMath.SNAP_BIT : snap, new double[]{p.x, p.y, p.z}, null, -1);
    }
}
