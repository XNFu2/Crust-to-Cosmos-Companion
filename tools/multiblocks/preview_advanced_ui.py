"""Offline layout check. Python 3 + Pillow, nbtlib only, no client or Gradle.

python -B tools/multiblocks/preview_advanced_ui.py [--output image.png] [--layer 3] [--lang en_us]
python -B tools/multiblocks/preview_advanced_ui.py --machine plasma_refining_tower --layer 15
Use --panels-only to skip assembly views. Assembly icons show block faces and the controller.
Only --output writes a file. Schematic fonts and sample meter readings are not game captures.
"""
import argparse
from collections import Counter
from functools import lru_cache
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


@lru_cache
def font(size):
    for face in ("C:/Windows/Fonts/msyh.ttc", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(face, size)
        except OSError:
            pass
    return ImageFont.load_default(size)

RES = Path(__file__).resolve().parents[2] / "src/main/resources"
ASSETS = RES / "assets/crust_to_cosmos"
INK, MUTED = "#ebf4f5", "#b3c3ce"
S = 3
MACHINES = ("electromagnetic_separator", "plasma_refining_tower")


def read(path):
    return json.loads((ASSETS / path).read_text(encoding="utf-8"))


class Canvas:
    def __init__(self, img):
        self.img = img
        self.d = ImageDraw.Draw(img)

    def rect(self, x, y, w, h, color, outline=False):
        self.d.rectangle((x*S, y*S, (x+w)*S-1, (y+h)*S-1),
                         fill=None if outline else color, outline=color if outline else None, width=S)

    def text(self, x, y, w, value, color=INK, *, centre=False):
        f = font(8*S)
        size = self.d.textlength(value, font=f)
        if size > w*S:
            f = font(max(1, round(8*S * w*S / size)))
        self.d.text(((x+(w/2 if centre else 0))*S, (y+4)*S), value,
                    fill=color, font=f, anchor="mm" if centre else "lm")

    def icon(self, icon, x, y, size=16):
        scale = size*S / max(icon.size)
        im = icon.resize(tuple(round(i*scale) for i in icon.size), Image.Resampling.NEAREST)
        self.img.paste(im, (x*S + (size*S-im.width)//2, y*S + (size*S-im.height)//2), im)


def panel(name, tr, accent):
    base = Image.open(ASSETS / f"textures/gui/{name}.png").crop((0, 0, 302, 218))
    g = Canvas(base.resize((302*S, 218*S), Image.Resampling.NEAREST))
    # The same slot coordinates as AdvancedMenu, including the hotbar gap.
    occupied = set()
    for x, y, w, h in [(124, 27, 12, 70), (138, 27, 24, 70), (281, 27, 10, 91),
                       (221, 7, 72, 14), (9, 103, 266, 17)]:
        occupied.update((i, j) for i in range(x, x+w) for j in range(y, y+h))
    for x, y, columns, rows in [(11, 27, 6, 4), (167, 27, 6, 4), (71, 136, 9, 3), (71, 194, 9, 1)]:
        for col in range(columns):
            for row in range(rows):
                px, py = x+18*col, y+18*row
                footprint = {(i, j) for i in range(px-1, px+17) for j in range(py-1, py+17)}
                if not occupied.isdisjoint(footprint):
                    raise ValueError(f"slot overlap at {px}, {py}")
                occupied.update(footprint)
                if base.getpixel((px, py)) == base.getpixel((px-1, py-1)):
                    raise ValueError(f"missing slot bevel at {px}, {py}")
    for x, y, width, value, colour in [
            (24, 10, 193, tr(name), INK), (225, 10, 64, tr("export_on"), accent),
            (139, 36, 22, "x96", accent), (139, 80, 22, "78%", INK),
            (12, 108, 80, tr("status.running"), accent), (98, 108, 96, "1048576 FE/t", "#ffca72"),
            (200, 108, 71, tr("primary" if name == MACHINES[0] else "refining"), accent)]:
        g.text(x, y, width, value, colour, centre=True)
    for h in range(-6, 7):
        x = 153 if abs(h) > 2 else 140
        end = 160 - abs(h)
        g.rect(x, 62+h, end-x, 1, "#667a8a")
        g.rect(x, 62+h, min(155, end)-x, 1, accent)
    for x, w, h, level, color in [(124, 12, 70, 51, "#517aaa"), (281, 10, 91, 66, "#61df99")]:
        g.rect(x, 27+h-level, w, level, color)
        if x == 281:
            g.rect(x, 27+h-level, 2, level, "#a7ffc9")
        for k in range(1, 8):
            g.rect(x, 27+k*h//8, 5, 1, "#eaf4f6")
    return g.img


def assembly(name, layer, tr, accent, icon):
    import nbtlib
    nbt = nbtlib.load(RES / f"data/crust_to_cosmos/structure/multiblocks/{name}.nbt")
    w, h, depth = map(int, nbt["size"])
    if layer > h or layer < 1:
        raise ValueError(f"{name}: layer must be in 1..{h}")
    palette = [str(p["Name"]).split(":")[1] for p in nbt["palette"]]
    entries = {tuple(map(int, b["pos"])): (palette[int(b["state"])], "ctc_role" in b) for b in nbt["blocks"]}
    total = Counter(m for m, _ in entries.values())
    here = Counter(m for (_, y, _), (m, _) in entries.items() if y == layer-1)
    keys = sorted(total, key=lambda k: (-total[k], k))
    if len(keys) > 6:
        raise ValueError(f"{name}: assembly guide and JEI card only have six rows")
    print(f"{name} {w}x{depth}x{h} layer {layer}: {sum(here.values())}/{sum(total.values())} blocks")
    g = Canvas(Image.new("RGB", (306*S, 230*S), "#192129"))
    g.rect(0, 0, 306, 230, "#87969e", True)
    g.rect(2, 2, 302, 19, "#35414a")
    g.rect(5, 6, 2, 11, accent)
    g.text(11, 8, 146, tr(name))
    g.text(162, 8, 116, tr("size") % (w, depth, h), accent)
    g.text(290, 7, 8, "x")
    g.text(10, 25, 286, tr("bay_swap" if layer == 2 else "place"), "#ffce63" if layer == 2 else MUTED)
    g.text(176, 41, 121, tr("materials"), accent)
    for i, k in enumerate(["select", "dismantle", "redstone"]):
        g.text(176, 181+i*14, 121, tr(k), MUTED)
    cell = 154 // max(w, depth)
    for z in range(depth):
        for x in range(w):
            px = 10+(154-cell*w)//2+x*cell
            py = 39+(154-cell*depth)//2+z*cell
            m, marked = entries.get((x, layer-1, z), (None, False))
            g.rect(px, py, cell-1, cell-1, "#455361" if m else "#26313b")
            if m:
                g.icon(icon(m), px, py, cell-1)
            if marked:
                g.rect(px, py, cell, cell, accent, True)
            if layer == 2 and abs(x-w//2) == 1 and z in (0, depth-1):
                assert m == "advanced_casing"
                g.rect(px, py, cell, cell, "#ffce63", True)
    g.text(10, 196, 154, tr("front"), accent, centre=True)
    for x, arrow in [(10, "<"), (141, ">")]:
        g.rect(x, 208, 23, 16, "#35414a")
        g.text(x, 212, 23, arrow, centre=True)
    g.text(33, 212, 108, tr("layer") % (layer, h), centre=True)
    j = Canvas(Image.new("RGB", (170*S, 88*S), "#202832"))
    j.text(1, 5, 168, tr(name), accent, centre=True)
    for i, m in enumerate(keys):
        sy = 57+20*i
        g.rect(174, sy, 125, 19, "#2c3740")
        g.icon(icon(m), 178, sy+1)
        g.text(196, sy+1, 100, tr(m))
        g.text(196, sy+10, 100, f"{here[m]} / {total[m]}", accent)
        px, py = 7+i%3*55, 20+i//3*21
        j.rect(px-1, py-1, 18, 18, "#8b8b8b")
        j.icon(icon(m), px, py)
        j.text(px+20, py+4, 31, f"x{total[m]}")
    j.rect(144, 64, 18, 18, "#8b8b8b")
    j.icon(icon(name), 145, 65)
    j.rect(6, 64, 129, 18, "#616c77")
    j.text(6, 69, 129, tr("assembly"), centre=True)
    return g.img, j.img


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    args.add_argument("--machine", choices=MACHINES, help="Limit preview to one machine, e.g. for tower layers 8 to 15")
    args.add_argument("--layer", type=int, default=3)
    args.add_argument("--panels-only", action="store_true", help="Skip assembly and JEI guide images")
    args.add_argument("--output", type=Path)
    opts = args.parse_args()
    strings = read(f"lang/{opts.lang}.json")

    def tr(key):
        return next(strings[p + key] for p in ("gui.crust_to_cosmos.advanced.", "block.crust_to_cosmos.",
                    "gui.crust_to_cosmos.common.") if p + key in strings)

    @lru_cache
    def icon(name):
        # Use the controller face as the machine symbol, including in the JEI mock-up.
        face = {MACHINES[0]: "electromagnetic_controller", MACHINES[1]: "plasma_controller"}.get(name, name)
        with Image.open(ASSETS / f"textures/block/{face}.png") as image:
            return image.crop((0, 0, image.width, image.width)).convert("RGBA")

    machines = (opts.machine,) if opts.machine else MACHINES
    page = Canvas(Image.new("RGB", ((330 if opts.panels_only else 834)*S, (36 + len(machines)*250)*S), "#101721"))
    cn = opts.lang == "zh_cn"
    page.text(14, 10, page.img.width//S-28, "离线界面预览　·　字体、物品图标和读数为模拟效果，非游戏截图" if cn else
              "Offline layout preview   /   Simulated fonts, icons and readings. No game capture.", MUTED)
    for i, name in enumerate(machines):
        y = 33 + 250*i
        accent = "#65f8f1" if name == MACHINES[0] else "#ff9adb"
        gui = panel(name, tr, accent)
        page.img.paste(gui, (14*S, (y+6)*S), gui)
        if opts.panels_only:
            print(f"{name}: checked 48 machine and 36 inventory slots")
            continue
        guide, jei = assembly(name, opts.layer, tr, accent, icon)
        page.img.paste(guide, (514*S, y*S))
        page.img.paste(jei, (330*S, (y+66)*S))
        page.text(330, y+45, 170, "JEI   /   " + tr("assembly"), accent, centre=True)
        page.text(330, y+172, 170, tr("guide"), MUTED, centre=True)
    if opts.output:
        page.img.save(opts.output, format="PNG", optimize=True)
        print(f"Wrote {opts.output}")


if __name__ == "__main__":
    main()
