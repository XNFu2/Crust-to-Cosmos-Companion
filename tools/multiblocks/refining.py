"""CTC field assemblies, Y up, origin at back left, controller at +Z.

Each row starts at the centre line (X) and each group of rows runs
towards the front (Z). Both machines reflect about X and Z before
adding the rear heat shield and service ports. A dot marks required air, including the small
working gaps for the separator's twin beams and the plasma helix.
"""
from itertools import product

from mesh import Machine, Tile
from refining_assets import json_asset

NS = "crust_to_cosmos:"
MATERIAL = dict(A="advanced_casing", F="core_frame", G="containment_glass",
                W="field_winding", T="torch_insulator", P="flux_port",
                M="electromagnetic_controller", Q="plasma_controller")

# Two long banks flank a short central pole gap. Copper returns are visible
# behind side windows, the upper tie bar carries the shared HV feed.
SEPARATOR = [
    "AAFFF. A...F. A...F. A...F. FFFF.. FF....",
    "AA..AA A...AA ....AA ....AF AAAA.. AAA...",
    "A.F.WG .WW.WG ..W.WG ..FFAF AAFW.. AAA...",
    "F.F.WG .WW.WG ..W.WG ...FAF GGGW.. ......",
    "A.F.WG .WW.WG ..W.WG ...FAF GGGW.. ......",
    "AAFGAA AA.GAA .A.GAA AA.FAA FFFA.. ......",
    "PFFFF. ...AA. ...AA. ...A.. ...... ......",
]

# Tall sight glass with a recessed ceramic injector at each end.
# Four ribs tie the base and crown together. Close the rear in blueprint().
TOWER = [
    "FAFF. AF.FF F.AFF FFFF. .FF..",
    "FAAAA AF.AA A.FFA AAFA. AAA..",
    "TTATA TF.TF A.ATA TTTF. AFA..",
    "TTGA. TTGA. GGGAA AAAF. .....",
    "TTG.. T.G.. GGGFA ..A.. .....",
    "T.G.. ..G.. GGGFA ..... .....",
    "T.G.. ..G.. GGGFA ..... .....",
    "T.G.. ..G.. GGGFA ..... .....",
    "T.G.. ..G.. GGGFA ..... .....",
    "TTG.. T.G.. GGGF. ..A.. .....",
    "TTGA. TTGA. GGGA. AAAF. .....",
    "TTT.. TFT.. TTF.. ..... .....",
    "F.T.. ..T.. TTF.. ..... .....",
    "AFA.. FFA.. AAF.. ..... .....",
    "PT... TT... ..... ..... .....",
]


def fittings(mid, top, controller):
    edge = 2 * mid
    return {
        (mid, 2, edge): (controller, "TRIGGER_PANEL", "south"),
        (mid-1, 2, edge): ("A", "REDSTONE_SWITCH", "south"),
        (mid+1, 2, edge): ("A", "COMPARATOR_GAUGE", "south"),
        (0, 1, mid+1): ("P", "PORT_INPUT_ITEM", "west"),
        (0, 1, mid-1): ("P", "PORT_INPUT_FLUID", "west"),
        (edge, 1, mid+1): ("P", "PORT_OUTPUT_ITEM", "east"),
        (mid, top, mid): ("P", "PORT_ENERGY_HV", "up"),
    }


def blueprint(sections):
    mid = len(sections[0].split()) - 1
    ports = fittings(mid, len(sections)-1, "M" if sections is SEPARATOR else "Q")
    cells = {}
    for y, layer in enumerate(sections):
        rows = layer.split()
        assert list(map(len, rows)) == [mid+1] * (mid+1)
        for z, x in product(range(2*mid+1), repeat=2):
            a, b = abs(x-mid), abs(z-mid)
            p = x,y,z
            key, role, face = ports.get(p, (rows[b][a], "", ""))
            if sections is TOWER and z == mid - 2:
                if 4 <= y <= 9 and a <= 2:
                    key = "T" if a == 2 else "F"
                elif y in (3, 10) and a == 0:
                    key = "F"
            if key != ".":
                cells[p] = key, role, face
    # Every floor can be placed by clicking the layer below or a neighbour
    # on that floor. Also reject disconnected islands in the foundations.
    done = {next(iter(cells))}
    while True:
        more = {p for p in cells.keys() - done
                if any(tuple(a+b for a,b in zip(p,step)) in done for step in
                       ((1,0,0),(-1,0,0),(0,0,1),(0,0,-1),(0,-1,0)))}
        if not more:
            break
        done.update(more)
    assert cells.keys() == done, cells.keys()-done
    return cells


def machine(sections, name):
    side = len(sections[0].split()) * 2 - 1
    result = Machine(name, (side, len(sections), side))
    for pos, (material, role, facing) in blueprint(sections).items():
        key = MATERIAL[material]
        cell = result.add(*pos, NS + key)
        cell.case(Tile("ctc/" + key))
        cell.role, cell.facing = role, facing
    return result


def separator():
    return machine(SEPARATOR, "electromagnetic_separator")


def tower():
    return machine(TOWER, "plasma_refining_tower")


