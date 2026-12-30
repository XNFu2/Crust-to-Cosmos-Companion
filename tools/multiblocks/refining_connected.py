"""Connected refining surfaces. Run with a vanilla client JAR to audit and preview in build/connected-art."""
from functools import lru_cache
from pathlib import Path
from PIL import Image

if __package__:
    from .refining_assets import METAL, SIGNS, panel, lid, bay
else:
    from refining_assets import METAL, SIGNS, panel, lid, bay

PANELS = (*SIGNS, "flux_lid", "flux_bay")
NAMES = ("advanced_casing", "core_frame", "containment_glass",
         "field_winding", "field_winding_top", "torch_insulator", "torch_insulator_top", *PANELS)

# Shadowed steel through brushed warm titanium.
STEEL = ("#282a2c", "#43464a", "#676b70", "#898f93", "#abb1b6",
         "#c4c9cb", "#d5d9d9", "#f5f4eb")
COPPER = ("#793e34", "#b85e3a", "#f49850", "#ffdb8f")
IVORY = ("#765047", "#bc8651", "#eed295", "#fff4d3")
ICE = ("#81becf", "#b6e6ed", "#e3faff")
CLEAR = (0, 0, 0, 0)


def _valid(mask):
    return 0 <= mask <= 255 and all(not mask & bit or mask & pair == pair
                                    for bit, pair in ((16, 3), (32, 6), (64, 12), (128, 9)))


def _surface(name, mask, x, y):
    # Distance to exposed sides or to the nearest absent diagonal in a reentrant corner.
    edges = (y, 15-x, 15-y, x)
    d, side = min([(v, i) for i, v in enumerate(edges) if not mask & (1 << i)] +
                  [(max(v, edges[(i+1)%4]), i if v > edges[(i+1)%4] else (i+1)%4)
                   for i, v in enumerate(edges) if not mask & (16 << i)] + [(16, 0)])
    lit = side in (0, 3)
    u, v = min(x, 15-x), min(y, 15-y)
    corner = not mask & ((8 if x < 8 else 2) | (1 if y < 8 else 4))
    if name == "containment_glass":
        if d < 3:
            if corner and u == v == 1:
                return STEEL[2]
            return (STEEL[1], STEEL[5 if lit else 3], ICE[int(lit)])[d]
        # Two asymmetric glints on the entire window, never a diagonal on every tile.
        if mask & 9 == 0:
            if x + y in (15, 16) and 5 <= x <= 11:
                return ICE[2 if 6 <= x <= 9 and x + y == 15 else 1]
            if x + y == 20 and 8 <= x <= 10 or x + y == 11 and 5 <= x <= 6:
                return ICE[0]
        if mask & 6 == 0:
            if x + y == 16 and 5 <= x <= 10:
                return ICE[1 if x < 9 else 0]
            if x + y == 12 and 5 <= x <= 6:
                return ICE[2]
        return CLEAR

    if name in NAMES[:2]:
        # Flush joinery on the graphite rail. The web runs through junctions.
        if name == "core_frame":
            if d == 0:
                return STEEL[0]
            if d == 1:
                return STEEL[4 if lit else 2]
            if d == 2:
                return STEEL[2 if lit else 1]
            if d == 3:
                return STEEL[0]
            t = x if mask & 5 and not mask & 10 else y
            if t == 5:
                return STEEL[2]
            return STEEL[0 if t in (9, 10) else 1]
        # Broad porcelain armour with captive bolts at panel ends only.
        if corner and 2 <= u <= 3 and 2 <= v <= 3:
            return STEEL[2 if u == 2 or v == 2 else 4]
        if d < 2:
            return STEEL[(2, 7 if lit else 4)[d]]
        brushed = (y == 4 and 3 <= x <= 8) or (y == 11 and 9 <= x <= 12)
        return STEEL[5 if brushed else 6]

    if d < 2:
        return STEEL[(0, 5 if lit else 2)[d]]
    ceramic = name.startswith("torch")
    accent = IVORY if ceramic else COPPER
    if name.endswith("_top"):
        # Two nested turns follow the perimeter of the assembled cap.
        if d < 7:
            return accent[(3 if lit else 1, 2, 0, 2, 1)[d-2]]
        return STEEL[1 if d == 7 else 3]
    phase = (y-2) % 4
    if ceramic:
        if d <= 3:
            return accent[3 if lit else 0]
        return accent[(1, 2, 2, 0)[phase]]
    if phase == 0 and 4 <= x <= 6:
        return accent[3]
    return accent[(2, 2 if 5 <= x <= 7 else 1, 1, 0)[phase]]


@lru_cache(maxsize=len(PANELS))
def _instrument(name):
    # Bake the functional glyph into each tile. No extra world geometry or draw layer.
    face = (bay(overlay=True) if name == "flux_bay" else lid(overlay=True) if name == "flux_lid"
            else panel(name, overlay=True))
    # Reuse the housing palette while preserving the four original signal colours.
    tones = {(*bytes.fromhex(colour[1:]), 255): _COLORS[steel] for colour, steel in zip(METAL, STEEL)}
    for y in range(16):
        for x in range(16):
            pixel = face.getpixel((x, y))
            if pixel in tones:
                face.putpixel((x, y), tones[pixel])
    return face


