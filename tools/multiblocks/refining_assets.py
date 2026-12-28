"""Original 16 px skins for the field machines, including compact inventory models."""
from colorsys import rgb_to_hsv
import io
import json

from PIL import Image, ImageDraw, ImageColor

from refining import (ASSETS, NS, MATERIAL, Machine, model, mesh_asset,
                      FRAME, WHITE, LID, ION, PLASMA, COPPER, CERAMIC)

# Metal shadows shift towards cool steel, the polished edge towards ivory.
METAL = ("#2c2e30", "#414447", "#565a5e", "#71767b",
         "#989da3", "#b7bec3", "#d8dcdd", "#f4f3ed")
CYAN = ("#15547b","#138dac","#36e4e4","#c2fff1")
VIOLET = ("#693387","#be51e2","#ff96e6","#fff3ba")
COPPER_TONES = ("#793e34","#b85e3a","#f49850","#ffdb8f")
EMERALD = ("#20615a","#27a57a","#77e08f","#dcffb1")
RED = ("#77353c","#c44548","#fc7150","#ffcd97")
WATER = ("#324b97","#3a7fe6","#63d7ff","#defffc")
GOLD = ("#89502c","#c5802c","#ffd64f","#fff7c0")


class Pixels:
    def __init__(self, base, accent=CYAN):
        self.palette = (*METAL, *accent)
        self.image = Image.new("RGBA",(16,16),self.palette[base] if base is not None else (0,0,0,0))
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


def steel():
    # A shallow scarf joint with a short split latch. No dark tile perimeter.
    p = Pixels(6)
    p.line(0,0,15,0,5)
    p.line(1,1,8,1,7)
    p.line(1,2,1,5,7)
    p.rect(0,10,0,15,5)
    p.line(12,15,15,12,5)
    p.line(12,14,14,12,5)
    p.rect(14,14,15,15,5)
    p.line(1,14,4,14,5)
    p.rect(2,14,3,14,4)
    p.line(12,2,13,2,5)
    return p.image


def frame():
    p = Pixels(2)
    p.rect(0,0,15,1,3)
    p.line(0,0,9,0,4)
    p.rect(0,12,15,14,1)
    p.line(0,15,15,15,0)
    p.rect(2,2,13,3,1)
    p.rect(3,3,12,3,4)
    p.line(0,11,15,11,3)
    p.stamp(3,6,["550","410","00."])
    p.stamp(10,6,["550","410","00."])
    return p.image


def lid():
    p = Pixels(5)
    p.rect(0,3,15,12,6)
    p.rect(3,0,12,15,6)
    p.corners([(0,0,3),(1,0,4),(0,1,4),(1,1,4),(2,0,4),(0,2,4)])
    for y in (4,7,10):
        p.line(4,y+1,11,y+1,7)
        p.line(4,y,11,y,4)
        p.line(5,y,9,y,5)
    return p.image


def vent():
    p = Pixels(2)
    p.rect(2,0,13,15,0)
    for y in range(0,16,4):
        p.rect(2,y,13,y+1,3)
        p.line(3,y,10,y,5)
        p.line(11,y+1,13,y+1,2)
    p.line(0,0,0,15,4)
    p.line(14,0,14,15,1)
    return p.image


def winding(insulator):
    p = Pixels(1,VIOLET if insulator else COPPER_TONES)
    for y in (0,4,8,12):
        edge, face, shine, back = (4,6,7,2) if insulator else (9,10,11,8)
        p.rect(1,y,14,y+2,edge)
        p.rect(3,y,10,y+1,face)
        p.line(4,y,7,y,shine)
        p.line(11,y+2,14,y+2,back)
        p.line(2,y+2,3,y+2,back)
    if insulator:
        p.rect(0,6,15,9,8)
        p.rect(2,7,13,8,9)
        p.line(3,7,11,7,10)
        p.line(5,7,7,7,11)
    else:
        for i in (1,12):
            p.rect(i,0,i+2,15,1)
            p.line(i,0,i,15,4)
            p.line(i+1,0,i+1,15,3)
            for y in (2,13):
                p.line(i,y,i+1,y,6)
    return p.image


def glass(framed=False):
    p = Pixels(None,("#76b7c5","#9bdbde","#c4efe7","#ebfffa"))
    p.corners([(0,0,8)])
    p.line(2,4,4,2,10)
    p.line(4,5,5,4,9)
    p.line(3,3,4,2,11)
    if framed:
        p.line(0,0,15,0,10)
        p.line(0,1,0,15,9)
        p.line(1,15,15,15,8)
        p.line(15,1,15,14,8)
        p.line(10,13,13,10,9)
        p.line(12,13,13,12,10)
        p.corners([(0,0,11),(1,1,8),(1,0,10),(0,1,10),(2,1,9),(1,2,9)])
    return p.image


