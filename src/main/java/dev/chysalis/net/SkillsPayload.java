package dev.chysalis.net;

import dev.chysalis.Chysalis;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: the player's tool rules (Skills), as compact JSON. */
public record SkillsPayload(String json) implements CustomPacketPayload {
    public static final Type<SkillsPayload> TYPE = new Type<>(Chysalis.id("skills"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SkillsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SkillsPayload::json, SkillsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
