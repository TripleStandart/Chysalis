"""Renders Block Shaper menu icons (shaper_<id>.png stepped, smooth_<id>.png smooth) for shapes
that have no hand-made icon. Usage: python3 shape_icons.py <out_dir> [ids...]"""
import sys, numpy as np
from PIL import Image

A = lambda x: np.abs(x)
SHAPES = {
    "slant_thin": lambda a, b, c: A(b - c) < 4,
    "slant_thick": lambda a, b, c: A(b - c) < 7,
    "slant_gentle": lambda a, b, c: A(b - (c * 0.5 + 4)) < 4,
    "slant_steep": lambda a, b, c: A(b - (2 * c - 7.5)) < 7,
    "slant_low": lambda a, b, c: (b <= c) & (b > c - 5),
    "slant_high": lambda a, b, c: (b >= c) & (b < c + 5),
    "diag_wall": lambda a, b, c: A(a - c) < 4,
    "diag_wall_thick": lambda a, b, c: A(a - c) < 7,
    "wall_slope_top": lambda a, b, c: (4 <= c) & (c <= 11) & (b <= a),
    "wall_gable_top": lambda a, b, c: (4 <= c) & (c <= 11) & (b < 16 - A(2 * a - 15) * 0.5),
    "wall_thin_smooth": lambda a, b, c: (4 <= c) & (c <= 11),
    "buttress": lambda a, b, c: (4 <= a) & (a <= 11) & (b <= 15 - c),
    "cove_corner_in": lambda a, b, c: (a + 0.5) ** 2 + (c + 0.5) ** 2 + (b - 15.5) ** 2 >= 225,
    "cove_corner_out": lambda a, b, c: np.maximum(0, 16 - np.sqrt((15.5 - a) ** 2 + (15.5 - c) ** 2)) ** 2 + (b - 15.5) ** 2 >= 225,
}
BASE = np.array([216, 184, 120], float)
S = 96

def occ(f, res, smooth):
    k = (np.arange(res) + 0.5) * 16 / res - 0.5 if smooth else np.arange(16)
    a, b, c = np.meshgrid(k, k, k, indexing="ij")
    return f(a, b, c).astype(np.float32)

def render(f, smooth):
    res = 64 if smooth else 16
    g = occ(f, res, smooth)
    d = np.array([-0.75, 0.85, -1.1]); d /= np.linalg.norm(d)
    right = np.cross([0, 1, 0], d); right /= np.linalg.norm(right)
    up = np.cross(d, right)
    span = 1.6
    u, v = np.meshgrid(np.linspace(-span / 2, span / 2, S), np.linspace(span / 2, -span / 2, S))
    org = 0.5 + u[..., None] * right + v[..., None] * up + 2.0 * d
    ray = -d
    n = np.zeros((S, S, 3)); hit = np.zeros((S, S), bool); depth = np.full((S, S), 9.0)
    step = 0.5 / res
    prev = None
    for i in range(int(4.0 / step)):
        t = i * step
        p = org + t * ray
        idx = np.floor(p * res).astype(int)
        inside = np.all((idx >= 0) & (idx < res), axis=-1)
        ci = np.clip(idx, 0, res - 1)
        solid = inside & (g[ci[..., 0], ci[..., 1], ci[..., 2]] > 0) & ~hit
        if solid.any():
            depth[solid] = t
            if prev is not None:
                diff = (idx - prev)[solid]
                nn = -diff * np.sign(ray)[None, :] * 0 - diff  # face we entered through
                nn = nn.astype(float)
                # entering from outside the block: use the boundary face
                n[solid] = nn
            hit |= solid
        prev = idx
    if smooth:
        # gradient normals from a blurred occupancy
        from scipy.ndimage import gaussian_filter  # noqa
    return hit, n, depth, g, org, ray, res

def shade(f, smooth):
    hit, n, depth, g, org, ray, res = render(f, smooth)
    if smooth:
        try:
            from scipy.ndimage import gaussian_filter
            gb = gaussian_filter(np.pad(g, 2), 1.4)
        except Exception:
            gb = np.pad(g, 2)
        gx, gy, gz = np.gradient(gb)
        p = org + depth[..., None] * ray
        ci = np.clip(np.floor(p * res).astype(int) + 2, 0, gb.shape[0] - 1)
        nn = -np.stack([gx[ci[..., 0], ci[..., 1], ci[..., 2]], gy[ci[..., 0], ci[..., 1], ci[..., 2]],
                        gz[ci[..., 0], ci[..., 1], ci[..., 2]]], -1)
        # block boundary faces stay flat
        eps = 1.5 / res
        for ax in range(3):
            lo = p[..., ax] < eps; hi = p[..., ax] > 1 - eps
            for m, s in ((lo, -1), (hi, 1)):
                e = np.zeros(3); e[ax] = s
                nn[m] = e
        n = nn
    l = np.linalg.norm(n, axis=-1, keepdims=True); l[l == 0] = 1; n = n / l
    light = np.array([-0.35, 1.0, -0.55]); light /= np.linalg.norm(light)
    k = 0.45 + 0.55 * np.clip((n * light).sum(-1), 0, 1)
    img = np.zeros((S, S, 4), np.uint8)
    col = np.clip(BASE[None, None, :] * k[..., None], 0, 255)
    img[..., :3] = col.astype(np.uint8); img[..., 3] = np.where(hit, 255, 0)
    # outline on silhouette and depth jumps
    out = np.zeros((S, S), bool)
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        hs = np.roll(np.roll(hit, dx, 0), dy, 1)
        ds = np.roll(np.roll(depth, dx, 0), dy, 1)
        out |= hit & (~hs | (np.abs(ds - depth) > (0.08 if smooth else 0.07)))
    img[out, :3] = (BASE * 0.3).astype(np.uint8)
    return Image.fromarray(img, "RGBA")

if __name__ == "__main__":
    out = sys.argv[1]
    ids = sys.argv[2:] or list(SHAPES)
    for i in ids:
        shade(SHAPES[i], False).save(f"{out}/shaper_{i}.png")
        shade(SHAPES[i], True).save(f"{out}/smooth_{i}.png")
        print(i)
