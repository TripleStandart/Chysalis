package dev.chysalis.client.render;

import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.voxel.FaceMesher;
import dev.chysalis.voxel.SmoothMesh;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * Smooth mesh of a Shaped Block (spec 13): every triangle is textured by planar projection of the
 * material's face texture for its dominant normal, so the pattern lines up with neighbouring full blocks.
 */
public final class ShapedMesh {
    private ShapedMesh() {}

    public static List<ChiselMesh.Group> build(ShapedBlockEntity.Data d, BlockAndTintGetter level, BlockPos pos) {
        SmoothMesh mesh = SmoothMesh.get(d.shape());
        if (mesh == null) return List.of();
        MaterialAppearance app = MaterialAppearance.get(d.material(), level, pos);
        MeshBuilder out = new MeshBuilder();
        int[] tints = new int[8];
        for (SmoothMesh.Tri t : SmoothMesh.roughened(mesh.oriented(d.turn(), d.flip()), d.rough(), d.seed())) {
            float[] n = t.n();
            int dir = dominant(n);
            int axis = FaceMesher.AXIS[dir];
            int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
            for (MaterialAppearance.Layer layer : app.faces[dir]) {
                int tint = 0xFFFFFFFF;
                int ti = layer.tintIndex();
                if (ti >= 0 && ti < tints.length) {
                    if (tints[ti] == 0) tints[ti] = ClientCompat.tint(d.material(), level, pos, ti);
                    tint = tints[ti];
                }
                int color = ChiselMesh.mul(layer.color(), tint);
                float[][] ps = {t.p0(), t.p1(), t.p2(), t.p2()};
                for (float[] p : ps) {
                    out.vertex(layer.renderType(), p[0], p[1], p[2], layer.u(p[ua], p[va]), layer.v(p[ua], p[va]),
                            color, n[0], n[1], n[2]);
                }
            }
        }
        return out.build();
    }

    /** FaceMesher direction of the largest normal component. */
    static int dominant(float[] n) {
        float ax = Math.abs(n[0]), ay = Math.abs(n[1]), az = Math.abs(n[2]);
        if (ay >= ax && ay >= az) return n[1] >= 0 ? FaceMesher.UP : FaceMesher.DOWN;
        if (ax >= az) return n[0] >= 0 ? FaceMesher.EAST : FaceMesher.WEST;
        return n[2] >= 0 ? FaceMesher.SOUTH : FaceMesher.NORTH;
    }
}
