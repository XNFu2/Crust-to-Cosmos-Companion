"""Run with Python 3 and Pillow. Coordinates refer to GUI pixels, not atlas UVs."""
import argparse
from pathlib import Path
from random import Random
from PIL import Image, ImageDraw, ImageColor

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/crust_to_cosmos/textures/gui"
WIDTH = 230
rng = Random()
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--check", action="store_true", help="Verify pixels without writing the assets")
parser.add_argument("--advanced-only", action="store_true", help="Only process separator and tower panels")
args = parser.parse_args()
advanced = ("electromagnetic_separator", "plasma_refining_tower")


def rect(x, y, w, h, c):
    pen.rectangle((x, y, x+w-1, y+h-1), c)


def grain(x, y, w, h, c, amplitude):
    rgb = ImageColor.getrgb(c)
    for j in range(y, y+h):
        row = rng.randint(-2, 2)
        for i in range(x, x+w):
            noise = rng.randint(-amplitude, amplitude) + row
            im.putpixel((i, j), tuple(v + noise for v in rgb) + (255,))


def bevel(x, y, w, h, light="#8b8886", shade="#282627"):
    rect(x, y, w, 1, light)
    rect(x, y+1, 1, h-1, light)
    rect(x+w-1, y+1, 1, h-1, shade)
    rect(x+1, y+h-1, w-1, 1, shade)


def bolt(x, y):
    rect(x, y, 3, 3, "#242426")
    rect(x, y, 2, 2, "#767372")
    rect(x, y, 1, 1, "#bcb8b1")


def grid(x, y, cols, rows, step=18, accent=None, icon=None):
    for j in range(rows):
        for i in range(cols):
            a, b = x+i*step, y+j*18
            grain(a, b, 16, 16, "#393839", 4)
            bevel(a-1, b-1, 18, 18, "#161618", "#8a8886")
            if accent:
                rect(a+5, b-1, 6, 1, accent)
            if icon:
                for r, line in enumerate(icon):
                    for k, pix in enumerate(line):
                        if pix == "#":
                            rect(a+3+k, b+3+r, 1, 1, "#535153")


def tube(x, y, w, h):
    rect(x, y, w, h, "#242425")
    bevel(x-1, y-1, w+2, h+2)
    rect(x+1, y+1, 2, h-2, "#393839")


def plate(h):
    global im, pen
    im = Image.new("RGBA", (256, 256))
    pen = ImageDraw.Draw(im)
    # The lower inventory is drawn from IE's resource pack at runtime.
    rng.seed(h)
    grain(0, 0, WIDTH, h, "#555355", 5)
    bevel(0, 0, WIDTH, h)
    bevel(4, 4, WIDTH-8, h-8, "#333234", "#777474")
    grain(5, 5, WIDTH-10, h-10, "#595859", 5)
    for x in range(6, WIDTH, 18):
        for y in (1, h-4):
            bolt(x, y)
    for y in range(12, h-6, 16):
        for x in (1, WIDTH-4):
            bolt(x, y)
    # Recessed manufacturer's nameplate
    rect(9, 8, 212, 13, "#353436")
    bevel(9, 8, 212, 13, "#201f21", "#95918d")
    rect(12, 10, 2, 8, "#d68b31")
    for x in (27, WIDTH-33):
        bevel(x, h-5, 6, 5, "#928f8c", "#262528")
        bolt(x+2,h-4)


def save(name):
    if args.advanced_only and name not in advanced:
        return
    path = ASSETS / (name + ".png")
    if args.check:
        with Image.open(path) as original:
            if original.size != im.size or original.convert("RGBA").tobytes() != im.tobytes():
                raise SystemExit(f"Stale panel: {path}")
        print("OK", name)
    else:
        im.save(path, optimize=True)


BLUE, AMBER = "#688fc6", "#e19942"
mold = ["##########", "#........#", "#.######.#", "#.######.#", "#.######.#",
        "#.######.#", "#.######.#", "#.######.#", "#........#", "##########"]
funnel = ["##########", ".########.", "..######..", "...####...", "....##....",
          "....##....", "....##....", "....##....", "....##...."]
plan = ["########..", "#......#..", "#.####.#..", "#......#..", "#.###..#..",
        "#......#..", "#.####.#..", "#......#..", "########.."]

plate(150)
grid(16, 24, 10, 1, 20, accent=BLUE)
grid(16, 42, 10, 1, 20, icon=mold)
grid(16, 72, 10, 1, 20, icon=funnel)
grid(16, 91, 3, 3, accent=BLUE)
grid(144, 91, 3, 3, accent=AMBER)
tube(209, 90, 10, 54)
save("heavy_metal_press")

