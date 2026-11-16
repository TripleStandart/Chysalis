package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

/** What a carried Shaped Block is: its material and shape id (orientation comes from placing). */
public record ShapedData(BlockState material, String shape) {
    public static final Codec<ShapedData> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("material").forGetter(ShapedData::material),
            Codec.STRING.fieldOf("shape").forGetter(ShapedData::shape)
    ).apply(i, ShapedData::new));

    public static final StreamCodec<ByteBuf, ShapedData> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);
}
