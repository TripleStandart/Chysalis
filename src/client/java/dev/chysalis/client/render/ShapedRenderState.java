package dev.chysalis.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

import java.util.List;

/** Render state of a shaped block (26.x extract/submit split). */
public class ShapedRenderState extends BlockEntityRenderState {
    /** Light per side (FaceLight). */
    public int[] faceLight;
    public List<ChiselMesh.Group> groups;
}