def conductor(accent, frame):
    # A four-frame travelling reflection. Only this inlaid strip moves.
    p = Pixels(9,accent)
    for x in range(16):
        phase = (x-4*frame) % 16
        if phase < 5:
            p.line(x,0,x,15,10)
        if phase == 1:
            p.line(x,0,x,15,11)
        if phase == 12:
            p.line(x,0,x,15,8)
    p.line(0,0,15,0,10)
    for y in (6,14):
        p.line(0,y,15,y,10)
        p.line(0,y+1,15,y+1,8)
    return p.image


# Each stencil fits an 8 x 8 service socket. The controls have a six-pixel
# dark indicator below the glyph, lit separately by the running machine.
SYMBOLS = {
    "flux_port": (GOLD, ["..aaaa..",".abbbba.","ab....ba","a..aa..a",
                         "a..aa..a","aa....aa",".aaaaaa.","..9999.."]),
    "flux_feed": (EMERALD, ["...bb...","...bb...",".b.ba.b.",".abbbba.",
                             "..aaaa..","9..99..9","a......a","aaaaaaaa"]),
    "flux_eject": (COPPER_TONES, ["...bb...","..bbbb..",".abaaba.",
                                   ".a.aa.a.","...aa...","9..99..9","a......a","aaaaaaaa"]),
    "flux_fluid": (WATER, ["...aa...","...ba...","..bbaa..",".bbaa99.",
                            ".baa999.",".aa999a.",".9999aa.","..9999.."]),
    "flux_power": (GOLD, ["....bbb.","...bbb..","..baa...",".baaaaa.",
                           ".aaaaa..","...aa...","..aa....",".a......"]),
    "flux_switch": (RED, ["..bb....","..bbb...",".bba....",".ba..99.",
                           ".a..9aa.","....9aa.","..99.99.","..aa...."]),
    "flux_gauge": (GOLD, ["......bb","......ba","...bb.ba","...ba.ba",
                           "bb.ba.aa","ba.aa.aa","aa.aa.aa","........"]),
    "electromagnetic_controller": (CYAN, [".aa..aa.","bb....bb","ba....ab","b.aaaa.b",
                                          "a.aaaa.a","aa....aa","aa....aa",".99..99."]),
    "plasma_controller": (VIOLET, ["...ba...","...ba...","..abba..",".abbbba.",
                                   ".abbbba.","..abba..","...aa...","...99..."]),
}


def socket(name):
    accent, glyph = SYMBOLS[name]
    assert len(glyph) == 8 and all(len(s)==8 for s in glyph), name
    p = Pixels(5,accent)
    p.line(1,0,13,0,7)
    p.line(0,1,0,11,6)
    p.line(15,3,15,14,3)
    p.line(1,15,14,15,3)
    p.corners([(0,0,2),(1,0,3),(0,1,3),(1,1,1),(2,1,4),(1,2,4)])
    p.rect(2,4,13,11,2)
    p.rect(4,2,11,13,2)
    p.rect(3,3,12,12,0)
    p.rect(4,3,11,10,1)
    if name.endswith("_controller") or name in ("flux_switch","flux_gauge"):
        p.stamp(4,2,glyph)
        p.rect(5,11,10,12,0)
        p.line(6,12,9,12,2)
        p.rect(2,5,2,9,9)
        p.rect(13,5,13,9,9)
    else:
        p.stamp(4,4,glyph)
        p.line(6,1,9,1,9)
        p.line(6,14,9,14,9)
    return p.image


def textures():
    images = {"advanced_casing":steel(), "core_frame":frame(), "flux_lid":lid(),
              "flux_vent":vent(), "containment_glass":glass(), "flux_glass_edge":glass(True),
              "field_winding":winding(False), "torch_insulator":winding(True)}
    images.update((name,socket(name)) for name in SYMBOLS)
    for name,accent in (("ion",CYAN),("plasma",VIOLET)):
        strip = Image.new("RGBA",(16,64))
        for index in range(4):
            strip.paste(conductor(accent,index),(0,16*index))
        images["flux_lit_" + name] = strip
    return images


