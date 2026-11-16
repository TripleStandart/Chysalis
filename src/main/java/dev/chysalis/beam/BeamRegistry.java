package dev.chysalis.beam;

import dev.chysalis.Chysalis;
import dev.chysalis.net.BeamSyncPayload;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Persistent per-world beam registry (spec 17.1) on top of the Fabric Data Attachment API.
 * VERIFY(26.3): AttachmentRegistry.create(Identifier, builder -> ...) with persistent(Codec) and
 * initializer(Supplier); level attachments persist with the world save.
 */
public final class BeamRegistry {
    public static final AttachmentType<BeamData> BEAMS = AttachmentRegistry.create(Chysalis.id("beams"),
            builder -> builder.persistent(BeamData.CODEC).initializer(() -> BeamData.EMPTY));

    private BeamRegistry() {}

    public static void init() {}

    public static BeamData get(ServerLevel level) {
        BeamData d = level.getAttached(BEAMS);
        return d == null ? BeamData.EMPTY : d;
    }

    public static void set(ServerLevel level, BeamData data) {
        level.setAttached(BEAMS, data);
        BeamSyncPayload payload = new BeamSyncPayload(data.beams());
        for (ServerPlayer p : level.players()) ServerPlayNetworking.send(p, payload);
    }

    public static void sendTo(ServerPlayer player) {
        ServerPlayNetworking.send(player, new BeamSyncPayload(get((ServerLevel) player.level()).beams()));
    }
}
