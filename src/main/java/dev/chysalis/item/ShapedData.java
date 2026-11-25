package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a carried Shaped Block is: its material, shape id and how imperfect it was made (natural chiseling
 * intensity 0-100; placing dents it again by that much, with a new pattern). Orientation comes from placing.
 */
public record ShapedData(BlockState material, String shape, int rough) {
    public static final Codec<ShapedData> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("material").forGetter(ShapedData::material),
            Codec.STRING.fieldOf("shape").forGetter(ShapedData::shape),
            Codec.INT.optionalFieldOf("rough", 0).forGetter(ShapedData::rough)
    ).apply(i, ShapedData::new));

    public ShapedData(BlockState material, String shape) {
        this(material, shape, 0);
    }

    public static final StreamCodec<ByteBuf, ShapedData> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);
}
