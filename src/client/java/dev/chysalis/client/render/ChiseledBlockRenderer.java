package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.client.ClientCompat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws chiseled blocks. The mesh is built once per change and cached in the block entity; each frame
 * only replays it. Signatures follow the Fabric docs for 26.2 (block entity renderers).
 *
 * <p>Known limitation of this first version: block entity renderers have a per-frame cost, so thousands
 * of chiseled blocks in view are slower than baked chunk geometry. The planned upgrade (porting guide
 * section 5, route 2) is a FabricBlockStateModel fed through RenderDataBlockEntity, reusing ChiselMesh.
 */
public class ChiseledBlockRenderer implements BlockEntityRenderer<ChiseledBlockEntity, ChiseledRenderState> {
    private static boolean loggedFallback;

    public ChiseledBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public ChiseledRenderState createRenderState() {
        return new ChiseledRenderState();
    }

    @Override
    public void extractRenderState(ChiseledBlockEntity be, ChiseledRenderState state, float partialTick,
                                   Vec3 cameraPos, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPos, crumbling);
        if (VoxelBlockModel.active) { // drawn by the chunk mesh (VoxelBlockModel); this is only the fallback
            state.mesh = null;
            return;
        }
        if (!loggedFallback) {
            loggedFallback = true;
            dev.chysalis.Chysalis.LOG.warn("Chysalis: chiseled blocks are drawn by the block entity renderer (fallback, "
                    + "per-block lighting). The terrain path has not produced geometry yet.");
        }
        Object cached = be.clientMesh;
        if (!(cached instanceof ChiselMesh) && be.getLevel() != null) {
            cached = ChiselMesh.build(be.gridView(), ClientCompat.tintGetter(be.getLevel()), be.getBlockPos());
            be.clientMesh = cached;
        }
        state.faceLight = be.getLevel() == null ? null
                : FaceLight.of(ClientCompat.tintGetter(be.getLevel()), be.getBlockPos(), state.lightCoords);
        state.mesh = cached instanceof ChiselMesh m ? m : null;
    }

    @Override
    public void submit(ChiseledRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        ChiselMesh mesh = state.mesh;
        if (mesh == null) return;
        final int[] light = state.faceLight != null ? state.faceLight : new int[]{state.lightCoords, state.lightCoords,
                state.lightCoords, state.lightCoords, state.lightCoords, state.lightCoords};
        for (ChiselMesh.Group g : mesh.groups()) {
            collector.submitCustomGeometry(poseStack, g.renderType(), (pose, vc) -> g.emit(pose, vc, light));
        }
    }

    /** Vanilla's default is 64 blocks; carved builds should stay visible further. */
    @Override
    public int getViewDistance() {
        return 128;
    }
}
