"""Original 16px refinery block faces. textures() yields absolute paths and encoded data."""
import io
import json
from pathlib import Path

from PIL import Image, ImageDraw

BLOCK = Path(__file__).resolve().parents[2] / "src/main/resources/assets/crust_to_cosmos/textures/block"

BASE = '#82888C'
ASSETS = BLOCK.parents[1]
NS = 'crust_to_cosmos:'
# Metal shadows shift towards cool steel, the polished edge towards ivory.
METAL = ("#2c2e30", "#414447", "#565a5e", "#71767b",
         "#989da3", "#b7bec3", "#d8dcdd", "#f4f3ed")
CYAN = ("#15547b","#138dac","#36e4e4","#c2fff1")
VIOLET = ("#50317e","#9355d5","#e2a1ff","#fff2fa")
COPPER_TONES = ("#793e34","#b85e3a","#f49850","#ffdb8f")
EMERALD = ("#20615a","#27a57a","#77e08f","#dcffb1")
RED = ("#77353c","#c44548","#fc7150","#ffcd97")
WATER = ("#324b97","#3a7fe6","#63d7ff","#defffc")
GOLD = ("#89502c","#c5802c","#ffd64f","#fff7c0")


def casing():
    image = Image.new("RGBA", (16, 16), BASE)
    draw = ImageDraw.Draw(image)
    draw.rectangle((1, 1, 14, 14), "#C5CBCA")
    for rect in [(1, 1, 10, 2), (1, 3, 5, 4), (1, 5, 2, 8), (11, 1, 14, 1)]:
        draw.rectangle(rect, METAL[6])
    for rect in [(7, 14, 14, 14), (13, 12, 14, 13), (14, 7, 14, 11)]:
        draw.rectangle(rect, METAL[5])
    for x, y in ((2, 12), (12, 2)):
        draw.rectangle((x, y, x+1, y), METAL[5])
        draw.point((x, y+1), METAL[6])
    draw.line((4, 1, 8, 1), METAL[7])
    return image


class Pixels:
    def __init__(self, base, accent=CYAN):
        self.palette = (*METAL, *accent)
        self.image = Image.new("RGBA", (16, 16), self.palette[base] if base is not None else (0, 0, 0, 0))
        self.draw = ImageDraw.Draw(self.image)

    def rect(self, x,y, x1,y1, index):
        self.draw.rectangle((x,y,x1,y1),fill=self.palette[index])

    def line(self, x,y, x1,y1, index):
        self.draw.line((x,y,x1,y1),fill=self.palette[index])

    def stamp(self, x, y, rows):
        for j,row in enumerate(rows):
            for i,pixel in enumerate(row):
                if pixel != ".":
                    self.rect(x+i,y+j,x+i,y+j,int(pixel,16))

    def corners(self, marks):
        for x,y,index in marks:
            for _ in range(4):
                self.rect(x,y,x,y,index)
                x,y = 15-y,x


def json_asset(path, data):
    return ASSETS / path, (json.dumps(data,indent=2)+"\n").encode()


def assembly_tool():
    """Open steel jaws, cyan indicator and copper-wrapped grip."""
    p = Pixels(None, CYAN + COPPER_TONES)
    rows = (
        "..........0000..",
        ".........07650..",
        "........07640...",
        "........06540..0",
        "........05432005",
        "........049a8450",
        ".......063ba9330",
        "......076389320.",
        ".....0fe532000..",
        "....05dec20.....",
        "...0fe43c0......",
        "..05dec20.......",
        ".07543c0........",
        "0630320.........",
        "042320..........",
        ".0000...........",
    )
    assert len(rows) == 16 and all(len(row) == 16 for row in rows)
    p.stamp(0, 0, rows)
    out = io.BytesIO()
    p.image.save(out, format="PNG")
    yield ASSETS / "textures/item/assembly_tool.png", out.getvalue()
    yield json_asset("models/item/assembly_tool.json", {
        "parent": "minecraft:item/handheld", "textures": {"layer0": NS + "item/assembly_tool"}})



PORCELAIN = ("#765047", "#BC8651", "#EED295", "#FFF4D3")


def face(accent=CYAN):
    p = Pixels(None, accent)
    p.image.paste(casing())
    return p


