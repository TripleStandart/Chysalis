package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.chysalis.api.client.ChysalisRender;
import dev.chysalis.voxel.VoxelGrid;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Internal side of {@link ChysalisRender}: maps the public API onto the current renderer classes. */
public final class RenderApiImpl {
    static final Map<Identifier, ChysalisRender.ItemPreview> PREVIEWS = new ConcurrentHashMap<>();

    private RenderApiImpl() {}

    public static void emitBlock(VoxelGrid<BlockState> grid, QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos,
                                 Predicate<Direction> cullTest) {
        BakedShape shape = BakedShape.of(grid, view, pos);
        if (shape != null) shape.emit(emitter, view, pos, cullTest);
    }

    public static List<ChiselMesh.Group> mesh(VoxelGrid<BlockState> grid, BlockAndTintGetter view, BlockPos pos) {
        return ChiselMesh.build(grid.copy(), view, pos).groups();
    }

    public static List<ChiselMesh.Group> mesh(VoxelGrid<BlockState> grid, BlockAndTintGetter view, BlockPos pos,
                                              Map<net.minecraft.core.Direction, VoxelGrid<BlockState>> neighbours) {
        Object[] nb = new Object[6];
        for (int d = 0; d < 6; d++) {
            VoxelGrid<BlockState> g = neighbours.get(MaterialAppearance.DIRS[d]);
            nb[d] = g != null ? g : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return ChiselMesh.build(grid.copy(), view, pos, nb).groups();
    }

    public static void submit(List<ChiselMesh.Group> groups, PoseStack ps, SubmitNodeCollector collector, int light) {
        for (ChiselMesh.Group g : groups) {
            collector.submitCustomGeometry(ps, g.renderType(), (pose, vc) -> g.emit(pose, vc, light));
        }
    }

    public static void registerItemPreview(Identifier id, ChysalisRender.ItemPreview source) {
        PREVIEWS.put(id, source);
    }

    public static List<ChiselMesh.Group> outline(BlockAndTintGetter level, List<ChysalisRender.Box> boxes, float t) {
        RenderType rt = WorldOverlays.translucent(level);
        if (rt == null) return List.of();
        MaterialAppearance white = MaterialAppearance.get(Blocks.SNOW_BLOCK.defaultBlockState(), level, BlockPos.ZERO);
        if (white.faces[0].isEmpty()) return List.of();
        MaterialAppearance.Layer layer = white.faces[0].get(0);
        float u = layer.u(0.5f, 0.5f), v = layer.v(0.5f, 0.5f);
        MeshBuilder mb = new MeshBuilder();
        for (ChysalisRender.Box b : boxes) {
            float x0 = (float) b.x0(), y0 = (float) b.y0(), z0 = (float) b.z0();
            float x1 = (float) b.x1(), y1 = (float) b.y1(), z1 = (float) b.z1();
            float[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
            for (float y : ys) for (float z : zs) bar(mb, rt, u, v, b.argb(), x0 - t, y - t, z - t, x1 + t, y + t, z + t);
            for (float x : xs) for (float z : zs) bar(mb, rt, u, v, b.argb(), x - t, y0 - t, z - t, x + t, y1 + t, z + t);
            for (float x : xs) for (float y : ys) bar(mb, rt, u, v, b.argb(), x - t, y - t, z0 - t, x + t, y + t, z1 + t);
        }
        return mb.build();
    }

    /** A solid box, both windings (seen from inside and outside alike). */
    private static void bar(MeshBuilder mb, RenderType rt, float u, float v, int c,
                            float x0, float y0, float z0, float x1, float y1, float z1) {
        float[][] faces = {
                {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0},
                {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0},
                {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1},
                {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1},
                {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0},
                {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0},
        };
        for (float[] f : faces) {
            for (int k = 0; k < 4; k++) mb.vertex(rt, f[k * 3], f[k * 3 + 1], f[k * 3 + 2], u, v, c, f[12], f[13], f[14]);
            for (int k = 3; k >= 0; k--) mb.vertex(rt, f[k * 3], f[k * 3 + 1], f[k * 3 + 2], u, v, c, -f[12], -f[13], -f[14]);
        }
    }
}
