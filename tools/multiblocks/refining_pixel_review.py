"""python -B tools/multiblocks/refining_pixel_review.py CLIENT.jar [--write]

Local-only PNG previews and CSV under build/pixel-review. --write updates
generated block textures first. Fails on byte mismatch or palette violations.
"""
import argparse
import csv
import io
from colorsys import rgb_to_hsv
from pathlib import Path
from zipfile import ZipFile

from PIL import Image, ImageColor, ImageDraw

import refining_assets as r


def cube(top, front, side):
    out = Image.new("RGBA", (64, 64))
    d = ImageDraw.Draw(out)
    for face, light, origin, dx, dy in (
        (side, .72, (32, 32), (2, -1), (0, 2)),
        (front, .88, (0, 16), (2, 1), (0, 2)),
        (top, 1, (32, 0), (2, 1), (-2, 1)),
    ):
        for y in range(16):
            for x in range(16):
                *rgb, a = face.getpixel((x, y))
                if not a:
                    continue
                u = origin[0] + dx[0]*x + dy[0]*y
                v = origin[1] + dx[1]*x + dy[1]*y
                points = [(u+dx[0]*i+dy[0]*j, v+dx[1]*i+dy[1]*j)
                          for i, j in ((0, 0), (1, 0), (1, 1), (0, 1))]
                d.polygon(points, tuple(round(c*light) for c in rgb))
    return out


def audit(atlas, output):
    metal = {ImageColor.getrgb(c) for c in (*r.METAL, r.BASE)}
    with (output / "audit.csv").open("w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["name", "colors", "main_H", "main_S", "main_V", "metal_S", "metal_V", "clear"])
        for name, im in atlas.items():
            colors = im.getcolors()
            assert im.size in ((16, 16), (16, 64)) and len(colors) <= 12
            opaque = [(n, c[:3]) for n, c in colors if c[3]]
            main = max(opaque)[1]
            h, s, v = rgb_to_hsv(*main)
            parts = [(n, rgb_to_hsv(*c)) for n, c in opaque if c in metal]
            weight = sum(n for n, _ in parts)
            sat = sum(n*hsv[1] for n, hsv in parts) / weight if weight else None
            val = sum(n*hsv[2] for n, hsv in parts) / weight / 255 if weight else None
            assert not weight or .005 <= sat <= .1
            clear = im.getchannel("A").histogram()[0]
            assert clear >= 180 if name == "containment_glass" else not clear
            if im.height == 64:
                frames = [im.crop((0, y, 16, y+16)) for y in range(0, 64, 16)]
                assert len({frame.tobytes() for frame in frames}) == 4
                for x in (*range(6), *range(11, 16)):
                    assert len({frame.crop((x, 0, x+1, 16)).tobytes() for frame in frames}) == 1
            elif name != "containment_glass":
                for x in range(16):
                    for xy in ((x, 0), (x, 15), (0, x), (15, x)):
                        assert im.getpixel(xy)[:3] == ImageColor.getrgb(r.BASE)
            writer.writerow([name, len(colors), round(h*360), round(s, 3), round(v/255, 3),
                             round(sat, 3) if weight else "", round(val, 3) if weight else "", clear])


def previews(atlas, jar, output):
    def vanilla(name):
        data = jar.read("assets/minecraft/textures/"+name+".png")
        return Image.open(io.BytesIO(data)).convert("RGBA").crop((0, 0, 16, 16))

    items = [vanilla("item/"+name) for name in
             ("iron_ingot", "diamond", "amethyst_shard", "glass_bottle", "nether_star")]
    blocks = [vanilla("block/"+name) for name in
              ("iron_block", "lodestone_side", "blast_furnace_front", "crafter_north", "copper_block")]
    grid = Image.new("RGB", (6*166, 5*166), "#8B8B8B")
    slots = Image.new("RGB", (11*36, 4*36), "#8B8B8B")
    wall = Image.new("RGB", (6*82, 4*82), "#777777")
    iso = Image.new("RGB", (6*70, 4*70), "#8B8B8B")
    k = cubes = 0
    for i, (name, im) in enumerate(atlas.items()):
        for y in range(0, im.height, 16):
            tile = im.crop((0, y, 16, y+16)).resize((160, 160), 0)
            d = ImageDraw.Draw(tile)
            for j in range(0, 160, 10):
                d.line((0, j, 159, j), "#686868")
                d.line((j, 0, j, 159), "#686868")
            grid.paste(tile, (k%6*166, k//6*166), tile)
            k += 1
        front = im.crop((0, 0, 16, 16))
        row, col = divmod(i, 6)
        for j, face in enumerate([*items, front]):
            tile = face.resize((32, 32), 0)
            slots.paste(tile, (2+36*(j if j < 5 else j+col), 2+36*row), tile)
        for y in range(5):
            for x in range(5):
                tile = front if 0 < x < 4 and 0 < y < 4 else blocks[(x+y)%5]
                wall.paste(tile, (col*82+x*16, row*82+y*16), tile)
        top = atlas.get(name+"_top", atlas["flux_lid"] if name in r.SIGNS else front)
        side = atlas["advanced_casing"] if name.endswith("_controller") else front
        if name.endswith("_top") or name == "flux_lid":
            continue
        tile = cube(top, front, side)
        iso.paste(tile, ((cubes%6)*70, (cubes//6)*70), tile)
        cubes += 1
    for name, im, factor in (("grid", grid, 1), ("slots", slots, 1), ("wall", wall, 2), ("iso", iso, 2)):
        im.resize((im.width*factor, im.height*factor), 0).save(output/(name+".png"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("client", type=Path)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    output = Path(__file__).resolve().parents[2] / "build/pixel-review"
    output.mkdir(parents=True, exist_ok=True)
    atlas = dict(r.images())
    audit(atlas, output)
    with ZipFile(args.client) as jar:
        previews(atlas, jar, output)
    for path, data in r.textures():
        if args.write:
            path.write_bytes(data)
        assert path.read_bytes() == data, path
    print(len(atlas), "textures verified", output)
