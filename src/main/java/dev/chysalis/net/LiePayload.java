package dev.chysalis.net;

import dev.chysalis.Chysalis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the player lies down (true) or stands up (false). */
public record LiePayload(boolean lying) implements CustomPacketPayload {
    public static final Type<LiePayload> TYPE = new Type<>(Chysalis.id("lie"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LiePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, LiePayload::lying, LiePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
