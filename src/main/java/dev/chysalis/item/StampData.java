package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Stamp state on the item: the saved 16x16 depth pattern (null = none yet) and the mode
 * (false = carve the pattern, true = reset a side).
 */
public record StampData(byte[] pattern, boolean reset) {
    public static final StampData EMPTY = new StampData(null, false);

    private static final Codec<byte[]> BYTES = Codec.BYTE_BUFFER.xmap(
            b -> {
                byte[] a = new byte[b.remaining()];
                b.duplicate().get(a);
                return a.length == 256 ? a : new byte[0];
            },
            ByteBuffer::wrap);

    public static final Codec<StampData> CODEC = RecordCodecBuilder.create(i -> i.group(
            BYTES.optionalFieldOf("pattern", new byte[0]).forGetter(s -> s.pattern == null ? new byte[0] : s.pattern),
            Codec.BOOL.optionalFieldOf("reset", false).forGetter(StampData::reset)
    ).apply(i, (p, r) -> new StampData(p.length == 256 ? p : null, r)));

    public static final StreamCodec<ByteBuf, StampData> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public boolean hasPattern() {
        return pattern != null && dev.chysalis.voxel.StampPattern.total(pattern) > 0;
    }

    public StampData withPattern(byte[] p) {
        return new StampData(p, reset);
    }

    public StampData withReset(boolean r) {
        return new StampData(pattern, r);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StampData s && s.reset == reset && Arrays.equals(s.pattern, pattern);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(pattern) * 31 + (reset ? 1 : 0);
    }
}
