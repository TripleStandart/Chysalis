package dev.chysalis.net;

import dev.chysalis.Chysalis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: run a client-side action for a command (currently "pad" = open the Chisel Pad). */
public record ClientCommandPayload(String what) implements CustomPacketPayload {
    public static final Type<ClientCommandPayload> TYPE = new Type<>(Chysalis.id("client_command"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientCommandPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ClientCommandPayload::what, ClientCommandPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
