package dev.chysalis.net;

import dev.chysalis.Chysalis;
import dev.chysalis.beam.Beam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Server -> client: every beam of the player's current level (sent on request and after each change). */
public record BeamSyncPayload(List<Beam> beams) implements CustomPacketPayload {
    public static final Type<BeamSyncPayload> TYPE = new Type<>(Chysalis.id("beams"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BeamSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodec(Beam.CODEC.listOf()), BeamSyncPayload::beams, BeamSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
