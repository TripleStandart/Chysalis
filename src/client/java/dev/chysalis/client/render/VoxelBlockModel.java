package dev.chysalis.client.render;

import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.voxel.VoxelGrid;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Terrain model of chiseled and shaped blocks: wraps the (empty) JSON model and emits the block's
 * {@link BakedShape} into the chunk mesh through the Fabric Renderer API. The data comes from the block
 * entity's render data (RenderDataBlockEntity), which is safe to read on chunk builder threads.
 * The chunk is re-meshed only when a block changes, so carved builds cost nothing per frame and get
 * smooth lighting and ambient occlusion like normal blocks.
 */
public final class VoxelBlockModel extends WrapperBlockStateModel {
    /** Set once the terrain path has produced geometry; the block entity renderers then stand down. */
    public static volatile boolean active;
    private static volatile boolean warned;
    private static volatile boolean loggedWrap;

    private VoxelBlockModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    /** VERIFY(26.3): ModelLoadingPlugin context modifyBlockModelAfterBake(), context state(). */
    public static void register() {
        ModelLoadingPlugin.register(ctx -> ctx.modifyBlockModelAfterBake().register((model, context) -> {
            BlockState st = context.state();
            if (st.is(ModBlocks.CHISELED) || st.is(ModBlocks.SHAPED)) {
                if (!loggedWrap) {
                    loggedWrap = true;
                    dev.chysalis.Chysalis.LOG.info("Chysalis: terrain model installed for chiseled and shaped blocks");
                }
                return new VoxelBlockModel(model);
            }
            return model;
        }));
    }

    @Override
    @SuppressWarnings("unchecked")
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter blockView, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<@Nullable Direction> cullTest) {
        try {
            Object data = blockView.getBlockEntityRenderData(pos);
            if (data instanceof dev.chysalis.block.GridRecipe r) {
                var renderer = dev.chysalis.api.client.ChysalisRender.recipeRenderer(r.source());
                if (renderer != null && renderer.emit(r.materials(), r.params(), emitter, blockView, pos, cullTest::test)) {
                    active = true;
                    return;
                }
                data = r.build(); // the renderer declined: draw the bits
            }
            BakedShape shape = null;
            if (data instanceof VoxelGrid<?> g) shape = BakedShape.of((VoxelGrid<BlockState>) g, blockView, pos);
            else if (data instanceof ShapedBlockEntity.Data d) shape = BakedShape.of(d, blockView, pos);
            if (shape == null) return;
            if (!active) dev.chysalis.Chysalis.LOG.info("Chysalis: chiseled blocks are drawn in the terrain mesh (fast path)");
            active = true;
            shape.emit(emitter, blockView, pos, cullTest::test);
        } catch (Throwable t) {
            // never break the chunk build because of one block
            if (!warned) {
                warned = true;
                dev.chysalis.Chysalis.LOG.error("Chysalis: could not draw the block at {}", pos, t);
            }
        }
    }
}
