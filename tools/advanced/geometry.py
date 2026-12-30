"""Independent geometry checks for check_advanced.py. Does not run or import the generator."""
from collections import Counter
from itertools import product
import re


def require(ok, detail):
    if not ok:
        raise ValueError(detail)


def fittings(width, height, controller):
    mid = width // 2
    return {
        "TRIGGER_PANEL": ((mid, 2, width - 1), "south", controller),
        "REDSTONE_SWITCH": ((mid - 1, 2, width - 1), "south", "flux_switch"),
        "COMPARATOR_GAUGE": ((mid + 1, 2, width - 1), "south", "flux_gauge"),
        "PORT_INPUT_ITEM": ((0, 1, mid + 1), "west", "flux_feed"),
        "PORT_INPUT_FLUID": ((0, 1, mid - 1), "west", "flux_fluid"),
        "PORT_OUTPUT_ITEM": ((width - 1, 1, mid + 1), "east", "flux_eject"),
        "PORT_ENERGY_HV": ((mid, height - 1, mid), "up", "flux_power"),
    }


def blueprint(template, size, materials, ports):
    require(tuple(template["size"]) == size and not template["entities"], "Wrong dimensions or entities")
    names = [str(entry["Name"]) for entry in template["palette"]]
    require(set(names) == materials.keys(), f"Unexpected block palette {names}")
    cells, roles = {}, {}
    for block in template["blocks"]:
        pos = tuple(map(int, block["pos"]))
        state = int(block["state"])
        require(len(pos) == 3 and all(0 <= p < n for p, n in zip(pos, size))
                and pos not in cells and 0 <= state < len(names), f"Invalid/duplicate cell {pos}")
        cells[pos] = names[state]
        if "ctc_role" in block or "ctc_face" in block:
            role = str(block["ctc_role"])
            require(role in ports and role not in roles, f"Unexpected or duplicate role {role}")
            roles[role] = (pos, str(block["ctc_face"]))
            if role.startswith("PORT_"):
                require(cells[pos] == "crust_to_cosmos:flux_port", f"Wrong port component at {pos}")
            elif role == "TRIGGER_PANEL":
                require(cells[pos] == "crust_to_cosmos:" + ports[role][2], f"Wrong controller at {pos}")
            else:
                require(cells[pos] == "crust_to_cosmos:advanced_casing", f"Wrong control component at {pos}")
        require("ctc_bounds" not in block and "ctc_boxes" not in block, f"Partial block at {pos}")
    require(Counter(cells.values()) == materials, f"Wrong bill of materials {Counter(cells.values())}")
    require(roles == {k: v[:2] for k, v in ports.items()}, f"Misplaced or missing control/port {roles}")
    for x in (size[0] // 2 - 1, size[0] // 2 + 1):
        for z in (0, size[2] - 1):
            require(cells.get((x, 1, z)) == "crust_to_cosmos:advanced_casing", f"Bad socket at {(x, 1, z)}")
    return cells


def sprites(model, name):
    textures = set()
    for tile in model["textures"].values():
        require(re.fullmatch(r"crust_to_cosmos:block/[a-z0-9_]+", tile), f"Bad sprite {tile} for {name}")
        textures.add(tile.split("/")[1])
    require(textures, f"No sprites for {name}")
    return textures


def body(model, controller):
    require(model.get("loader") == "crust_to_cosmos:advanced_part" and model.get("controller") == controller
            and set(model) == {"loader", "controller", "textures"} and model["textures"].get("particle"),
            f"Bad body header for {controller}")
    return sprites(model, controller)


def vanilla(model, name):
    require("loader" not in model, f"Unexpected loader for {name}")
    textures = sprites(model, name)
    faces = {"up", "down", "east", "west", "north", "south"}
    if "elements" not in model:
        parents = {"cube_all": {"all"}, "cube_column": {"side", "end"}, "cube_bottom_top": {"side", "top", "bottom"},
                   "orientable": {"side", "front", "top"}, "cube": faces | {"particle"}}
        parent = model.get("parent", "").removeprefix("minecraft:block/")
        require(parent in parents
                and model["parent"] == "minecraft:block/" + parent and parents[parent] <= model["textures"].keys(),
                f"Invalid cube parent or missing texture for {name}")
        return textures
    require(model["elements"] and model.get("parent", "minecraft:block/block") == "minecraft:block/block",
            f"Bad vanilla elements for {name}")
    for element in model["elements"]:
        lo, hi = element["from"], element["to"]
        require(len(lo) == len(hi) == 3 and all(0 <= a < b <= 16 for a, b in zip(lo, hi)), f"Bad bounds {name}")
        require(element["faces"] and element["faces"].keys() <= faces, f"Bad faces {name}")
        for face in element["faces"].values():
            ref = face["texture"]
            require(ref.startswith("#") and ref[1:] in model["textures"], f"Unknown texture {ref} for {name}")
            uv = face.get("uv", [0, 0, 16, 16])
            require(len(uv) == 4 and all(0 <= v <= 16 for v in uv) and uv[0] != uv[2] and uv[1] != uv[3],
                    f"Invalid UV for {name}")
    return textures


PORT_SPRITES = {"item_inlet": "flux_feed", "item_outlet": "flux_eject",
                "fluid_inlet": "flux_fluid", "energy_inlet": "flux_power"}
DETAIL_SPRITES = {
    "flux_port": {key: "flux_" + key for key in ("feed", "eject", "fluid", "power")},
    "advanced_casing": {key: "flux_" + key for key in ("bay", "switch", "gauge")},
    "field_winding": {"core": "flux_lit_ion"},
    "torch_insulator": {"core": "flux_lit_plasma"},
}


def component_models(state, name):
    """Enumerate legal component states. Omitted selector properties act as wildcards."""
    properties = {"facing": ("north", "east", "south", "west"),
                  "detail": ("plain", "switch", "gauge", "feed", "eject", "fluid", "power", "core", "bay"),
                  "assembly": ("none", "separator", "tower")}
    choices = []
    for selector, variant in state["variants"].items():
        fields = selector.split(",") if selector else []
        filters = dict(field.split("=") for field in fields)
        require(len(filters) == len(fields) and all(v in properties.get(k, ()) for k, v in filters.items()),
                f"Invalid selector {name} {selector}")
        require(re.fullmatch(r"crust_to_cosmos:block/[a-z0-9_]+", variant["model"])
                and all(variant.get(axis, 0) in (0, 90, 180, 270) for axis in ("x", "y")),
                f"Bad variant for {name} {selector}")
        choices.append((filters, variant["model"]))
    expected = {}
    for values in product(*properties.values()):
        current = dict(zip(properties, values))
        matches = [model for filters, model in choices if filters.items() <= current.items()]
        require(len(matches) == 1, f"Missing or ambiguous variant for {name} {current}")
        if current["detail"] == "plain" and current["assembly"] == "none":
            require(matches[0] == "crust_to_cosmos:block/" + name, f"Wrong loose component model for {name}")
        ref = matches[0].split("/")[1]
        sprite = DETAIL_SPRITES.get(name, {}).get(current["detail"], PORT_SPRITES.get(name, name))
        require(expected.setdefault(ref, sprite) == sprite, f"Conflicting detail sprites for {ref}")
    return expected


def check_cube(model, name, sprite):
    textures = vanilla(model, name)
    require("elements" not in model and model["textures"].get("all", model["textures"].get("side"))
            == "crust_to_cosmos:block/" + sprite, f"Wrong component sprite for {name}")
    if name == "containment_glass":
        require(model.get("render_type") == "minecraft:cutout", "Missing glass cutout layer")
    return textures