def quality(name, image):
    colors = image.getcolors()
    assert colors is not None and len(colors) <= 12, (name,colors)
    metal = {ImageColor.getrgb(c) for c in METAL}
    weight = sat = value = 0
    for n, (r,g,b,a) in colors:
        if (r,g,b) in metal:
            _,s,v = rgb_to_hsv(r/255,g/255,b/255)
            weight += n
            sat += n*s
            value += n*v
    assert not weight or sat/weight <= 0.1, name
    if name == "containment_glass":
        assert image.getchannel("A").histogram()[0] >= 245
    if name == "advanced_casing":
        assert value/weight > 0.78
    if image.height > 16:
        assert image.height == 64
        assert len({image.crop((0,y,16,y+16)).tobytes() for y in (0,16,32,48)}) == 4
    return len(colors), sat/weight if weight else None, value/weight if weight else None


def json_asset(path, data):
    return ASSETS / path, (json.dumps(data,indent=2)+"\n").encode()


def state(name):
    return json_asset(f"blockstates/{name}.json",
                      {"variants":{"":{"model":NS+"block/"+name}}})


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


def components():
    yield from assembly_tool()
    for name,image in textures().items():
        quality(name,image)
        out = io.BytesIO()
        image.save(out,format="PNG")
        path = f"textures/block/{name}.png"
        yield ASSETS / path,out.getvalue()
        if image.height > 16:
            yield json_asset(path+".mcmeta", {"animation":{"frametime":5,"interpolate":True}})
    for name in MATERIAL.values():
        yield state(name)
        block = NS + "block/"
        if name == "containment_glass":
            data = {"parent":"minecraft:block/cube_all","render_type":"minecraft:cutout",
                    "textures":{"all":block+"flux_glass_edge"}}
        elif name == "flux_port":
            data = {"parent":"minecraft:block/cube_all","textures":{"all":block+name}}
        else:
            top = "core_frame" if name == "core_frame" else "flux_lid"
            data = {"parent":"minecraft:block/cube_column","textures":{"side":block+name,"end":block+top}}
        yield json_asset(f"models/block/{name}.json",data)
        yield json_asset(f"models/item/{name}.json",{"parent":block+name})


def miniature(name):
    """Simplified silhouette in one cell. Do not bake a 500-block item for JEI."""
    item = Machine(name,(1,1,1))
    c = item.add(0,0,0,NS+name)
    if name == "electromagnetic_separator":
        c.box((1,2,1,15,4,15),FRAME)
        c.box((0,4,0,16,5,16),WHITE)
        c.box((1,5,1,15,6,15),ION)
        c.box((6,6,6,10,10,10),ION)
        for x in (1,11):
            for z in (1,11):
                c.box((x,6,z,x+4,10,z+4),COPPER)
        c.box((6,5,15,10,8,16),FRAME,south=ION)
        c.box((1,10,1,15,11,15),ION)
        c.box((0,11,0,16,12,16),WHITE)
        c.box((1,12,1,15,13,15),LID)
        c.box((6,13,6,10,14,10),FRAME)
    else:
        c.box((3,0,3,13,1,13),FRAME)
        c.box((3,1,3,13,3,13),WHITE)
        c.box((4,3,4,12,4,12),PLASMA)
        for bottom,top in [(4,7),(9,12)]:
            c.box((7,bottom,7,9,top,9),PLASMA)
            for x in (4,10):
                for z in (4,10):
                    c.box((x,bottom,z,x+2,top,z+2),FRAME)
        c.box((4,7,4,12,9,12),CERAMIC)
        c.box((4,12,4,12,13,12),PLASMA)
        c.box((4,13,4,12,14,12),WHITE)
        c.box((5,14,5,11,15,11),FRAME)
        c.box((7,15,7,9,16,9),LID)
    data = model(item,"item")
    assert len(data["parts"]) == 1 and len(data["parts"][0]["faces"]) <= 200
    return data


def inventory(name):
    yield state(name)
    data = miniature(name)
    data["display"] = {
        "gui":{"rotation":[30,315,0],"scale":[0.82]*3},
        "ground":{"translation":[0,3,0],"scale":[0.55]*3},
        "fixed":{"rotation":[0,180,0],"scale":[0.8]*3},
        "thirdperson_righthand":{"rotation":[75,45,0],"translation":[0,2.5,0],"scale":[0.45]*3},
        "firstperson_righthand":{"rotation":[0,135,0],"scale":[0.55]*3},
        "firstperson_lefthand":{"rotation":[0,225,0],"scale":[0.55]*3}}
    yield mesh_asset("item",name,data)
