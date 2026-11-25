package dev.chysalis.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.chysalis.client.render.ChiselMesh;
import dev.chysalis.client.render.RenderApiImpl;
import dev.chysalis.voxel.VoxelGrid;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Public client rendering API for add-ons: draw voxel grids exactly like Chysalis draws chiseled blocks
 * (seamless textures taken from each material's real model, tints, greedy faces, neighbour culling, glass
 * frames, transparency), in the terrain mesh, as a free-standing mesh, or as an item icon.
 * Stable within {@link dev.chysalis.api.ChysalisApi#VERSION}.
 */
public final class ChysalisRender {
    private ChysalisRender() {}

    // ---- terrain (chunk mesh) --------------------------------------------------------------------

    /**
     * Emits a world-oriented grid into the chunk mesh, as a chiseled block at pos would be drawn. Call it
     * from your own block model's {@code emitQuads} (a Fabric {@code WrapperBlockStateModel} or
     * {@code BlockStateModel}); pass the cullTest you were given. Meshes are cached by grid content, so
     * keep grids immutable once emitted (give the renderer a copy if you mutate yours).
     */
    public static void emitBlock(VoxelGrid<BlockState> grid, QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos,
                                 Predicate<Direction> cullTest) {
        RenderApiImpl.emitBlock(grid, emitter, view, pos, cullTest);
    }

    // ---- free-standing meshes (block entity renderers, world overlays, previews) -------------------

    /** A built mesh in block units (0..1 per block). Immutable; build once, draw every frame. */
    public static final class Mesh {
        final List<ChiselMesh.Group> groups;

        Mesh(List<ChiselMesh.Group> groups) {
            this.groups = groups == null ? List.of() : groups;
        }

        public boolean isEmpty() {
            return groups.isEmpty();
        }
    }

    /** Builds a mesh of a grid, textured and tinted like a chiseled block (tints sampled at pos). */
    public static Mesh mesh(VoxelGrid<BlockState> grid, BlockAndTintGetter view, BlockPos pos) {
        return new Mesh(RenderApiImpl.mesh(grid, view, pos));
    }

    /**
     * Like {@link #mesh(VoxelGrid, BlockAndTintGetter, BlockPos)}, but the neighbours (for glass seams and
     * joined glass frames) come from the map instead of the world: grids in the same space as {@code grid}
     * (e.g. the other half of a door while it swings). Directions not in the map count as air.
     * @since 0.3.9
     */
    public static Mesh mesh(VoxelGrid<BlockState> grid, BlockAndTintGetter view, BlockPos pos,
                            java.util.Map<net.minecraft.core.Direction, VoxelGrid<BlockState>> neighbours) {
        return new Mesh(RenderApiImpl.mesh(grid, view, pos, neighbours));
    }

    /** An outline box (block units) for {@link #outline}. argb: colour with alpha. */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1, int argb) {}

    /** Thin translucent bars along the 12 edges of each box, in flat colours (selection / frame outlines). */
    public static Mesh outline(BlockAndTintGetter view, List<Box> boxes, float thickness) {
        return new Mesh(RenderApiImpl.outline(view, boxes, thickness));
    }

    /** Submits a mesh in the current pose (block units). light: packed light, e.g. from LevelRenderer. */
    public static void submit(Mesh mesh, PoseStack pose, SubmitNodeCollector collector, int light) {
        RenderApiImpl.submit(mesh.groups, pose, collector, light);
    }

    /** Submits a mesh at a world position (for world overlays: pass the camera position). */
    public static void submitAt(Mesh mesh, SubmitNodeCollector collector, PoseStack pose, Vec3 camera,
                                double x, double y, double z, int light) {
        pose.pushPose();
        pose.translate(x - camera.x, y - camera.y, z - camera.z);
        submit(mesh, pose, collector, light);
        pose.popPose();
    }

    /** The view Chysalis' meshers need for a client level. */
    public static BlockAndTintGetter view(Level level) {
        return (BlockAndTintGetter) level;
    }

    // ---- item icons ------------------------------------------------------------------------------

    /** One block of a multi-block item preview: a world-oriented grid at an offset in blocks. */
    public record Cell(VoxelGrid<BlockState> grid, int dx, int dy, int dz) {}

    /**
     * Supplies the geometry of an item preview. {@link #key} picks what identifies the look (usually your
     * data component: it must have value equals/hashCode, it keys the mesh cache and the gui icon cache);
     * {@link #cells} turns a key into blocks. Cells are scaled and centred to fit the icon.
     */
    public interface ItemPreview {
        @Nullable Object key(ItemStack stack);

        List<Cell> cells(Object key);
    }

    /**
     * Registers an item preview source, usable from item model JSON as special model type
     * {@code "chysalis:addon"} with {@code "source": "<id>"} (see docs/API.md for a complete item JSON with
     * rotating / still / flat inventory icons following Chysalis' Mod Menu setting). Call during client init.
     */
    public static void registerItemPreview(Identifier id, ItemPreview source) {
        RenderApiImpl.registerItemPreview(id, source);
    }

    // ---- recipe renderers (0.5.1) ----------------------------------------------------------------

    /**
     * Draws recipe blocks of a grid source in the chunk mesh straight from their recipe, without building
     * their bits (e.g. a smooth surface for world-generated terrain). Return false to fall back to the
     * normal voxel mesh for that block.
     * @since 0.5.1
     */
    @FunctionalInterface
    public interface RecipeRenderer {
        boolean emit(java.util.List<net.minecraft.world.level.block.state.BlockState> materials, int[] params,
                     net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter emitter,
                     net.minecraft.client.renderer.block.BlockAndTintGetter view, net.minecraft.core.BlockPos pos,
                     java.util.function.Predicate<net.minecraft.core.Direction> cullTest);
    }

    private static final java.util.Map<Identifier, RecipeRenderer> RECIPE_RENDERERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Registers a recipe renderer (client init). @since 0.5.1 */
    public static void registerRecipeRenderer(Identifier source, RecipeRenderer renderer) {
        RECIPE_RENDERERS.put(source, renderer);
        dev.chysalis.block.GridRecipe.markRendered(source);
    }

    /** Internal: the renderer for a source, or null. */
    public static RecipeRenderer recipeRenderer(Identifier source) {
        return RECIPE_RENDERERS.get(source);
    }
}
