# 16x16 item textures for the bit and the picked-up chiseled block (others come from the Luanti mod).
from PIL import Image
def hexc(h, a=255):
    h = h.lstrip('#'); return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)

def iso_cube(px, ox, oy, s, top, left, right, outline):
    # small isometric cube: s = half width in pixels
    pts = {}
    for y in range(-s, 2 * s + 1):
        for x in range(-2 * s, 2 * s):
            X, Y = ox + x, oy + y
            # top rhombus
            if abs(x + 0.5) / 2 + abs(y + 0.5 - 0) <= s and y < s * 0.5 + 0.5 and y >= -s:
                if abs(x + 0.5) / 2 + abs(y + 0.5) <= s: pts[(X, Y)] = top
    for y in range(0, 2 * s + 1):
        for x in range(-2 * s, 0):
            X, Y = ox + x, oy + y
            if y - (-(x + 0.5)) / 2 <= s and y >= (-(x + 0.5)) / 2 - s + s - s / 2 * 0:
                if (X, Y) not in pts and y + (x + 0.5) / 2 >= 0 - 0.01 - 99: pts.setdefault((X, Y), left)
    return pts

def draw_bit(path):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0)); px = im.load()
    # hand-placed 7x7 isometric bit
    T, L, R, O = hexc('#e9e4dc'), hexc('#b5ada3'), hexc('#8a8279'), hexc('#3b3631')
    rows = [
        "....OOOO....",
        "..OOTTTTOO..",
        "OOTTTTTTTTOO",
        "OLLTTTTTTRRO",
        "OLLLLTTRRRRO",
        "OLLLLLRRRRRO",
        "OLLLLLRRRRRO",
        "OLLLLLRRRRRO",
        "..OOLLRROO..",
        "....OOOO....",
    ]
    cmap = {'T': T, 'L': L, 'R': R, 'O': O}
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in cmap: px[2 + x, 3 + y] = cmap[ch]
    px[5, 5] = hexc('#ffffff'); px[6, 5] = hexc('#ffffff')
    im.save(path)

def draw_chiseled(path):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0)); px = im.load()
    T, L, R, O = hexc('#d9d4cc'), hexc('#a59d93'), hexc('#7d756c'), hexc('#2f2a26')
    C1, C2 = hexc('#5d564f'), hexc('#4a443e')  # carved inner faces
    A = hexc('#ef7d22')  # physalis accent bit
    rows = [
        "......OOOO......",
        "....OOTTTTOO....",
        "..OOTTTTTTTTOO..",
        "OOTTTTTTTTTTTTOO",
        "OLLTTTTTTTTTTRRO",
        "OLLLLTTTTTTRRRRO",
        "OLLLLLLTTRRRCCRO",
        "OLLLLLLLRRRCCCCO",
        "OLLLLLLLRRCCCCDO",
        "OLLLLLLLRRRDDDDO",
        "OLLLLLLLRRRRDDRO",
        "OLLLLLLLRRRRRRRO",
        "..OOLLLLRRRROO..",
        "....OOLLRROO....",
        "......OOOO......",
    ]
    cmap = {'T': T, 'L': L, 'R': R, 'O': O, 'C': C1, 'D': C2}
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in cmap: px[x, 1 + y] = cmap[ch]
    for (x, y) in [(12, 0), (13, 0), (13, 1)]:
        px[x, y] = A
    im.save(path)

import sys
draw_bit(sys.argv[1]); draw_chiseled(sys.argv[2])
