package dev.chysalis.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Natural chiseling: an unsteady hand. Each action is imperfect only with probability intensity/100
 * ({@link #roll}); then the aim slips a voxel or so and the size may be one step off (chisel, bits, pad,
 * stamp), smooth shapes get dents, copies chip at corners. Intensity 0 changes nothing.
 */
public final class Natural {
    private Natural() {}

    private static final ThreadLocal<Integer> INTENSITY = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<RandomSource> RANDOM = new ThreadLocal<>();

    public static void run(int intensity, RandomSource random, Runnable action) {
        int before = INTENSITY.get();
        RandomSource r0 = RANDOM.get();
        INTENSITY.set(Skills.clampNatural(intensity));
        RANDOM.set(random);
        try {
            action.run();
        } finally {
            INTENSITY.set(before);
            RANDOM.set(r0);
        }
    }

    /**
     * Whether this one action comes out imperfect at all: with probability intensity/100 the intensity is
     * kept, otherwise 0 (the action does exactly what was aimed). At 10% nine actions in ten are exact.
     */
    public static int roll(int intensity, RandomSource r) {
        int i = Skills.clampNatural(intensity);
        return i > 0 && r.nextInt(100) < i ? i : 0;
    }

    public static int intensity() {
        return INTENSITY.get();
    }

    public static boolean active() {
        return INTENSITY.get() > 0 && RANDOM.get() != null;
    }

    /**
     * Leave out this voxel? edge is 0 at the centre of what is being made and 1 at its rim; at full
     * intensity about half the rim goes missing, the centre stays.
     */
    public static boolean skip(double edge) {
        if (!active()) return false;
        double e = Math.max(0, Math.min(1, edge));
        return RANDOM.get().nextDouble() < INTENSITY.get() / 100.0 * 0.5 * e * e;
    }

    /** Same with a flat chance (scaled by intensity), for things without a centre. */
    public static boolean skipFlat(double atFull) {
        return active() && RANDOM.get().nextDouble() < INTENSITY.get() / 100.0 * atFull;
    }

    /** Edge value of voxel (x, y, z) in a brush of this size centred on (cx, cy, cz). */
    public static double edge(int x, int y, int z, int cx, int cy, int cz, int size) {
        double r = Math.max(1, size / 2.0);
        int d = Math.max(Math.abs(x - cx), Math.max(Math.abs(y - cy), Math.abs(z - cz)));
        return Math.min(1, d / r);
    }

    /** Random whole-voxel offset along each axis in the face's plane, up to r. */
    public static int[] wobble(Direction face, int size, int intensity, RandomSource r) {
        int[] o = new int[3];
        if (intensity <= 0) return o;
        // a small slip: one voxel, up to a quarter of the brush at full intensity
        int reach = Math.max(1, (int) Math.round(intensity / 100.0 * size / 4.0));
        int axis = face.getAxis().ordinal();
        for (int a = 0; a < 3; a++) if (a != axis) o[a] = r.nextInt(2 * reach + 1) - reach;
        return o;
    }

    /** The hit point moved by a wobble, kept inside the clicked block (so the same block is aimed). */
    public static Vec3 aim(BlockPos pos, Vec3 hit, Direction face, int size, int intensity, RandomSource r) {
        if (intensity <= 0) return hit;
        int[] o = wobble(face, size, intensity, r);
        double e = 1e-3;
        double x = clamp(hit.x + o[0] / 16.0, pos.getX() + e, pos.getX() + 1 - e);
        double y = clamp(hit.y + o[1] / 16.0, pos.getY() + e, pos.getY() + 1 - e);
        double z = clamp(hit.z + o[2] / 16.0, pos.getZ() + e, pos.getZ() + 1 - e);
        // keep the hit on the clicked face's plane
        switch (face.getAxis()) {
            case X -> x = hit.x;
            case Y -> y = hit.y;
            default -> z = hit.z;
        }
        return new Vec3(x, y, z);
    }

    /** Sometimes a size one step off (still one the player may use). */
    public static int size(int size, int[] all, java.util.function.IntPredicate allowed, int intensity, RandomSource r) {
        if (intensity <= 0 || r.nextDouble() >= 0.25 + intensity / 400.0) return size;
        int i = java.util.Arrays.binarySearch(all, size);
        if (i < 0) return size;
        int j = i + (r.nextBoolean() ? 1 : -1);
        return j >= 0 && j < all.length && allowed.test(all[j]) ? all[j] : size;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
