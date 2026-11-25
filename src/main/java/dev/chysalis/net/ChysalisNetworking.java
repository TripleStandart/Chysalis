package dev.chysalis.net;

import dev.chysalis.logic.ChiselOps;
import dev.chysalis.logic.ToolOps;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class ChysalisNetworking {
    private ChysalisNetworking() {}

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(ChiselActionPayload.TYPE, ChiselActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ToolPayload.TYPE, ToolPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(LiePayload.TYPE, LiePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BeamSyncPayload.TYPE, BeamSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ClientCommandPayload.TYPE, ClientCommandPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SkillsPayload.TYPE, SkillsPayload.CODEC);
        // Fabric runs global receivers on the server thread.
        ServerPlayNetworking.registerGlobalReceiver(ChiselActionPayload.TYPE,
                (payload, context) -> dev.chysalis.logic.ChiselRules.runAs(context.player(), payload.pos(),
                        () -> ChiselOps.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ToolPayload.TYPE,
                (payload, context) -> dev.chysalis.logic.ChiselRules.runAs(context.player(), payload.pos(),
                        () -> ToolOps.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(LiePayload.TYPE,
                (payload, context) -> dev.chysalis.logic.LyingDown.set(context.player(), payload.lying()));
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> {
                    dev.chysalis.logic.LyingDown.forget(handler.getPlayer().getUUID());
                    dev.chysalis.logic.Skills.forget(handler.getPlayer().getUUID());
                });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> dev.chysalis.logic.Skills.joined(handler.getPlayer()));
    }
}
