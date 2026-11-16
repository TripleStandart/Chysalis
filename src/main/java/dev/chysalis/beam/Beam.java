package dev.chysalis.beam;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.voxel.BeamMath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * One beam in the world registry (spec 17.1): id, ends A and B, width W, material, length L in bits,
 * whether it was paid for, texture orientation (0..23), mirror flag and its collision cells.
 */
public record Beam(int id, List<Double> a, List<Double> b, int width, BlockState material, int length,
                   boolean paid, int orient, boolean mirror, List<BlockPos> cells) {

    public static final Codec<Beam> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(Beam::id),
            Codec.DOUBLE.listOf().fieldOf("a").forGetter(Beam::a),
            Codec.DOUBLE.listOf().fieldOf("b").forGetter(Beam::b),
            Codec.INT.fieldOf("width").forGetter(Beam::width),
            BlockState.CODEC.fieldOf("material").forGetter(Beam::material),
            Codec.INT.fieldOf("length").forGetter(Beam::length),
            Codec.BOOL.fieldOf("paid").forGetter(Beam::paid),
            Codec.INT.optionalFieldOf("orient", 0).forGetter(Beam::orient),
            Codec.BOOL.optionalFieldOf("mirror", false).forGetter(Beam::mirror),
            BlockPos.CODEC.listOf().optionalFieldOf("cells", List.of()).forGetter(Beam::cells)
    ).apply(i, Beam::new));

    public double[] start() {
        return new double[]{a.get(0), a.get(1), a.get(2)};
    }

    public double[] end() {
        return new double[]{b.get(0), b.get(1), b.get(2)};
    }

    public BeamMath.Geom geom() {
        return BeamMath.of(a.get(0), a.get(1), a.get(2), b.get(0), b.get(1), b.get(2), width, id);
    }

    public long cost() {
        return BeamMath.cost(width, length);
    }

    public Beam withOrient(int o, boolean m) {
        return new Beam(id, a, b, width, material, length, paid, Math.floorMod(o, 24), m, cells);
    }

    public static List<Double> list(double[] p) {
        return List.of(p[0], p[1], p[2]);
    }
}
