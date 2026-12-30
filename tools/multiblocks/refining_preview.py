"""Offline NBT previews (Pillow, nbtlib). Errors exit nonzero.
python -B tools/multiblocks/refining_preview.py --output build/structure-review
"""
import argparse
from functools import lru_cache
from pathlib import Path

import nbtlib
from PIL import Image, ImageDraw, ImageEnhance, ImageFont

import refining_connected as connected

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources"
TEXTURES = ROOT / "assets/crust_to_cosmos/textures/block"
STRUCTURES = ROOT / "data/crust_to_cosmos/structure/multiblocks"
MACHINES = {
    "electromagnetic_separator": ("电磁分离阵列", "#68e7e0"),
    "plasma_refining_tower": ("等离子精炼塔", "#ff9dcc"),
}
ROLES = {
    "PORT_INPUT_ITEM": "flux_feed", "PORT_OUTPUT_ITEM": "flux_eject",
    "PORT_ENERGY_HV": "flux_power", "PORT_INPUT_FLUID": "flux_fluid",
    "REDSTONE_SWITCH": "flux_switch", "COMPARATOR_GAUGE": "flux_gauge",
}
LIGHT = {"field_winding": "flux_lit_ion", "torch_insulator": "flux_lit_plasma"}
GLASS = "containment_glass"
# Orthographic screen vectors of +X, +Y and +Z. Integer axes keep edges aligned.
ISO = (180, 104, 208, 180, 104)
FRONT = (200, 10, 202, 40, 50)
# Axis-aligned projections collapse the other two faces to zero area.
VIEWS = {
    "south": ("正视", (200, 0, 200, 0, 0)),
    "east": ("右视", (0, 0, 200, 200, 0)),
    "top": ("俯视", (200, 0, 0, 0, 200)),
}
# Visible normal, texture up and texture right in cube_all / cube_column UV.
FACES = ((0, 0, 1), (1, 0, 0), (0, 1, 0))


UV = (
    ((0, 1, 0), (1, 0, 0)),
    ((0, 1, 0), (0, 0, -1)),
    ((0, 0, -1), (1, 0, 0)),
)


def offset(pos, delta):
    return tuple(a+b for a, b in zip(pos, delta))


def connection_mask(pos, face, visible):
    """Only exposed faces participate, including at diagonal corners."""
    name = visible.get(pos)
    if name is None:
        return 0
    up, right = UV[face]
    directions = (up, right, tuple(-v for v in up), tuple(-v for v in right))
    mask = 0
    for i, direction in enumerate(directions):
        if visible.get(offset(pos, direction)) == name:
            mask |= 1 << i
    for i, direction in enumerate(directions):
        j = (i+1) % 4
        if mask & (1 << i) and mask & (1 << j):
            if visible.get(offset(offset(pos, direction), directions[j])) == name:
                mask |= 16 << i
    return mask


def read_cells(machine):
    data = nbtlib.load(STRUCTURES / (machine + ".nbt"))
    palette = [str(state["Name"]).split(":")[1] for state in data["palette"]]
    cells = {}
    for block in data["blocks"]:
        pos = tuple(map(int, block["pos"]))
        material = palette[block["state"]]
        if material != "air":
            cells[pos] = (material, str(block.get("ctc_role", "")))
    return tuple(map(int, data["size"])), cells


def texture_name(material, role, center, face):
    if face == 2:
        if role == "PORT_ENERGY_HV":
            return "flux_power"
        if material in ("core_frame", "advanced_casing", GLASS):
            return material
        return material + "_top" if material in LIGHT else "flux_lid"
    if role == "BAY":
        return "flux_bay"
    if center and material in LIGHT:
        return LIGHT[material]
    return ROLES.get(role, material)


@lru_cache(maxsize=192)
def face_image(name, face, axes, mask=0):
    if mask:
        tile = connected.tile(name, mask)
    else:
        with Image.open(TEXTURES / (name + ".png")) as source:
            tile = source.crop((0, 0, source.width, source.width)).convert("RGBA")
    size = tile.width
    wx, hx, hy, wz, hz = axes
    # Origin of the face, U and V basis vectors and light multiplier.
    (x, y), (a, c), (b, d), shade = (
        ((-wz, hz-hy), (wx, hx), (0, hy), .88),
        ((wx-wz, hx+hz-hy), (wz, -hz), (0, hy), .72),
        ((0, -hy), (wx, hx), (-wz, hz), 1.),
    )[face]
    tile = ImageEnhance.Brightness(tile).enhance(shade)
    u, v = min(a, 0)+min(b, 0), min(c, 0)+min(d, 0)
    bounds = (abs(a)+abs(b), abs(c)+abs(d))
    inv = size / (a*d-b*c)
    transform = (d, -b, d*u-b*v, -c, a, a*v-c*u)
    return (x+u, y+v), tile.transform(bounds, Image.Transform.AFFINE, tuple(inv*t for t in transform),
                                      resample=Image.Resampling.NEAREST)


