package dev.chysalis.client.render;

import dev.chysalis.client.ClientCompat;
import dev.chysalis.voxel.FaceMesher;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How one material (block state) looks on each of its six faces, captured from the block's real baked
 * model through the Fabric Renderer API.
 *
 * <p>Texture continuity (the user's first and most important wish): for every face quad of the source
 * model we store an affine map from block-space face coordinates to atlas UVs. A carved sub-face then gets
 * exactly the matching part of the original texture, including model UV rotation, uv-lock and rotated
 * blockstates (sideways logs), with no special cases. Multi-layer faces (grass side + tinted overlay) keep
 * all their layers with their tint indices.
 */
public final class MaterialAppearance {
    /** One textured layer of one face: u = cu + ua*a + ub*b, v = cv + va*a + vb*b (a, b in block units). */
    public record Layer(float cu, float ua, float ub, float cv, float va, float vb,
                        int tintIndex, int color, RenderType renderType,
                        net.minecraft.client.renderer.chunk.ChunkSectionLayer chunkLayer) {
        float u(float a, float b) { return cu + ua * a + ub * b; }
        float v(float a, float b) { return cv + va * a + vb * b; }
    }

    /** Per FaceMesher direction (0 +Y, 1 -Y, 2 +X, 3 -X, 4 +Z, 5 -Z). */
    final List<Layer>[] faces;
    /** Glass-like: neighbouring faces behind it stay visible; carved faces get a faint tint. */
    final boolean seeThrough;
    private final Object modelRef;

    @SuppressWarnings("unchecked")
    private MaterialAppearance(Object modelRef, boolean seeThrough) {
        this.modelRef = modelRef;
        this.seeThrough = seeThrough;
        this.faces = new List[6];
        for (int i = 0; i < 6; i++) faces[i] = new ArrayList<>(2);
    }

    static final Direction[] DIRS = {Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};

    private static final Map<BlockState, MaterialAppearance> CACHE = new ConcurrentHashMap<>();

    /** Cached per block state; rebuilt automatically after a resource reload (new baked model instance). */
    private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> GLASS_BLOCKS =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "glass_blocks"));

    /**
     * Glass-like materials whose texture is a frame around a clear middle: the frame is drawn along the
     * outline of the carved shape (FaceMesher framed mode) instead of along the old block edges.
     */
    public static boolean framed(BlockState state) {
        if (state.getBlock() instanceof dev.chysalis.block.FrostedGlassBlock) return false;
        return state.getBlock() instanceof net.minecraft.world.level.block.TransparentBlock || state.is(GLASS_BLOCKS);
    }

    public static MaterialAppearance get(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        BlockStateModel model = ClientCompat.blockModel(state);
        MaterialAppearance cached = CACHE.get(state);
        if (cached != null && cached.modelRef == model) return cached;
        MaterialAppearance fresh = build(state, model, level, pos);
        CACHE.put(state, fresh);
        return fresh;
    }

    private static MaterialAppearance build(BlockState state, BlockStateModel model, BlockAndTintGetter level, BlockPos pos) {
        MaterialAppearance app = new MaterialAppearance(model, !state.canOcclude());
        try {
            MutableMesh mesh = Renderer.get().mutableMesh();
            // Fixed seed: random model variants (e.g. rotated grass tops) look the same on every chiseled block.
            model.emitQuads(mesh.emitter(), level, pos, state, RandomSource.create(42L), dir -> false);
            mesh.forEach(q -> addQuad(app, q));
        } catch (Throwable t) {
            // a model of another mod that can't be replayed: keep the game running, draw a fallback
            dev.chysalis.Chysalis.LOG.warn("Chysalis: could not read the model of {}: {}", state, t.toString());
        }
        return app;
    }

    private static void addQuad(MaterialAppearance app, QuadView q) {
        Direction d = q.nominalFace() != null ? q.nominalFace() : q.lightFace();
        int dir = indexOf(d);
        int axis = FaceMesher.AXIS[dir];
        // Any flat, axis-aligned face counts, also inside the block (the top of a slab, the step of a
        // stair): the texture mapping only depends on the two in-plane coordinates.
        float plane = q.posByIndex(0, axis);
        for (int i = 1; i < 4; i++) {
            if (Math.abs(q.posByIndex(i, axis) - plane) > 1e-3f) return;
        }
        int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
        Layer layer = affine(q, ua, va, 0, 1, 2);
        if (layer == null) layer = affine(q, ua, va, 0, 2, 3);
        if (layer == null) return;
        for (Layer have : app.faces[dir]) {
            if (same(have, layer)) return; // the same mapping from another element of the model
        }
        app.faces[dir].add(layer);
    }

    private static boolean same(Layer a, Layer b) {
        float e = 1e-4f;
        return a.tintIndex() == b.tintIndex() && a.color() == b.color() && a.renderType() == b.renderType()
                && Math.abs(a.cu() - b.cu()) < e && Math.abs(a.ua() - b.ua()) < e && Math.abs(a.ub() - b.ub()) < e
                && Math.abs(a.cv() - b.cv()) < e && Math.abs(a.va() - b.va()) < e && Math.abs(a.vb() - b.vb()) < e;
    }

    /** No usable faces at all (model could not be read): callers draw a plain fallback instead. */
    public boolean isEmpty() {
        for (List<Layer> f : faces) if (!f.isEmpty()) return false;
        return true;
    }

    /** Solves the affine UV map from three vertices; null if they are collinear. */
    private static Layer affine(QuadView q, int ax, int bx, int i0, int i1, int i2) {
        float a0 = q.posByIndex(i0, ax), b0 = q.posByIndex(i0, bx);
        float da1 = q.posByIndex(i1, ax) - a0, db1 = q.posByIndex(i1, bx) - b0;
        float da2 = q.posByIndex(i2, ax) - a0, db2 = q.posByIndex(i2, bx) - b0;
        float det = da1 * db2 - da2 * db1;
        if (Math.abs(det) < 1e-6f) return null;
        float du1 = q.u(i1) - q.u(i0), du2 = q.u(i2) - q.u(i0);
        float dv1 = q.v(i1) - q.v(i0), dv2 = q.v(i2) - q.v(i0);
        float ua = (du1 * db2 - du2 * db1) / det, ub = (da1 * du2 - da2 * du1) / det;
        float va = (dv1 * db2 - dv2 * db1) / det, vb = (da1 * dv2 - da2 * dv1) / det;
        float cu = q.u(i0) - ua * a0 - ub * b0;
        float cv = q.v(i0) - va * a0 - vb * b0;
        // itemRenderType(): Fabric's choice for drawing this quad outside the terrain pass, with the right
        // atlas and cutout/translucency - exactly what a block entity renderer needs.
        RenderType rt = q.itemRenderType();
        if (rt == null) rt = ClientCompat.fallbackRenderType(q.chunkLayer().translucent());
        return new Layer(cu, ua, ub, cv, va, vb, q.tintIndex(), q.color(0), rt, q.chunkLayer());
    }

    static int indexOf(Direction d) {
        return switch (d) {
            case UP -> FaceMesher.UP;
            case DOWN -> FaceMesher.DOWN;
            case EAST -> FaceMesher.EAST;
            case WEST -> FaceMesher.WEST;
            case SOUTH -> FaceMesher.SOUTH;
            case NORTH -> FaceMesher.NORTH;
        };
    }
}
