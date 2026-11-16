# Chysalis icon v4: physalis lantern, one leaf peeling back (attached at the top) revealing the fruit.
# Organic torn edge, curved ribs and form shading. 32x32 pixel art -> 128x128.
import math, sys
from PIL import Image
S = 32
img = Image.new('RGBA', (S, S), (0, 0, 0, 0)); px = img.load()
def hexc(h): h = h.lstrip('#'); return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)
def put(x, y, c):
    if 0 <= x < S and 0 <= y < S: px[x, y] = c
def ramp(cols, v):
    v = max(0.0, min(0.999, v)); return cols[int(v * len(cols))]

BG, RIM = hexc('#1f3d45'), hexc('#142a30')
R = 7
def in_tile(x, y):
    cx = min(max(x, R), S - 1 - R); cy = min(max(y, R), S - 1 - R)
    return (x - cx) ** 2 + (y - cy) ** 2 <= R * R
for y in range(S):
    for x in range(S):
        if in_tile(x, y):
            edge = any(not in_tile(x + dx, y + dy) for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)))
            # very subtle radial lift behind the lantern
            d = math.hypot(x - 15, y - 17)
            put(x, y, RIM if edge else BG)

# lantern silhouette
CX, TOP, BOT, W = 14.5, 8, 28, 10.0
def width_at(y):
    t = (y + 0.5 - TOP) / (BOT + 1 - TOP)
    return t, W * math.sin(math.pi * t ** 0.7) ** 0.9
husk = {}
for y in range(TOP, 27):
    t, w = width_at(y)
    for x in range(S):
        u = (x + 0.5 - CX) / max(w, 0.4)
        if abs(u) <= 1: husk[(x, y)] = (u, t)
for (x, y) in [(13, 27), (14, 27), (15, 27), (14, 28)]:
    husk[(x, y)] = ((x + 0.5 - CX) / 2.0, 1.0)

# husk ramp: deep rust -> bright apricot
HUSK = [hexc(h) for h in ('#6e2408', '#93330c', '#b84811', '#d86117', '#ee7a20', '#f8952e', '#ffb04a', '#ffc86e')]
INNER = [hexc(h) for h in ('#3e1405', '#56200a', '#6e2c0e', '#873b14')]
OUT = hexc('#331305')

# opening = the missing lobe, lens-shaped: torn left edge bows out in the middle, closes at the top and bottom
Y0, Y1 = 11, 25
JAG = {12: 1, 14: -1, 15: 1, 17: 1, 19: -1, 20: 1, 22: 1, 23: -1}  # small tear irregularities (px)
def left_edge(y):
    s = (y - Y0) / (Y1 - Y0)
    base = CX + 3.0 - 3.2 * math.sin(math.pi * s) ** 0.8   # x of the torn edge
    return base + JAG.get(y, 0) * 0.6
def opened(x, y):
    if not (Y0 <= y <= Y1) or (x, y) not in husk: return False
    return x + 0.5 > left_edge(y)

RIBS = [-0.58, -0.12]
for (x, y), (u, t) in husk.items():
    if opened(x, y): continue
    # form shading: sphere-ish normal, light from upper-left-front
    nx, ny = u, (t - 0.42) * 1.6
    nz = math.sqrt(max(0.0, 1 - min(1, nx * nx * 0.85 + ny * ny * 0.5)))
    lit = 0.5 * nz - 0.36 * nx - 0.28 * ny + 0.16
    # ribs bow with the form (follow the lantern's curvature)
    for r in RIBS:
        ru = r + 0.12 * math.sin(math.pi * t) * (1 if r > 0 else -1)
        d = abs(u - ru) * width_at(y)[1]
        if 0.06 < t < 0.94:
            if d < 0.5: lit -= 0.16
    put(x, y, ramp(HUSK, lit))

# outline
for (x, y) in list(husk):
    for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
        q = (x + dx, y + dy)
        if q not in husk and in_tile(*q): put(q[0], q[1], OUT)

# inside of the husk: dark cavity, lighter towards the far (right) wall, shadow under the torn edge
for (x, y) in husk:
    if not opened(x, y): continue
    u, t = husk[(x, y)]
    v = 0.35 + 0.45 * max(0, u) - 0.25 * abs((y - 18) / 7)
    if not opened(x - 1, y) or not opened(x - 2, y): v -= 0.35  # cast shadow of the torn edge
    put(x, y, ramp(INNER, v))
# torn edge: thin light paper edge with a darker underside
for y in range(Y0, Y1 + 1):
    for x in range(S):
        if (x, y) in husk and not opened(x, y) and opened(x + 1, y):
            put(x, y, hexc('#ffd59a'))
            if (x - 1, y) in husk and not opened(x - 1, y):
                put(x - 1, y, hexc('#c75a17'))

