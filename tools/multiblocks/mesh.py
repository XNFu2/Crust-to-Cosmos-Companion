"""Block-aligned IE multiblock compiler. All dimensions and texture offsets are in pixels.

Each case owns its quads BEFORE culling. Static boxes cannot ever project outside
their block. Moving parts use machine-local pixels and get a separate draw list.
"""
from collections import defaultdict
from dataclasses import dataclass, field
from itertools import product
from pathlib import Path
import gzip
import io
import json

import nbtlib as nbt
import numpy as np

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources"
FULL = (0, 0, 0, 16, 16, 16)
# normal axis, sign, horizontal texture axis/sign, vertical texture axis/sign
FACES = {"south": (2, 1, 0, 1, 1, -1), "north": (2, -1, 0, -1, 1, -1),
         "east": (0, 1, 2, -1, 1, -1), "west": (0, -1, 2, 1, 1, -1),
         "up": (1, 1, 0, 1, 2, 1), "down": (1, -1, 0, 1, 2, -1)}
PROPERTIES = {
    "fluid_pipe": {"waterlogged": "false"},
    "steel_scaffolding_standard": {"waterlogged": "false"},
    "blueprint_shelf": {"facing": "south"},
    "slab_sheetmetal_steel": {"type": "bottom", "waterlogged": "false"},
    "minecraft:piston": {"extended": "false", "facing": "down"}
}


@dataclass(frozen=True)
class Tile:
    path: str
    u: int = 0
    v: int = 0
    # Additional horizontal strips, each defined by its first row and source tile.
    # One model pixel always samples one logical texel, including at material joins.
    strips: tuple = ()

    def at(self, u, v):
        # A window jamb may start midway through a strip, or below a join.
        start, src = 0, self
        rest = []
        for row, tile in self.strips:
            if row <= v:
                start, src = row, tile
            else:
                rest.append((row-v, tile.at(u, 0)))
        return Tile(src.path, src.u + u, src.v + v-start, tuple(rest))

    def below(self, row, tile):
        assert not tile.strips and (not self.strips or self.strips[-1][0] < row)
        return Tile(self.path, self.u, self.v, self.strips + ((row, tile),))

    def regions(self, mask):
        for a, b, c, d in rectangles(mask):
            start, src = 0, self
            for row, tile in self.strips:
                if row >= d:
                    break
                if b < row:
                    yield a, b, c, row, src, b-start
                    b = row
                start, src = row, tile
            yield a, b, c, d, src, b-start


@dataclass
class Box:
    bounds: tuple
    tile: Tile
    sides: dict = field(default_factory=dict)

    def __post_init__(self):
        assert all(0 < b - a <= 16 for a, b in zip(self.bounds, self.bounds[3:])), self.bounds
        assert self.sides.keys() <= FACES.keys(), self.sides


@dataclass
class Cell:
    material: str
    boxes: list = field(default_factory=list)
    role: str = ""
    facing: str = "south"

    def box(self, bounds, tile, **sides):
        assert min(bounds) >= 0 and max(bounds) <= 16, bounds
        self.boxes.append(Box(bounds, tile, sides))
        return self

    def case(self, tile, **sides):
        return self.box(FULL, tile, **sides)

    def skin(self, direction, tile):
        """Cover a complete block face, including a lid assembled from several boxes."""
        if len(self.boxes) == 1 and self.boxes[0].bounds == FULL:
            self.boxes[0].sides[direction] = tile
            return self
        axis, sign, u, du, v, dv = FACES[direction]
        area = 0
        for box in self.boxes:
            b = box.bounds
            if b[axis + (3 if sign > 0 else 0)] != (16 if sign > 0 else 0):
                continue
            box.sides[direction] = tile.at(b[u] if du > 0 else 16-b[u+3],
                                           b[v] if dv > 0 else 16-b[v+3])
            area += (b[u+3]-b[u]) * (b[v+3]-b[v])
        assert area == 256, (self.material, direction, area)
        return self

    def port(self, role, direction, tile):
        assert not self.role and len(self.boxes) == 1 and self.boxes[0].bounds == FULL
        self.role, self.facing = role, direction
        return self.skin(direction, tile)


def rectangles(mask):
    """Partition visible pixels into rectangles. Hidden joints emit no quads."""
    if mask.all():
        yield 0, 0, *mask.shape
        return
    while mask.any():
        u, v = map(int, np.unravel_index(mask.argmax(), mask.shape))
        end = u + 1
        while end < mask.shape[0] and mask[end, v]:
            end += 1
        bottom = v + 1
        while bottom < mask.shape[1] and mask[u:end, bottom].all():
            bottom += 1
        mask[u:end, v:bottom] = False
        yield u, v, end, bottom


def shifted(bounds, offset):
    return tuple(a + b for a, b in zip(bounds, offset * 2))


