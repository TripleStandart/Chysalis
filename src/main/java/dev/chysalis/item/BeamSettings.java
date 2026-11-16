package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.voxel.BeamMath;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/** Beam Tool settings on the item: material (empty = none chosen), width in bits, snapping mode. */
public record BeamSettings(Optional<BlockState> material, int width, int snap) {
    /** Defaults on a new tool: no material, width 2, bit grid. */
    public static final BeamSettings DEFAULT = new BeamSettings(Optional.empty(), 2, BeamMath.SNAP_BIT);

    public static final Codec<BeamSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.optionalFieldOf("material").forGetter(BeamSettings::material),
            Codec.INT.optionalFieldOf("width", 2).forGetter(BeamSettings::width),
            Codec.INT.optionalFieldOf("snap", BeamMath.SNAP_BIT).forGetter(BeamSettings::snap)
    ).apply(i, BeamSettings::new));

    public static final StreamCodec<ByteBuf, BeamSettings> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public BeamSettings {
        if (!BeamMath.validWidth(width)) width = 2;
        if (snap < 0 || snap >= BeamMath.SNAP_COUNT) snap = BeamMath.SNAP_BIT;
    }

    public BlockState materialOrNull() {
        return material.orElse(null);
    }
}
