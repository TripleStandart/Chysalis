package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Stamp state on the item: the saved 16x16 depth pattern (null = none yet), the mode (false = carve the
 * pattern, true = reset a side), and texture: -1 = the stamp works with patterns, otherwise it is a texture
 * stamp and this is the {@link dev.chysalis.voxel.TextureStyle} it gives to the connected bits it touches.
 */
public record StampData(byte[] pattern, boolean reset, int texture) {
    public static final StampData EMPTY = new StampData(null, false, -1);

    public StampData(byte[] pattern, boolean reset) {
        this(pattern, reset, -1);
    }

    private static final Codec<byte[]> BYTES = Codec.BYTE_BUFFER.xmap(
            b -> {
                byte[] a = new byte[b.remaining()];
                b.duplicate().get(a);
                return a.length == 256 ? a : new byte[0];
            },
            ByteBuffer::wrap);

    public static final Codec<StampData> CODEC = RecordCodecBuilder.create(i -> i.group(
            BYTES.optionalFieldOf("pattern", new byte[0]).forGetter(s -> s.pattern == null ? new byte[0] : s.pattern),
            Codec.BOOL.optionalFieldOf("reset", false).forGetter(StampData::reset),
            Codec.INT.optionalFieldOf("texture", -1).forGetter(StampData::texture)
    ).apply(i, (p, r, t) -> new StampData(p.length == 256 ? p : null, r, t)));

    public static final StreamCodec<ByteBuf, StampData> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public boolean hasPattern() {
        return pattern != null && dev.chysalis.voxel.StampPattern.total(pattern) > 0;
    }

    public StampData withPattern(byte[] p) {
        return new StampData(p, reset, texture);
    }

    public StampData withReset(boolean r) {
        return new StampData(pattern, r, texture);
    }

    public boolean textures() {
        return texture >= 0;
    }

    public StampData withTexture(int t) {
        return new StampData(pattern, reset, t);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StampData s && s.reset == reset && s.texture == texture && Arrays.equals(s.pattern, pattern);
    }

    @Override
    public int hashCode() {
        return (Arrays.hashCode(pattern) * 31 + (reset ? 1 : 0)) * 31 + texture;
    }
}