def slices(bounds):
    return tuple(slice(a, b) for a, b in zip(bounds, bounds[3:]))


def volume(size, boxes):
    # One-pixel air border on all six sides simplifies neighbour queries.
    grid = np.zeros(tuple(n * 16 + 2 for n in size), dtype=np.uint8)
    for pos, box in boxes:
        limits = shifted(box.bounds, tuple(k * 16 + 1 for k in pos))
        assert all(0 < a <= n * 16 + 1 for a, n in zip(limits, size * 2)), limits
        target = grid[slices(limits)]
        assert not target.any(), f"Overlapping solids at {pos}, {box.bounds}"
        target[:] = 2 if box.tile.path == 'window_glass' else 1
    return grid


def quads(grid, pos, box):
    """Emit local face rectangles. Clipping moves the UV origin by the same number of pixels."""
    offset = tuple(k * 16 + 1 for k in pos)
    bounds = box.bounds
    for direction, (axis, sign, u, du, v, dv) in FACES.items():
        tile = box.sides.get(direction, box.tile)
        depth = bounds[axis + (3 if sign > 0 else 0)]
        plane = list(slices(shifted(bounds, offset)))
        plane[axis] = depth + offset[axis] - (sign < 0)
        adjacent = grid[tuple(plane)]
        if u > v:
            adjacent = adjacent.T
        # A pane only hides another pane. The metal jamb must remain visible
        # behind transparent glass, even along the one-pixel sides of a frame.
        neighbour = adjacent[::du, ::dv]
        mask = neighbour == 0 if tile.path == 'window_glass' else neighbour != 1
        for a, b, c, d, src, row in tile.regions(mask):
            face = list(bounds)
            face[axis] = face[axis + 3] = depth
            for i, delta, start, stop in [(u, du, a, c), (v, dv, b, d)]:
                if delta > 0:
                    face[i], face[i + 3] = bounds[i] + start, bounds[i] + stop
                else:
                    face[i], face[i + 3] = bounds[i + 3] - stop, bounds[i + 3] - start
            yield [direction, *face, src.path, src.u + a, src.v + row]


def validate_atlas_region(face):
    """Reject opaque but semantically wrong samples on IE's shared atlases."""
    side, *bounds, path, x, y = face
    _, _, u, _, v, _ = FACES[side]
    w = bounds[u+3]-bounds[u]
    h = bounds[v+3]-bounds[v]
    if path == "multiblocks/multiblock_base":
        # Flush steel skins must not pick up the second frame inside IE's hatches.
        assert not (x < 96 and x+w > 80 and y+h > 96), face
        for left, right in ((5, 74), (85, 122)):
            if x <= right and x+w > left and y <= 90 and y+h > 53:
                assert x > left and x+w <= right and y > 53 and y+h <= 90, face
        # The recessed crusher end cap is not a general-purpose wall material.
        assert not (x < 112 and x+w > 96 and y < 112 and y+h > 96), face
        # Below the deck, each 8 px row is a different side of the girder.
        if x < 80 and y+h > 96:
            assert x+w <= 80 and y+h <= 104, face
    elif path == "multiblocks/multiblock_components":
        if x+w > 96 and y < 32:
            assert (x,y,w,h) in ((99,0,16,16),(99,16,16,16)), face
        if x==48 and y in (16,32):
            assert (w,h) == (16,16), face
    elif path == "multiblocks/arc_furnace":
        assert not (x < 120 and x+w > 104 and y+h > 48), face  # narrow inset upright
    elif path == "multiblocks/squeezer":
        if x == 11 and y == 0:
            assert h <= 12, face  # straight piston ends above the L-shaped foot
    elif path == "multiblocks/diesel_generator":
        assert not (x < 64 and y < 88 and y+h > 40), face  # inset flywheel cover
        # No cut-off winding from the 22 × 16 motor jacket.
        assert not (16 <= x < 38 and y == 24 and w == 16), face