def project(size, cells, axes=ISO):
    sx, sy, sz = size
    wx, hx, hy, wz, hz = axes
    canvas = Image.new("RGBA", (sx*wx+sz*wz, sy*hy+sx*hx+sz*hz))
    areas = (wx*hy, wz*hy, wx*hz+wz*hx)
    faces = {}
    plain = [{} for _ in FACES]
    for pos, (material, role) in cells.items():
        x, y, z = pos
        dx, dz = abs(x - sx//2), abs(z - sz//2)
        lit = (material == "field_winding" and ((dx == 3 and dz == 4) or (dx == 1 and dz == 1) or (dx == 4 and dz == 0))
               or material == "torch_insulator" and ((dx == dz == 0 and 5 <= y <= 8)
                  or (max(dx, dz) == 1 and min(dx, dz) == 0 and y in (4, 9))))
        faces[pos] = {}
        for face, normal in enumerate(FACES):
            if not areas[face]:
                continue
            neighbor = cells.get(offset(pos, normal))
            if neighbor and (neighbor[0] != GLASS or material == GLASS):
                continue
            name = texture_name(material, role, lit, face)
            faces[pos][face] = name
            if name in connected.NAMES and not lit:
                # Keep the individual icon, share the same frame as ordinary casing.
                plain[face][pos] = "advanced_casing" if name in connected.PANELS else name

    # On rays towards the viewer the sum increases at every cell boundary.
    for pos in sorted(cells, key=sum):
        x, y, z = pos
        for face, name in faces[pos].items():
            mask = connection_mask(pos, face, plain[face])
            (u, v), tile = face_image(name, face, axes, mask)
            canvas.alpha_composite(tile, ((sz-z)*wz+x*wx+u, (sy-y)*hy+x*hx+z*hz+v))
    cropped = canvas.crop(canvas.getbbox())
    return cropped.resize((cropped.width//2, cropped.height//2), Image.Resampling.LANCZOS)


def sheet(panels, caption):
    width = max(img.width for _, _, img in panels) + 180
    height = max(img.height for _, _, img in panels) + 340
    page = Image.new("RGB", (width*len(panels), height), "#101923")
    draw = ImageDraw.Draw(page)
    title = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 62)
    label = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 36)
    for index, (machine, size, img) in enumerate(panels):
        name, color = MACHINES[machine]
        mid = index*width + width//2
        if index:
            draw.line((index*width, 65, index*width, height-150), "#314453", 3)
        draw.text((mid, 82), name, color, title, anchor="mm")
        draw.text((mid, 164), " × ".join(map(str, size)) + "   ·   宽 × 高 × 深",
                  "#b0c3d2", label, anchor="mm")
        page.paste(img, (mid-img.width//2, height-145-img.height), img)
    draw.text((page.width//2, height-68), caption, "#b0c3d2", label, anchor="mm")
    return page


def render(output):
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    face_image.cache_clear()
    panels, fronts = [], []
    views = {key: [] for key in VIEWS}
    for machine in MACHINES:
        size, cells = read_cells(machine)
        print(machine, size, len(cells), "blocks")
        for x in (size[0]//2-1, size[0]//2+1):
            for z in (0, size[2]-1):
                assert cells[x, 1, z][0] == "advanced_casing"
                cells[x, 1, z] = ("advanced_casing", "BAY")
        panel = (machine, size, project(size, cells))
        panels.append(panel)
        fronts.append((machine, size, project(size, cells, FRONT)))
        for key, (_, axes) in VIEWS.items():
            views[key].append((machine, size, project(size, cells, axes)))
        sheet([panel], "离线等距预览   /   正面与右侧").save(output / (machine + ".png"))
        if machine == "electromagnetic_separator":
            for offset, module in ((-1, "parallel_module"), (1, "efficiency_module")):
                pos = (size[0]//2+offset, 1, size[2]-1)
                if cells[pos][0] != "advanced_casing":
                    raise ValueError(f"Expected advanced casing at {pos}")
                cells[pos] = (module, "")
            sheet([(machine, size, project(size, cells))],
                  "模块示例   /   正面第二层　左侧并行模块　右侧节能模块").save(output / "modules.png")
    for key, (label, _) in VIEWS.items():
        sheet(views[key], f"同一比例   /   {label}   /   离线方块预览").save(output / (key + ".png"))
    sheet(fronts, "同一比例   /   正面斜视   /   离线方块预览").save(output / "front.png")
    sheet(panels, "同一比例   /   正面与右侧   /   离线等距预览").save(output / "comparison.png")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    render(parser.parse_args().output)