# the fruit: glossy berry, shaded sphere with highlight and warm rim light
BX, BY, BR = 18.3, 18.8, 4.3
FRUIT = [hexc(h) for h in ('#a8560a', '#cf7710', '#e99a1a', '#f7b928', '#ffd040', '#ffe27a', '#fff3c4')]
for (x, y) in husk:
    if not opened(x, y): continue
    dx, dy = x + 0.5 - BX, y + 0.5 - BY
    d = math.hypot(dx, dy)
    if d <= BR:
        nz = math.sqrt(max(0, 1 - (d / BR) ** 2))
        lit = 0.62 * nz - 0.28 * dx / BR - 0.3 * dy / BR + 0.18
        put(x, y, ramp(FRUIT, lit))
        if d > BR - 0.8 and dx > 1.5: put(x, y, hexc('#ffb84a'))  # rim light from the far wall
    elif d <= BR + 1.0 and dy > 0.5:
        r, g, b, a = px[x, y]; put(x, y, (int(r * 0.7), int(g * 0.7), int(b * 0.7), 255))  # contact shadow
put(16, 16, hexc('#ffffff')); put(17, 16, hexc('#fff3c4'))

# calyx + curved stem
for (x, y, h) in [(12, 8, '#47651f'), (13, 8, '#557725'), (14, 8, '#628a2b'), (15, 8, '#557725'), (16, 8, '#47651f'),
                  (13, 7, '#628a2b'), (14, 7, '#74a033'), (15, 7, '#628a2b'), (14, 6, '#74a033'), (15, 5, '#83af3d'),
                  (16, 4, '#93bf48'), (17, 4, '#83af3d')]:
    put(x, y, hexc(h))

# the peeling leaf: hinged at the top right, curling outward and down, inner face towards the viewer
def bez(t, p0, p1, p2):
    a = (1 - t) ** 2; b = 2 * (1 - t) * t; c = t * t
    return (a * p0[0] + b * p1[0] + c * p2[0], a * p0[1] + b * p1[1] + c * p2[1])
def bez_d(t, p0, p1, p2):
    return (2 * (1 - t) * (p1[0] - p0[0]) + 2 * t * (p2[0] - p1[0]), 2 * (1 - t) * (p1[1] - p0[1]) + 2 * t * (p2[1] - p1[1]))
P0, P1, P2 = (19.5, 10.0), (31.0, 9.0), (28.4, 24.8)
leaf = {}
N = 160
for i in range(N + 1):
    t = i / N
    cx, cy = bez(t, P0, P1, P2)
    tx, ty = bez_d(t, P0, P1, P2); L = math.hypot(tx, ty); nxv, nyv = -ty / L, tx / L
    w = 2.8 * math.sin(math.pi * min(1, 0.12 + t * 0.92)) ** 0.65
    for y in range(int(cy - 5), int(cy + 6)):
        for x in range(int(cx - 5), int(cx + 6)):
            ox, oy = x + 0.5 - cx, y + 0.5 - cy
            along = ox * tx / L + oy * ty / L
            across = ox * nxv + oy * nyv
            if abs(along) <= 0.5 and abs(across) <= w and in_tile(x, y) and (x, y) not in husk:
                leaf[(x, y)] = (t, across / max(w, 0.01))
LEAF_IN = [hexc(h) for h in ('#c9733a', '#e19456', '#efb172', '#f9ca92', '#ffdcb0', '#ffe9cc')]
for (x, y), (t, a) in leaf.items():
    # curled paper: lit along the ridge, shading off to both edges, inner edge (towards fruit) darker
    lit = 0.75 - 0.55 * a * a - 0.2 * max(0, -a) - 0.35 * max(0, t - 0.65)
    if abs(a) < 0.18 and 0.12 < t < 0.9: lit -= 0.18  # midrib vein
    put(x, y, ramp(LEAF_IN, lit))
for (x, y) in list(leaf):
    for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
        q = (x + dx, y + dy)
        if q not in leaf and q not in husk and in_tile(*q): put(q[0], q[1], OUT)
# hinge where the lobe bends away: outer orange side shows in the fold
for (x, y, h) in [(19, 10, '#d86117'), (20, 10, '#ee7a20'), (21, 10, '#d86117'), (20, 11, '#b84811'), (21, 11, '#93330c')]:
    put(x, y, hexc(h))
# the very tip curls over: a few pixels of the orange outer side
for (x, y, h) in [(28, 24, '#d86117'), (28, 25, '#b84811')]:
    if (x, y) in leaf: put(x, y, hexc(h))

img.resize((128, 128), Image.NEAREST).save(sys.argv[1])
img.resize((512, 512), Image.NEAREST).save('/tmp/prev/icon4_512.png')
pv = Image.new('RGBA', (240, 140), (225, 225, 225, 255))
for sz, xo in ((32, 8), (64, 48), (128, 120)): pv.alpha_composite(img.resize((sz, sz), Image.NEAREST), (xo, 6))
pv.save('/tmp/prev/icon4_sizes.png')