class Machine:
    def __init__(self, name, size):
        self.name, self.size = name, size
        self.cells = {}
        self.moving = defaultdict(list)
        self.preview = []
        self.instruments = []

    def add(self, x, y, z, material):
        p = x, y, z
        assert p not in self.cells and all(0 <= k < n for k, n in zip(p, self.size)), p
        cell = self.cells[p] = Cell(material)
        return cell

    def layers(self, levels, materials):
        """Each layer is written back to front, left to right as viewed from +Z."""
        for y, level in enumerate(levels):
            for z, row in enumerate(level.split()):
                assert len(row) == self.size[0]
                for x, key in enumerate(row):
                    if key != ".":
                        self.add(x, y, z, materials[key])

    def motion(self, name, bounds, tile, *, preview=True, **sides):
        if preview and name not in self.preview:
            self.preview.append(name)
        self.moving[name].append(Box(bounds, tile, sides))

    def panel(self, origin, side, width, height, tile):
        """Wrap a native multi-block atlas region across adjacent full cases at 1:1."""
        _, _, u, du, v, dv = FACES[side]
        for i, j in product(range(width), range(height)):
            p = list(origin)
            p[u] += i * du
            p[v] += j * dv
            self.cells[tuple(p)].skin(side, tile.at(16 * i, 16 * j))

    def instrument(self, p, face, tile, rail):
        """IE combines a 24 px cabinet and an 8 px girder in two full blocks."""
        x, y, z = p
        below = (x, y-1, z)
        self.cells[p].skin(face, tile)
        self.cells[below].skin(face, tile.at(0, 16).below(8, rail))
        self.instruments.append((p, below, face, tile, rail))

    def nbt(self):
        palette, blocks = {}, []
        for p, cell in self.cells.items():
            key = cell.material
            if key not in palette:
                entry = nbt.Compound(Name=nbt.String(key if ":" in key else "immersiveengineering:" + key))
                if key in PROPERTIES:
                    entry["Properties"] = nbt.Compound({k: nbt.String(v) for k, v in PROPERTIES[key].items()})
                palette[key] = entry
            block = nbt.Compound(pos=nbt.List[nbt.Int](p), state=nbt.Int(list(palette).index(key)))
            # Extra metadata on the template entry, never in block-entity NBT.
            if cell.role:
                block["ctc_role"] = nbt.String(cell.role)
                block["ctc_face"] = nbt.String(cell.facing)
            if len(cell.boxes) != 1 or cell.boxes[0].bounds != FULL:
                block["ctc_bounds"] = nbt.IntArray([n for box in cell.boxes for n in box.bounds])
            blocks.append(block)
        f = nbt.File({"DataVersion": nbt.Int(3955), "size": nbt.List[nbt.Int](self.size),
                      "entities": nbt.List[nbt.Compound](), "blocks": nbt.List[nbt.Compound](blocks),
                      "palette": nbt.List[nbt.Compound](palette.values())})
        out = io.BytesIO()
        f.write(out)
        return gzip.compress(out.getvalue(), mtime=0)

    def geometry(self):
        boxes = [(p, b) for p, cell in self.cells.items() for b in cell.boxes]
        grid = volume(self.size, boxes)
        # The structure and the model must agree even where all faces are internal.
        occupied = grid[1:-1, 1:-1, 1:-1].reshape(*(n for s in self.size for n in (s, 16))).any(axis=(1, 3, 5))
        assert set(zip(*occupied.nonzero())) == self.cells.keys()
        parts, motions = defaultdict(list), {}
        for p, box in boxes:
            parts[p].extend(quads(grid, p, box))
        for p, cell in self.cells.items():
            if cell.role and cell.role not in ("TRIGGER_PANEL", "MODE_CHAMBER"):
                surface = [q for q in parts[p] if q[0] == cell.facing]
                assert len(surface) == 1 and sorted(b-a for a,b in zip(surface[0][1:4], surface[0][4:7])) == [0,16,16], (p, cell.role)
        # Every 24px instrument face must include its matching bottom edge,
        # and no active port may overwrite part of it.
        for upper, lower, side, tile, rail in self.instruments:
            for p, expected in ((upper, [tile]), (lower, [tile.at(0,16), rail])):
                faces = [q for q in parts[p] if q[0] == side]
                assert [q[7:] for q in faces] == [[t.path,t.u,t.v] for t in expected], (p,side,faces)
                assert sum((q[5]-q[2]) for q in faces) == 16
        for name, moving in self.moving.items():
            origin = (0, 0, 0)
            group = volume(self.size, [(origin, b) for b in moving])
            for b in moving:
                for p in product(*(range(a//16, (c-1)//16+1) for a,c in zip(b.bounds,b.bounds[3:]))):
                    assert p in self.cells, (name, p)
            motions[name] = [q for b in moving for q in quads(group, origin, b)]
        for group in (parts, motions):
            for faces in group.values():
                for face in faces:
                    validate_atlas_region(face)
        return parts, motions

    def assets(self):
        parts, motions = self.geometry()
        groups = defaultdict(list)
        for p, faces in parts.items():
            if faces:
                groups[tuple(map(tuple, faces))].append(p)
        data = {"loader": "crust_to_cosmos:multiblock_part", "machine": self.name,
                "textures": {"particle": "immersiveengineering:block/metal/sheetmetal_steel"},
                "parts": [{"cells": cells, "faces": faces} for faces, cells in groups.items()],
                "motion": motions, "preview": self.preview}
        # Keep one component per line in the generated asset.
        text = json.dumps(data, separators=(",", ":")).replace('{"cells":', '\n{"cells":')
        yield ROOT / f"assets/crust_to_cosmos/models/block/{self.name}.json", (text + "\n").encode()
        yield ROOT / f"data/crust_to_cosmos/structure/multiblocks/{self.name}.nbt", self.nbt()