def tile(name, mask):
    """Local N/E/S/W bits 1/2/4/8 and NE/SE/SW/NW 16/32/64/128."""
    if name not in NAMES or not _valid(mask):
        raise ValueError((name, mask))
    if name in PANELS:
        plate = tile("advanced_casing", mask)
        motif = _instrument(name)
        plate.paste(motif, mask=motif)
        return plate
    image = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), _COLORS[_surface(name, mask, x, y)])
    return image


_COLORS = {c: (*bytes.fromhex(c[1:]), 255) for c in STEEL + IVORY + COPPER + ICE}
_COLORS[CLEAR] = CLEAR


# Fusion FULL format, row-major. Bits run up, right, down, left, then
# clockwise from upper right for corners. None is the unused 48th slot.
FULL = (
    0,   2,   10,  8,   6,   12,  7,   14,
    4,   38,  110, 76,  3,   9,   11,  13,
    5,   55,  255, 205, 23,  46,  39,  78,
    1,   19,  155, 137, 139, 77,  27,  141,
    95,  15,  63,  111, 47,  79,  223, 191,
    175, None,159, 207, 31,  143, 239, 127,
)


def atlases():
    """Optional built-in pack, mounted only on clients with Fusion."""
    import io
    import json
    from mesh import ROOT
    from refining import components, BLOCK
    from refining_assets import images

    def data(value):
        return (json.dumps(value, indent=2) + "\n").encode()

    assert set(FULL) == {m for m in range(256) if _valid(m)} | {None}
    pack = ROOT / "resourcepacks/ctc_connected"
    assets = pack / "assets/crust_to_cosmos"
    yield pack / "pack.mcmeta", data({"pack": {"pack_format": 34, "description": "Crust to Cosmos · Connected machinery"}})
    base = dict(images())
    for name in NAMES:
        atlas = Image.new("RGBA", (128, 96))
        for i, mask in enumerate(FULL):
            face = tile(name, mask) if mask else base[name]
            atlas.paste(face, (i % 8 * 16, i // 8 * 16))
        out = io.BytesIO()
        atlas.save(out, format="PNG")
        path = assets / "textures/block/connected" / (name + ".png")
        yield path, out.getvalue()
        meta = {"type": "fusion:connecting", "layout": "full"}
        if name == "containment_glass":
            meta["render_type"] = "cutout"
        yield path.with_suffix(".png.mcmeta"), data({"fusion": meta})
    # Keep the original face selection (especially the controller lid and top power port).
    # Only replace cube textures with full atlases. Animated cores keep their own model.
    for path, raw in components():
        if path.parent.name != "block":
            continue
        model = json.loads(raw)
        if model.get("parent") not in ("minecraft:block/cube_all", "minecraft:block/cube_column"):
            continue
        sprites = {face: ref.removeprefix(BLOCK) for face, ref in model["textures"].items()}
        if not set(sprites.values()) <= set(NAMES):
            continue
        yield assets / "models/block" / path.name, data({
            "loader": "fusion:model", "type": "fusion:connecting", "parent": model["parent"],
            "textures": {face: BLOCK + "connected/" + name for face, name in sprites.items()},
            "connections": {"type": "crust_to_cosmos:machine_panel"}
        })


def preview(client):
    from zipfile import ZipFile
    from refining_pixel_review import previews
    from refining_assets import images
    base = dict(images())
    output = Path(__file__).resolve().parents[2] / "build/connected-art"
    output.mkdir(parents=True, exist_ok=True)
    masks = [m for m in range(256) if _valid(m)]
    assert len(masks) == 47
    assert all(min(_COLORS[c][:3]) >= .9*max(_COLORS[c][:3]) for c in STEEL)
    offsets = ((0,-1), (1,0), (0,1), (-1,0), (1,-1), (1,1), (-1,1), (-1,-1))
    sheet = Image.new("RGB", (7*82, 2*82*((len(NAMES)+6)//7)), "#777777")
    with ZipFile(client) as jar:
        previews({n: base[n] for n in NAMES}, jar, output)
        import io
        blocks = [Image.open(io.BytesIO(jar.read("assets/minecraft/textures/block/"+n+".png")))
                  for n in ("iron_block", "lodestone_side", "blast_furnace_front", "crafter_north", "copper_block")]
        for i, name in enumerate(NAMES):
            tiles = {m: tile(name, m) if m else base[name] for m in masks}
            colors = max(len(t.getcolors()) for t in tiles.values())
            assert colors <= 12 and len({t.tobytes() for t in tiles.values()}) == 47
            assert all(t.mode == "RGBA" and t.size == (16, 16) for t in tiles.values())
            if name == "containment_glass":
                assert tiles[255].getbbox() is None
            assert all(t.getextrema()[3] == (255,255) for t in tiles.values() if name != "containment_glass")
            print(name, len(tiles), colors, "colors", len({t.tobytes() for t in tiles.values()}), "unique")
            for row in range(2):
                cells = {(x,y) for x in range(1,4) for y in range(1,4)}
                if row:
                    cells -= {(1,1), (3,3)}
                for x in range(5):
                    for y in range(5):
                        pos = (82*(i%7)+16*x, 82*(2*(i//7)+row)+16*y)
                        if (x,y) not in cells:
                            sheet.paste(blocks[(x+y)%5], pos)
                            continue
                        m = sum(1<<j for j,(a,b) in enumerate(offsets)
                                if {(x+a,y+b),(x+a,y),(x,y+b)} <= cells)
                        sheet.paste(tiles[m], pos, tiles[m])
    sheet.resize((sheet.width*3, sheet.height*3), 0).save(output/"connected.png")


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("client", type=Path)
    preview(parser.parse_args().client)
