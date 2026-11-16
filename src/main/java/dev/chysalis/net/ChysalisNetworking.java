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
        PayloadTypeRegistry.clientboundPlay().register(BeamSyncPayload.TYPE, BeamSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ClientCommandPayload.TYPE, ClientCommandPayload.CODEC);
        // Fabric runs global receivers on the server thread.
        ServerPlayNetworking.registerGlobalReceiver(ChiselActionPayload.TYPE,
                (payload, context) -> dev.chysalis.logic.ChiselRules.runAs(context.player(), payload.pos(),
                        () -> ChiselOps.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ToolPayload.TYPE,
                (payload, context) -> dev.chysalis.logic.ChiselRules.runAs(context.player(), payload.pos(),
                        () -> ToolOps.handle(context.player(), payload)));
    }
}
