"""Generates the Bitcrusher block textures (16x16): side, front (idle / working), top, bottom.
Run from the repo root: python3 tools/crusher_textures.py"""
from PIL import Image
import random

OUT = "src/main/resources/assets/chysalis/textures/block/"
STONE = [(124, 124, 124), (132, 132, 132), (116, 116, 116), (140, 140, 140)]
IRON = (176, 178, 184)
IRON_D = (110, 112, 118)
IRON_L = (214, 216, 222)
DARK = (34, 32, 36)
DARKER = (20, 18, 22)
BITS = [(214, 84, 70), (232, 196, 70), (88, 160, 220), (110, 190, 90), (190, 120, 210)]


def stone(seed):
    r = random.Random(seed)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), r.choice(STONE) + (255,))
    return img


def frame(img):
    """Iron bands on the edges with rivets."""
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            img.putpixel((x, y), IRON + (255,))
        img.putpixel((i, 1), IRON_D + (255,))
        img.putpixel((1, i) if 0 < i < 15 else (1, 1), IRON_D + (255,))
        img.putpixel((i, 14), IRON_D + (255,))
        img.putpixel((14, i) if 0 < i < 15 else (14, 14), IRON_D + (255,))
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img.putpixel((x, y), IRON_L + (255,))
    return img


def side():
    img = frame(stone(1))
    # middle band
    for x in range(1, 15):
        img.putpixel((x, 7), IRON + (255,))
        img.putpixel((x, 8), IRON_D + (255,))
    return img


def front(working):
    img = frame(stone(2))
    # chute opening
    for y in range(5, 13):
        for x in range(4, 12):
            img.putpixel((x, y), (DARKER if y > 6 else DARK) + (255,))
    for x in range(3, 13):
        img.putpixel((x, 4), IRON_L + (255,))
        img.putpixel((x, 13), IRON_D + (255,))
    for y in range(4, 14):
        img.putpixel((3, y), IRON + (255,))
        img.putpixel((12, y), IRON + (255,))
    r = random.Random(7 if working else 3)
    for i in range(6 if working else 2):
        x, y = r.randint(5, 10), r.randint(7, 12)
        img.putpixel((x, y), r.choice(BITS) + (255,))
    # status lamp
    img.putpixel((7, 2), ((120, 230, 110) if working else (70, 80, 70)) + (255,))
    img.putpixel((8, 2), ((120, 230, 110) if working else (70, 80, 70)) + (255,))
    return img


def top():
    img = frame(stone(3))
    # hopper mouth with two grinding rollers
    for y in range(3, 13):
        for x in range(3, 13):
            img.putpixel((x, y), DARKER + (255,))
    for y in range(3, 13):
        for x in (4, 5, 6, 9, 10, 11):
            ridge = (y + (0 if x < 8 else 1)) % 2 == 0
            img.putpixel((x, y), (IRON if ridge else IRON_D) + (255,))
    for i in range(3, 13):
        img.putpixel((i, 2), IRON_L + (255,))
        img.putpixel((2, i), IRON_L + (255,))
        img.putpixel((i, 13), IRON_D + (255,))
        img.putpixel((13, i), IRON_D + (255,))
    img.putpixel((7, 6), BITS[0] + (255,))
    img.putpixel((8, 9), BITS[2] + (255,))
    return img


def bottom():
    img = frame(stone(4))
    for y in range(5, 11):
        for x in range(5, 11):
            img.putpixel((x, y), DARK + (255,))
    return img


side().save(OUT + "bitcrusher_side.png")
front(False).save(OUT + "bitcrusher_front.png")
front(True).save(OUT + "bitcrusher_front_on.png")
top().save(OUT + "bitcrusher_top.png")
bottom().save(OUT + "bitcrusher_bottom.png")