def frame():
    # Graphite box section. One recessed web, with stepped keeper plates.
    p = face()
    p.rect(1, 1, 14, 14, 1)
    p.rect(2, 2, 13, 13, 3)
    p.rect(3, 4, 12, 11, 0)
    p.rect(4, 5, 11, 10, 1)
    p.rect(5, 6, 10, 8, 2)
    p.line(5, 6, 9, 6, 3)
    p.line(2, 2, 12, 2, 5)
    p.line(2, 3, 2, 12, 4)
    p.line(4, 12, 11, 12, 4)
    p.corners([(2, 2, 1), (3, 3, 5)])
    return p.image


def lid(*, overlay=False):
    p = Pixels(None) if overlay else face()
    for x in (4, 9):
        for y in range(4, 12, 2):
            p.line(x, y, x+2, y, 3)
            p.line(x+1, y+1, x+2, y+1, 6)
    return p.image


def drum(accent):
    p = face(accent)
    if accent == PORCELAIN:
        p.rect(1, 2, 14, 13, 2)
        for y in (2, 6, 10):
            p.rect(3, y, 12, y+3, 8)
            p.rect(1, y, 14, y+1, 10)
            p.line(2, y, 9, y, 11)
            p.line(2, y+2, 13, y+2, 9)
            p.line(11, y+1, 13, y+1, 9)
    else:
        for y in range(2, 14, 3):
            p.rect(1, y, 14, y+2, 8)
            p.rect(1, y, 14, y+1, 9)
            p.line(2, y, 12, y, 10)
            p.line(3, y, 5, y, 11)
            p.line(3, y+1, 6, y+1, 10)
            p.line(13, y+1, 14, y+1, 8)
        for x in (7, 8):
            p.line(x, 1, x, 14, 5 if x == 7 else 3)
    return p.image


def cap(accent):
    p = face(accent)
    # Stepped octagonal shoulder and central bore.
    for y, inset in enumerate((5, 3, 2, 2, 1, 1, 1, 1, 1, 1, 2, 2, 3, 5), 1):
        p.line(inset, y, 15-inset, y, 9 if y > 9 else 10)
        if y <= 8:
            p.line(inset, y, inset+1, y, 11)
        if y >= 7:
            p.line(14-inset, y, 15-inset, y, 8)
    p.line(5, 1, 9, 1, 11)
    p.line(5, 14, 10, 14, 8)
    for y, x in enumerate((6, 5, 4, 4, 4, 4, 5, 6), 4):
        p.line(x, y, 15-x, y, 2 if y < 9 else 4)
    p.rect(6, 6, 9, 9, 1)
    return p.image


def glass():
    p = Pixels(None, ("#8EC9D9", "#B6E6ED", "#E3FAFF"))
    p.corners([(0, i, 9) for i in range(16)])
    for x, y in ((2, 5), (3, 4), (4, 3), (5, 2), (12, 12), (11, 13), (13, 11)):
        p.rect(x, y, x, y, 10)
    p.corners([(0, 0, 8), (0, 1, 8), (1, 0, 8)])
    return p.image


SIGNS = {
    "flux_port": (GOLD, "..aaaa.. .abbbba. ab....ba a..99..a a..99..a aa....aa .aaaaaa. ..9999.."),
    "flux_feed": (EMERALD, "...bb... ...bb... .b.aa.b. .abbbba. ..aaaa.. ...aa... ........ .aaaaaa."),
    "flux_eject": (COPPER_TONES, "...bb... ..bbbb.. .abaaba. .a.aa.a. ...aa... ...aa... ........ .aaaaaa."),
    "flux_fluid": (WATER, "...aa... ...ba... ..bbaa.. .bbaaaa. .baaaa9. .aaaa99. .9aaaa9. ..9999.."),
    "flux_power": (GOLD, "....bbb. ...bbb.. ..bba... .baaaaa. .aaaaaa. ...aaa.. ..aaa... .aa....."),
    "flux_switch": (RED, "..bbb... .bbaaa.. .baaaa.. ..aaa... ...99... ..99.... .aaaaaa. .999999."),
    "flux_gauge": (GOLD, "......bb ......ba ...bb.ba ...ba.ba ...aa.aa ...aa.aa bb.aa.aa aa.aa.aa"),
    "electromagnetic_controller": (CYAN, ".bb..bb. .bb..bb. ........ .aa..aa. .aa..aa. .aa..aa. .aaaaaa. ..9999.."),
    "plasma_controller": (VIOLET, "...b.... ...bb... ..abb.a. .aabbaa. .abbbaa. .abbbba. ..abba.. ...99..."),
    "parallel_module": (CYAN, ".bb..bb. .aa..aa. .aa..aa. .99..99. .bb..bb. .aa..aa. .aa..aa. .99..99."),
    "speed_module": (GOLD, "........ bb..bb.. .bb..bb. ..bb..bb ..aa..aa .aa..aa. aa..aa.. ........"),
    "efficiency_module": (EMERALD, ".....bbb ...bbbba ..bba.aa .bba.aaa .ba.aaa9 .a.aaa9. ..aa99.. .a......"),
}


