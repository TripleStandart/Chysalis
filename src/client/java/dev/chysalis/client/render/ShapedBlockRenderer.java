package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.client.ClientCompat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Draws shaped blocks from a cached smooth mesh (same pattern as ChiseledBlockRenderer). */
public class ShapedBlockRenderer implements BlockEntityRenderer<ShapedBlockEntity, ShapedRenderState> {
    public ShapedBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public ShapedRenderState createRenderState() {
        return new ShapedRenderState();
    }

    @Override
    @SuppressWarnings("unchecked")
    public void extractRenderState(ShapedBlockEntity be, ShapedRenderState state, float partialTick,
                                   Vec3 cameraPos, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPos, crumbling);
        if (VoxelBlockModel.active) {
            state.groups = null;
            return;
        }
        Object cached = be.clientMesh;
        if (!(cached instanceof List) && be.getLevel() != null) {
            cached = ShapedMesh.build(be.data(), ClientCompat.tintGetter(be.getLevel()), be.getBlockPos());
            be.clientMesh = cached;
        }
        state.faceLight = be.getLevel() == null ? null
                : FaceLight.of(ClientCompat.tintGetter(be.getLevel()), be.getBlockPos(), state.lightCoords);
        state.groups = cached instanceof List ? (List<ChiselMesh.Group>) cached : null;
    }

    @Override
    public void submit(ShapedRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.groups == null) return;
        final int[] light = state.faceLight != null ? state.faceLight : new int[]{state.lightCoords, state.lightCoords,
                state.lightCoords, state.lightCoords, state.lightCoords, state.lightCoords};
        for (ChiselMesh.Group g : state.groups) {
            collector.submitCustomGeometry(poseStack, g.renderType(), (pose, vc) -> g.emit(pose, vc, light));
        }
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
