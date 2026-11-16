package dev.chysalis.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

import java.util.List;

/** Render state of a shaped block (26.x extract/submit split). */
public class ShapedRenderState extends BlockEntityRenderState {
    public List<ChiselMesh.Group> groups;
}
