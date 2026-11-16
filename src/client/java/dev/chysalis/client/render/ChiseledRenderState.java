package dev.chysalis.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

/** Render state extracted from a chiseled block entity each frame (26.x extract/submit split). */
public class ChiseledRenderState extends BlockEntityRenderState {
    public ChiselMesh mesh;
}
