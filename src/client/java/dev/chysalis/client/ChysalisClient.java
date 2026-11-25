package dev.chysalis.client;

import dev.chysalis.client.render.ChiseledBlockRenderer;
import dev.chysalis.client.render.ShapedBlockRenderer;
import dev.chysalis.client.render.WorldOverlays;
import dev.chysalis.registry.ModBlockEntities;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

public final class ChysalisClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> dev.chysalis.logic.HeightmapFix.runClient());
        dev.chysalis.block.BitcrusherBlock.openScreen = pos -> ClientCompat.openScreen(new CrusherScreen(pos));
        dev.chysalis.block.BitVaultBlock.openScreen = pos -> ClientCompat.openScreen(new VaultScreen(pos));
        ClientBrush.load();
        ChiselGate.init();
        // Performance: chiseled and shaped blocks are baked into the chunk mesh (BERs are only a fallback).
        dev.chysalis.client.render.VoxelBlockModel.register();
        // The block entity renderers are only a fallback for renderers without Fabric Rendering API support
        // (Sodium 0.6+ supports it). Registered, Minecraft visits every chiseled block every frame even though
        // the chunk mesh already drew it: with world-generated terrain that is thousands per chunk.
        if (ClientBrush.fallbackRenderer) {
            BlockEntityRenderers.register(ModBlockEntities.CHISELED, ChiseledBlockRenderer::new);
            BlockEntityRenderers.register(ModBlockEntities.SHAPED, ShapedBlockRenderer::new);
        }
        dev.chysalis.client.render.ItemPreviews.register();
        ClientInput.init();
        WorldOverlays.init();
    }
}
