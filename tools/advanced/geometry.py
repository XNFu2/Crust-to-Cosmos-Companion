"""Independent geometry checks for check_advanced.py. Does not run or import the generator."""
from collections import Counter
import re

import numpy as np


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
    volume = np.zeros(tuple(n * 16 for n in size), dtype=np.int8)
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
        boxes = block.get("ctc_bounds", (0, 0, 0, 16, 16, 16))
        require(len(boxes) > 0 and len(boxes) % 6 == 0, f"Invalid bounds at {pos}")
        for offset in range(0, len(boxes), 6):
            abc = list(map(int, boxes[offset:offset + 6]))
            require(all(0 <= a < b <= 16 for a, b in zip(abc, abc[3:])), f"Bad box at {pos}")
            region = volume[tuple(slice(p * 16 + a, p * 16 + b) for p, a, b in zip(pos, abc, abc[3:]))]
            require(not region.any(), f"Overlapping boxes at {pos}")
            region[:] = 1
    require(Counter(cells.values()) == materials, f"Wrong bill of materials {Counter(cells.values())}")
    require(roles == {k: v[:2] for k, v in ports.items()}, f"Misplaced or missing control/port {roles}")
    return cells, volume


# Per direction: normal axis, outward sign, U and V axes.
AXES = {"up": (1, 1, 0, 2), "down": (1, -1, 0, 2), "east": (0, 1, 2, 1),
        "west": (0, -1, 2, 1), "north": (2, -1, 0, 1), "south": (2, 1, 0, 1)}


def mesh(model, name, size, cells, light, volume=None, ports=None):
    """Every exposed pixel must occur exactly once, including recesses. Internal cells can be invisible."""
    item = volume is None
    loader = "crust_to_cosmos:advanced_item" if item else "crust_to_cosmos:advanced_part"
    require(model["loader"] == loader and model["machine"] == name and tuple(model["size"]) == size,
            f"Bad model header for {name} {loader}")
    require(model["textures"]["particle"] == "crust_to_cosmos:block/advanced_casing"
            and not model.get("motion") and not model.get("preview"), f"Unexpected legacy mesh at {name}")
    if item:
        require(model["display"]["gui"], f"No item GUI transform for {name}")
    else:
        # A change from solid to air along an axis is -1, the reverse is +1.
        edges = [np.diff(volume, axis=i, prepend=np.int8(0), append=np.int8(0)) for i in range(3)]
    textures, seen, fittings_seen = set(), set(), set()
    decals = {tile: (pos, side) for pos, side, tile in (ports or {}).values()}
    for group in model["parts"]:
        positions = [tuple(p) for p in group["cells"]]
        require(positions and group["faces"], f"Empty mesh group in {name}")
        for pos in positions:
            require(pos in cells and pos not in seen, f"Unknown or duplicate model cell {pos}")
            seen.add(pos)
        for direction, x, y, z, X, Y, Z, tile, u, v in group["faces"]:
            axis, sign, s, t = AXES[direction]
            lo, hi = (x, y, z), (X, Y, Z)
            w, h = hi[s] - lo[s], hi[t] - lo[t]
            require(lo[axis] == hi[axis] and all(0 <= a <= b <= 16 for a, b in zip(lo, hi))
                    and 0 < w <= 16 - u and 0 < h <= 16 - v and min(u, v) >= 0,
                    f"Invalid face or UV in {name} at {positions[0]}")
            require(re.fullmatch(r"ctc/[a-z0-9_]+", tile), f"Unexpected texture path {tile}")
            textures.add(tile[4:])
            if item:
                continue
            for pos in positions:
                if tile[4:] in decals:
                    require(decals[tile[4:]] == (pos, direction) and w == h == 16,
                            f"Wrong port texture {tile} at {pos} facing {direction}")
                    fittings_seen.add(tile[4:])
                plane = [slice(p * 16 + a, p * 16 + b) for p, a, b in zip(pos, lo, hi)]
                plane[axis] = pos[axis] * 16 + lo[axis]
                exposed = edges[axis][tuple(plane)]
                require((exposed == -sign).all(), f"Hidden, reversed or duplicate face at {pos} {direction}")
                exposed[:] = 0
    require(light in textures, f"Missing emission texture {light}")
    if not item:
        require(fittings_seen == decals.keys(), f"Missing control/port decals {decals.keys() - fittings_seen}")
        for axis, edge in enumerate(edges):
            require(not edge.any(), f"Missing surfaces in {name} on axis {axis}")
    return textures