plate(130)
grid(11, 27, 8, 1, icon=plan)
grid(11, 53, 4, 3, accent=BLUE)
grid(162, 58, 2, 2, accent=AMBER)
tube(91, 52, 14, 54)
tube(209, 27, 10, 91)
save("precision_assembler")

plate(120)
grid(11, 55, 3, 2, accent=BLUE)
grid(147, 55, 2, 2, accent=AMBER)
for x in (70, 88, 187):
    tube(x, 48, 14, 50)
tube(209, 48, 10, 61)
save("universal_processor")

plate(118)
grid(20, 51, 1, 2)
grid(177, 51, 1, 2)
tube(209, 30, 10, 76)
for x in (75, 105, 135):
    rect(x, 40, 2, 7, "#322e29")
for x in (87, 123):
    rect(x, 83, 2, 8, "#322e29")
for y in (55, 75):
    rect(60, y, 87, 2, "#322e29")
tube(64, 45, 80, 40)
save("hv_capacitor_bank")

plate(148)
grid(11, 28, 2, 2, accent=BLUE)
grid(11, 71, 2, 2, accent=BLUE)
grid(58, 36, 1, 1, icon=mold)
grid(142, 28, 2, 2, accent=AMBER)
grid(134, 71, 3, 2, accent=AMBER)
for i in range(6):
    tube(52+i*13, 70, 11, 36)
for x in (185, 201):
    tube(x, 27, 13, 36)
tube(209, 70, 10, 36)
save("ore_processor")

# Freestanding ceramic console. Includes all 36 player slots; no external GUI atlas.
def console_slots(x, y, width, height):
    for row in range(height):
        for column in range(width):
            sx, sy = x + column * 18, y + row * 18
            rect(sx - 1, sy - 1, 18, 18, "#38434c")
            rect(sx, sy, 16, 16, "#71808b")
            rect(sx, sy + 15, 16, 1, "#91a0aa")


for index, (name, accent) in enumerate(zip(advanced, ("#65f8f1", "#ff9adb"))):
    im = Image.new("RGBA", (512, 256))
    pen = ImageDraw.Draw(im)
    # Stepped corners and a single highlight along the moulded upper edge.
    for inset, c in enumerate(("#232c35", "#88949d", "#f0f4f7", "#cdd3d9")):
        for k in range(5):
            rect(inset + 4 - k, inset + k, 302 - 2 * (inset + 4 - k),
                 218 - 2 * (inset + k), c)
    rect(8, 6, 286, 16, "#232c35")
    rect(221, 7, 72, 14, "#38434c")
    logo = (("...####...", ".##....##.", ".#..##..#.", "#..####..#",
             "#..####..#", ".#..##..#.", ".##....##.", "...####..."),
            ("....##....", "..##..##..", "##..##..##", "..######..",
             "...####...", ".##.##.##.", "...####...", "....##...."))[index]
    for y, row in enumerate(logo):
        for x, bit in enumerate(row):
            if bit == "#":
                rect(11 + x, 10 + y, 1, 1, accent)
    for x, trim in ((11, "#519ef1"), (167, "#ffaf59")):
        console_slots(x, 27, 6, 4)
        rect(x - 1, 24, 108, 2, trim)
    rect(122, 25, 42, 74, "#38434c")
    rect(124, 27, 12, 70, "#232c35")
    rect(138, 27, 24, 70, "#232c35")
    rect(279, 25, 14, 95, "#38434c")
    rect(281, 27, 10, 91, "#232c35")
    rect(9, 103, 266, 17, "#232c35")
    rect(94, 106, 1, 11, "#71808b")
    rect(197, 104, 77, 15, "#38434c")
    rect(4, 124, 294, 4, "#88949d")
    rect(4, 124, 294, 2, "#38434c")
    for x in (11, 267):
        rect(x, 124, 24, 2, accent)
    rect(66, 132, 170, 81, "#88949d")
    rect(67, 133, 168, 79, "#f0f4f7")
    console_slots(71, 136, 9, 3)
    console_slots(71, 194, 9, 1)
    for x in (28, 261):
        for y in range(139, 159, 5):
            rect(x, y, 13, 3, "#88949d")
            rect(x, y, 13, 2, "#38434c")
        rect(x + 4, 172, 5, 33, "#88949d")
        rect(x + 4, 172, 5, 18, "#38434c")
        rect(x + 5, 173, 3, 16, accent)
    save(name)