def panel(name, *, overlay=False):
    accent, sign = SIGNS[name]
    p = Pixels(None, accent) if overlay else face(accent)
    rows = sign.split()
    assert len(rows) == 8 and all(len(row) == 8 for row in rows)
    if name.endswith("_module"):
        p.rect(3, 2, 12, 12, 2)
        p.line(3, 2, 9, 2, 4)
        for x in range(3, 13, 3):
            p.line(x, 13, x, 14, 9)
    elif name.endswith("_controller"):
        p.rect(2, 2, 13, 11, 1)
        p.line(3, 2, 8, 2, 3)
        p.line(3, 13, 6, 13, 3)
        p.line(9, 13, 10, 13, 9)
        p.line(11, 13, 12, 13, 10)
    else:
        for y, x in enumerate((5, 3, 3, 2, 2, 2, 2, 2, 2, 3, 3, 5), 2):
            p.line(x, y, 15-x, y, 2 if y < 5 else 3)
        p.rect(3, 4, 12, 11, 1)
        p.rect(4, 3, 11, 12, 1)
        p.corners([(2, 2, 3)])
    p.stamp(4, 3 if name.endswith("_controller") else 4, rows)
    return p.image


def conductor(accent):
    # Narrow polished pole pieces flank a single continuous vertical arc.
    strip = Image.new("RGBA", (16, 64))
    for phase in range(4):
        p = Pixels(0, accent)
        for x, c in enumerate((1, 4, 2, 0, 8, 9, 10, 10, 10, 10, 9, 8, 0, 1, 3, 0)):
            p.line(x, 0, x, 15, c)
        for y in range(16):
            t = (y + phase * 4) % 16
            if t < 11:
                p.line(6 if t < 4 else 7, y, 8 if t < 7 else 7, y, 11)
            elif t in (12, 13):
                p.line(9, y, 10, y, 9)
        strip.paste(p.image, (0, phase*16))
    return strip


def bay(*, overlay=False):
    # Gold locating tabs on a brushed, recessed mounting plate.
    p = Pixels(None, GOLD) if overlay else face(GOLD)
    p.rect(3, 3, 12, 12, 3)
    p.rect(4, 4, 11, 11, 5)
    p.rect(5, 6, 10, 9, 2)
    p.line(6, 7, 9, 7, 4)
    for x in (2, 11):
        for y in (2, 11):
            p.rect(x, y, x+2, y+2, 8)
            p.rect(x, y, x+2, y+1, 9)
            p.line(x, y, x+1, y, 10)
    return p.image


def images():
    yield "flux_bay", bay()
    yield "advanced_casing", casing()
    yield "core_frame", frame()
    yield "flux_lid", lid()
    yield "containment_glass", glass()
    for name, accent in (("field_winding", COPPER_TONES), ("torch_insulator", PORCELAIN)):
        yield name, drum(accent)
        yield name+"_top", cap(accent)
    for name in SIGNS:
        yield name, panel(name)
    yield "flux_lit_ion", conductor(CYAN)
    yield "flux_lit_plasma", conductor(VIOLET)


def textures():
    for name, image in images():
        out = io.BytesIO()
        image.save(out, format="PNG")
        yield BLOCK / (name+".png"), out.getvalue()
        if image.height == 64:
            yield json_asset(f"textures/block/{name}.png.mcmeta",
                             {"animation": {"frametime": 5, "interpolate": True}})
