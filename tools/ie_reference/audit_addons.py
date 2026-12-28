"""Produce local IE expansion contact sheets. Python with Pillow, nbtlib and numpy."""
import argparse
import gzip
import io
import json
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

import nbtlib
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ADDONS = {"IG": "ImmersiveGeology-", "IP": "ImmersivePetroleum-",
          "IT": "MCT-ImmersiveTechnology-", "IM": "immersive_mechanical-"}
ALIASES = {"large_battery_demo": "large_battery", "flywheel_endpoint": "endpoint"}
TEX = {"ballmill": "base", "centrifuge": "centrifuge_base", "pumpjack": "pumpjack_base",
       "distillationtower": "distillation_tower", "radiator_horizontal": "radiator",
       "bearing": "axis", "flywheel": "ring", "endpoint": "interface", "coil_vertical": "coil"}


def preview(data):
    """Oblique face study only. Painter ordering approximates occlusion, no UV/BER."""
    vertices, faces = [], []
    for line in data.decode(errors="replace").splitlines():
        fields = line.split()
        if fields[:1] == ["v"]:
            vertices.append(list(map(float, fields[1:4])))
        if fields[:1] == ["f"]:
            face = [int(f.split("/")[0]) for f in fields[1:]]
            faces.append([i-1 if i > 0 else len(vertices)+i for i in face])
    v = np.asarray(vertices)
    image = Image.new("RGB", (600, 350), "#202936")
    draw = ImageDraw.Draw(image)
    camera = np.array([0.55, 0.45, 1.0]) if np.ptp(v[:, 0]) >= np.ptp(v[:, 2]) else np.array([1., .45, .55])
    camera /= np.linalg.norm(camera)
    right = np.cross([0, 1, 0], camera)
    right /= np.linalg.norm(right)
    xy = v @ np.stack([right, np.cross(right, camera)], axis=1)
    xy = (xy-(xy.min(0)+xy.max(0))/2) * min([570, 324] / np.maximum(np.ptp(xy, axis=0), .01)) + [300, 175]
    depth = v @ camera
    if faces:
        points = v[np.array([f[:3] for f in faces])]
        normal = np.cross(points[:,1]-points[:,0], points[:,2]-points[:,0])
        normal /= np.maximum(np.linalg.norm(normal, axis=1, keepdims=True), 1.e-9)
        shade = 110+normal @ [-55, 95, 31]
        for i in sorted(range(len(faces)), key=lambda k: sum(depth[j] for j in faces[k])/len(faces[k])):
            lum = int(np.clip(shade[i], 40, 225))
            draw.polygon(xy[faces[i]].flatten().tolist(), (lum, lum+6, lum+14), "#414c5b")
    return image.resize((300, 175), Image.Resampling.LANCZOS), len(faces), np.ptp(v, axis=0).round(2).tolist()


def inspect(jar, short, nbt_path, assets):
    template = nbtlib.File.parse(io.BytesIO(gzip.decompress(jar.read(nbt_path))))
    name = Path(nbt_path).stem
    x, y, z = map(int, template["size"])
    base = {}
    blocks = []
    for block in template["blocks"]:
        item = template["palette"][int(block["state"])]
        material = str(item.get("Properties", {}).get("tag", item["Name"]))
        if material in {"minecraft:air", "minecraft:structure_void"}:
            continue
        i, j, k = map(int, block["pos"])
        blocks.append((i,j,k))
        if not j:
            base[i,k] = material
    model = ALIASES.get(name, name)
    obj = next((p for p in assets if Path(p).name in (model+".obj", model+".obj.ie")), None)
    textures = [p for p in assets if "/textures/" in p and p.endswith(".png")]
    texture = next((p for p in textures if p.endswith(f"/{model}/default.png")), None)
    if not texture:
        texture = next((p for p in textures if Path(p).stem == TEX.get(model,model)), None)
    tile = Image.new("RGB", (638, 230), "#202936")
    draw = ImageDraw.Draw(tile)
    draw.text((10, 6), f"{short}   {name}   /   {x} x {y} x {z}", fill="#ffca78", font=ImageFont.load_default(size=17))
    if obj:
        im, faces, extent = preview(jar.read(obj))
        tile.paste(im, (0, 30))
    else:
        faces, extent = None, None
    pitch = min(139//max(x,z), 32)
    for (i,k), material in base.items():
        u, v = 380 + int((i-x/2)*pitch), 112 + int((k-z/2)*pitch)
        fill = "#818996" if "steel" in material else "#b07653" if "engineering" in material.split(":")[-1] else "#d5c4a3"
        draw.rectangle((u,v,u+pitch-2,v+pitch-2), fill)
    tex_size = None
    if texture:
        im = Image.open(io.BytesIO(jar.read(texture))).convert("RGBA")
        tex_size = im.size
        im.thumbnail((150, 166), Image.Resampling.LANCZOS)
        tile.paste(im, (550-im.width//2, 113-im.height//2), im)
    draw.text((10, 206), f"{faces or '-'} faces", fill="#cbd5e1")
    draw.text((312, 206), f"Y0  {len(base)} / {x*z}", fill="#cbd5e1")
    draw.text((486, 206), f"{tex_size or 'no match'}", fill="#cbd5e1")
    return tile, dict(name=name, template=nbt_path, size=[x,y,z], base_count=len(base), base_materials=Counter(base.values()),
                      centroid=(np.mean(blocks, axis=0)+.5).round(2).tolist(), obj=obj, faces=faces,
                      obj_size=extent, texture_candidate=texture, texture_size=tex_size)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mods", type=Path)
    out = Path(__file__).resolve().parents[2] / "build/ie-reference/addon-study"
    out.mkdir(parents=True, exist_ok=True)
    args = cli.parse_args()
    records = {}
    for short, prefix in ADDONS.items():
        path, = args.mods.glob(prefix+"*.jar")
        with ZipFile(path) as jar:
            paths = sorted(p for p in jar.namelist() if p.endswith(".nbt") and "/structure/multiblocks/" in p)
            assets = sorted(p for p in jar.namelist() if p.startswith("assets/") and "multiblock" in p)
            result = records[short] = dict(jar=path.name, assets=assets, machines=[])
            for n, entry in enumerate(paths):
                if n % 10 == 0:
                    sheet = Image.new("RGB", (1290, ((min(10, len(paths)-n)+1)//2)*236+6), "#111821")
                tile, info = inspect(jar, short, entry, assets)
                result["machines"].append(info)
                sheet.paste(tile, (6+(n%2)*644, 6+(n%10//2)*236))
                if n%10 == 9 or n == len(paths)-1:
                    sheet.save(out/f"{short}-{n//10+1}.png")
            print(short, len(paths), "templates")
    (out/"index.json").write_text(json.dumps(records, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
