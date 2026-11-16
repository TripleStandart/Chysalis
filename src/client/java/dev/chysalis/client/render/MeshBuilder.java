package dev.chysalis.client.render;

import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects quads per render type in ChiselMesh.Group's vertex layout (x, y, z, u, v, color, nx, ny, nz).
 * Triangles are stored as quads with the last vertex repeated.
 */
public final class MeshBuilder {
    private static final int STRIDE = 9;
    private final Map<RenderType, Buf> bufs = new LinkedHashMap<>();

    private static final class Buf {
        float[] a = new float[STRIDE * 64];
        int n, vertices;
    }

    public void vertex(RenderType rt, float x, float y, float z, float u, float v, int color, float nx, float ny, float nz) {
        Buf b = bufs.computeIfAbsent(rt, k -> new Buf());
        if (b.n + STRIDE > b.a.length) b.a = Arrays.copyOf(b.a, b.a.length * 2);
        float[] a = b.a;
        a[b.n++] = x; a[b.n++] = y; a[b.n++] = z;
        a[b.n++] = u; a[b.n++] = v;
        a[b.n++] = Float.intBitsToFloat(color);
        a[b.n++] = nx; a[b.n++] = ny; a[b.n++] = nz;
        b.vertices++;
    }

    public boolean isEmpty() {
        return bufs.isEmpty();
    }

    public List<ChiselMesh.Group> build() {
        return bufs.entrySet().stream()
                .map(e -> new ChiselMesh.Group(e.getKey(), Arrays.copyOf(e.getValue().a, e.getValue().n), e.getValue().vertices))
                .toList();
    }
}