BLOCK = NS + "block/"
PORTS = {"item_inlet": "flux_feed", "item_outlet": "flux_eject",
         "fluid_inlet": "flux_fluid", "energy_inlet": "flux_power"}
MODULES = ("parallel_module", "speed_module", "efficiency_module")
DETAILS = {
    "advanced_casing": {"switch": "flux_switch", "gauge": "flux_gauge", "bay": "flux_bay"},
    "flux_port": {"feed": "flux_feed", "eject": "flux_eject", "fluid": "flux_fluid", "power": "flux_power"},
    "field_winding": {"core": "flux_lit_ion"}, "torch_insulator": {"core": "flux_lit_plasma"}
}
VALUES = ("plain", "switch", "gauge", "feed", "eject", "fluid", "power", "core", "bay")


def cube(name, side):
    if side in ("containment_glass", "core_frame", "advanced_casing", "flux_power"):
        data = {"parent": "minecraft:block/cube_all", "textures": {"all": BLOCK + side}}
        if side == "containment_glass":
            data["render_type"] = "minecraft:cutout"
        return data
    top = name + "_top" if name in ("field_winding", "torch_insulator") else (
        "advanced_casing" if name == "advanced_casing" else "flux_lid")
    return {"parent": "minecraft:block/cube_column", "textures": {"side": BLOCK + side, "end": BLOCK + top}}


def thumbnail(name):
    """Vanilla item only. Its compact silhouette never renders in the world."""
    textures = {"particle": BLOCK + "advanced_casing"}
    elements = []

    def piece(lo, hi, texture):
        textures[texture] = BLOCK + texture
        elements.append({"from": lo, "to": hi,
                         "faces": {side: {"texture": "#" + texture}
                                   for side in ("east", "west", "up", "down", "north", "south")}})

    tall = name == "plasma_refining_tower"
    rim = "torch_insulator" if tall else "field_winding"
    beam = "flux_lit_plasma" if tall else "flux_lit_ion"
    if tall:
        piece((2, 0, 2), (14, 2, 14), "core_frame")
        piece((2, 2, 2), (14, 4, 14), "advanced_casing")
        piece((6, 2, 14), (10, 4, 15), "plasma_controller")
        for y in (4, 11):
            piece((6, y, 6), (10, y+1, 10), rim)
        piece((7, 5, 7), (9, 11, 9), beam)
        for x, z in product((3, 10), repeat=2):
            for y, top in ((4, 5), (10, 12)):
                piece((x, y, z), (x+3, top, z+3), "core_frame")
            piece((x, 5, z), (x+3, 10, z+3), "advanced_casing")
        piece((3, 12, 3), (13, 13, 13), "advanced_casing")
        piece((4, 13, 4), (12, 14, 12), rim)
        piece((5, 14, 5), (11, 15, 11), "core_frame")
        piece((7, 15, 7), (9, 16, 9), "flux_power")
    else:
        piece((1, 2, 2), (15, 4, 14), "core_frame")
        piece((1, 4, 2), (15, 5, 14), "advanced_casing")
        for x in (0, 12):
            piece((x, 5, 4), (x+4, 10, 12), rim)
            for z in (2, 12):
                piece((x, 5, z), (x+4, 10, z+2), "core_frame")
            piece((x, 10, 2), (x+4, 11, 14), "advanced_casing")
            piece((x+1, 11, 3), (x+4, 12, 13), "core_frame")
        for x in (4, 10):
            piece((x, 5, 3), (x+2, 10, 14), beam)
        piece((6, 4, 14), (10, 7, 16), "electromagnetic_controller")
        piece((4, 10, 3), (12, 11, 14), "advanced_casing")
        piece((6, 11, 6), (10, 12, 10), "flux_power")
    return {"parent": "minecraft:block/block", "textures": textures, "elements": elements,
            "display": {"gui": {"rotation": [30, 315, 0], "scale": [.78]*3}}}


def components():
    for name in (*MATERIAL.values(), *PORTS, *MODULES):
        model = BLOCK + name
        yield json_asset(f"models/item/{name}.json", {"parent": model})
        yield json_asset(f"models/block/{name}.json", cube(name, PORTS.get(name, name)))
        variants = {"": {"model": model}}
        if name in DETAILS:
            variants = {}
            for detail in VALUES:
                sprite = DETAILS[name].get(detail)
                key = name if not sprite else name + "_" + detail
                if sprite:
                    yield json_asset(f"models/block/{key}.json", cube(name, sprite))
                variants["detail=" + detail] = {"model": BLOCK + key}
        yield json_asset(f"blockstates/{name}.json", {"variants": variants})
    for name, controller in (("electromagnetic_separator", MATERIAL["M"]), ("plasma_refining_tower", MATERIAL["Q"])):
        yield json_asset(f"blockstates/{name}.json", {"variants": {"": {"model": BLOCK + name}}})
        yield json_asset(f"models/block/{name}.json", {"loader": NS + "advanced_part", "controller": controller,
                                                     "textures": {"particle": BLOCK + controller}})
        yield json_asset(f"models/item/{name}.json", thumbnail(name))
