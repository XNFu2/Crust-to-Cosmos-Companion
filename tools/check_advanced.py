"""Offline, read-only: python -B tools/check_advanced.py [--jar build/libs/crust_to_cosmos-0.6.2.jar].
Python 3.11+, nbtlib (NumPy), Pillow. No game or build needed for source and resource checks.
--jar also compares packaged classes to build/classes and assets to source. --compare checks
a second copy of that artifact. Exit 0 on success, 1 on validation failure, 2 on usage error.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
import tomllib
from zipfile import ZipFile, BadZipFile

import nbtlib
from PIL import Image

from advanced.geometry import blueprint, fittings, body, vanilla, check_cube, component_models, require
from advanced.contracts import check_sources, check_class
from multiblocks.refining_connected import NAMES, tile
from multiblocks.refining_assets import images

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
CLASSES = ROOT / "build/classes/java/main"
MOD = "crust_to_cosmos"
PACKAGE = f"com/xnfu/{MOD}"
ASSETS = f"assets/{MOD}"
PROTOTYPE = f"{ASSETS}/textures/block/connected/"
PACK = "resourcepacks/ctc_connected/"
# Independent of the generator. Each pair gives the side and end sprites (None means cube_all).
PANEL_FACES = {
    "advanced_casing": ("advanced_casing", None),
    "core_frame": ("core_frame", None),
    "containment_glass": ("containment_glass", None),
    "field_winding": ("field_winding", "field_winding_top"),
    "torch_insulator": ("torch_insulator", "torch_insulator_top"),
    "electromagnetic_controller": ("electromagnetic_controller", "flux_lid"),
    "plasma_controller": ("plasma_controller", "flux_lid"),
    "advanced_casing_switch": ("flux_switch", "advanced_casing"),
    "advanced_casing_gauge": ("flux_gauge", "advanced_casing"),
    "advanced_casing_bay": ("flux_bay", "advanced_casing"),
    "flux_port": ("flux_port", "flux_lid"),
    "flux_port_feed": ("flux_feed", "flux_lid"),
    "flux_port_eject": ("flux_eject", "flux_lid"),
    "flux_port_fluid": ("flux_fluid", "flux_lid"),
    "flux_port_power": ("flux_power", None),
    "item_inlet": ("flux_feed", "flux_lid"),
    "item_outlet": ("flux_eject", "flux_lid"),
    "fluid_inlet": ("flux_fluid", "flux_lid"),
    "energy_inlet": ("flux_power", None),
    "parallel_module": ("parallel_module", "flux_lid"),
    "speed_module": ("speed_module", "flux_lid"),
    "efficiency_module": ("efficiency_module", "flux_lid"),
}
MODELS = {name: f"{PACK}{ASSETS}/models/block/{name}.json" for name in PANEL_FACES}
SHEETS = {name: f"{PACK}{PROTOTYPE}{name}.png" for faces in PANEL_FACES.values() for name in faces if name}
PACK_FILES = {PACK + "pack.mcmeta", *MODELS.values(), *SHEETS.values(),
              *(path + ".mcmeta" for path in SHEETS.values())}
# Fusion 1.3.20 Full, row-major. Both unconnected cells retain the original face.
FULL = (
    0, 2, 10, 8, 6, 12, 7, 14,
    4, 38, 110, 76, 3, 9, 11, 13,
    5, 55, 255, 205, 23, 46, 39, 78,
    1, 19, 155, 137, 139, 77, 27, 141,
    95, 15, 63, 111, 47, 79, 223, 191,
    175, None, 159, 207, 31, 143, 239, 127,
)
DATA = f"data/{MOD}"
MACHINES = {
    "electromagnetic_separator": ((11, 7, 11), "electromagnetic_controller", "flux_lit_ion",
        dict(advanced_casing=159, core_frame=105, field_winding=78, containment_glass=60, flux_port=4)),
    "plasma_refining_tower": ((9, 15, 9), "plasma_controller", "flux_lit_plasma",
        dict(advanced_casing=155, core_frame=157, torch_insulator=106, containment_glass=96, flux_port=4)),
}

# Original compressed templates in 0.2.0 (JAR SHA-256 d47184a7…70353779). New machines
# use the old files exclusively for dismantling. The five existing machines still use theirs.
BASELINE = {
    "electromagnetic_separator": "ce50b7ebef9e1133a862d71e0d9b78aff28ee4150ae666e63f2636323d8ed996",
    "plasma_refining_tower": "a69eed1a3ae38b4a05c0df18c160f7c752d7d42f0601208c620e3dbf63b5ea5f",
    "heavy_metal_press": "a2a422b38490b985f76ff207dd8c4e81811c45404d9f8f0d835631cc42c6da28",
    "hv_capacitor_bank": "31b3c65b5ff62d751831bd16951ddd93c6aef3fae98bb835dd7d4b1ed7d421b2",
    "ore_processor": "0741479645713aa2b31ba367d59b047499d7b16487a922b0f14f2b9f1267c1c0",
    "precision_assembler": "b04a7b5c848f67a89518fc6d51595f741f35279798531baf48c31c09549c6072",
    "universal_processor": "8300272da790605015a702e7faa44fd742851f36283f7d69708418c64d43a68b",
}
V051 = {
    "electromagnetic_separator": "08cc7422f9a67e5f3685056ee4f436eecf8b13029a231d011ca2a3d76d0ddd8c",
    "plasma_refining_tower": "5921e28d811dab94f47e85853fc22a4dd540d43861a3d1f9293bc2bebf60ca05",
}
# Original compressed templates from 6fde723.
V060 = {
    "electromagnetic_separator": "13951514a6de6894c3c23e25efe5156958822f743fe26e9ff024256083411a62",
    "plasma_refining_tower": "07a54e02ec9117602ef6e38c22567ec34a53a7f89cf69c057eaaa54d02a6841f",
}
# Original compressed templates from dd94e85.
V061 = {
    "electromagnetic_separator": "92ee6b01cbfa61dcef7ff542f448b3952f4f195eaddf313729c37e8568da7ebb",
    "plasma_refining_tower": "8860294978b20466d121f396a115c959485c30806c1c5f984d661201e8271785",
}
EXTRAS = {"item_inlet", "item_outlet", "fluid_inlet", "energy_inlet",
          "parallel_module", "speed_module", "efficiency_module"}
LOCALES = ("en_us", "zh_cn")
OBSOLETE_MANUAL = {f"{ASSETS}/manual/{name}.json" for name in MACHINES}
OBSOLETE_MANUAL.update(f"{ASSETS}/manual/{loc}/{name}.txt" for loc in LOCALES for name in MACHINES)


def read(path):
    def unique(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs), f"Duplicate JSON key in {path}")
        return result

    return json.loads((RES / path).read_text(encoding="utf-8"), object_pairs_hook=unique)


def check_baseline(tracked):
    for name, original in BASELINE.items():
        directory = "legacy/v020" if name in MACHINES else "structure/multiblocks"
        path = f"{DATA}/{directory}/{name}.nbt"
        require(hashlib.sha256((RES / path).read_bytes()).hexdigest() == original,
                f"{path} does not match the released 0.2.0 structure")
        tracked.add(path)
        if name not in MACHINES:
            manual = f"{ASSETS}/manual/{name}.json"
            require(read(manual)["multiblock"]["name"] == f"{MOD}:multiblocks/{name}", f"Bad manual for {name}")
            tracked.add(manual)
            tracked.update(f"{ASSETS}/manual/{locale}/{name}.txt" for locale in LOCALES)
            state = f"{ASSETS}/blockstates/{name}.json"
            require(read(state)["variants"][""]["model"] == f"{MOD}:block/{name}", f"Bad blockstate for {name}")
            tracked.update((state, f"{ASSETS}/textures/gui/{name}.png"))
            for kind, suffix in (("block", "part"), ("item", "item")):
                path = f"{ASSETS}/models/{kind}/{name}.json"
                model = read(path)
                require(model["machine"] == name and model["loader"] == f"{MOD}:multiblock_{suffix}",
                        f"Wrong original machine model {path}")
                tracked.add(path)
    for version, templates in (("0.5.1", V051), ("0.6.0", V060), ("0.6.1", V061)):
        for name, original in templates.items():
            path = f"{DATA}/legacy/v{version.replace('.', '')}/{name}.nbt"
            require(hashlib.sha256((RES / path).read_bytes()).hexdigest() == original,
                    f"{path} does not match the {version} structure")
            tracked.add(path)
    for path in OBSOLETE_MANUAL:
        require(not (RES / path).exists(), f"Stale IE manual entry {path}")
    print("0.2.0 + 0.5.1 + 0.6.0 + 0.6.1: 8 compatibility templates and 5 original machine templates match byte for byte")


def check_language(tracked, blocks, labels):
    expected = {f"block.{MOD}.{name}" for name in blocks} | labels
    signatures = []
    for locale in LOCALES:
        path = f"{ASSETS}/lang/{locale}.json"
        tracked.add(path)
        keys = read(path)
        missing = sorted(k for k in expected if not keys.get(k, "").strip())
        require(not missing, f"Missing {locale} translations: {missing}")
        signatures.append({k: sorted(re.findall(r"%(?:\d+\$)?[sd]", v)) for k, v in keys.items()
                           if k in expected or f".{MOD}.advanced." in k})
    for key in signatures[0].keys() | signatures[1].keys():
        require(signatures[0].get(key) == signatures[1].get(key), f"Locale/placeholder mismatch for {key}")


def check_assets(tracked, blocks, textures):
    tool = f"{ASSETS}/models/item/assembly_tool.json"
    sprite = f"{ASSETS}/textures/item/assembly_tool.png"
    tracked.update((tool, sprite))
    model = read(tool)
    require(model["parent"] == "minecraft:item/handheld" and model["textures"]["layer0"] == f"{MOD}:item/assembly_tool",
            "Invalid assembly tool item model")
    with Image.open(RES / sprite) as image:
        require(image.size == (16, 16) and image.convert("RGBA").getbbox(), "Invalid or blank assembly tool sprite")
    tag = "data/minecraft/tags/block/mineable/pickaxe.json"
    tracked.add(tag)
    pickaxe = {v if isinstance(v, str) else v["id"] for v in read(tag)["values"]}
    for name in EXTRAS | {"assembly_tool"}:
        recipe = f"{DATA}/recipe/{name}.json"
        tracked.add(recipe)
        craft = read(recipe)
        result = craft["result"]
        pattern = craft["pattern"]
        require(craft["type"] == "minecraft:crafting_shaped" and 1 <= len(pattern) <= 3
                and 1 <= len(pattern[0]) <= 3 and all(len(row) == len(pattern[0]) for row in pattern)
                and set("".join(pattern)) - {" "} == craft["key"].keys(), f"Bad recipe pattern {name}")
        require(result["id"] == f"{MOD}:{name}" and result.get("count", 1) == 1, f"Wrong recipe result {name}")
    for namespace, tag_name in (("minecraft", "needs_iron_tool"), ("carryon", "block_blacklist"),
                                ("adv_rocketry", "rocket_blacklist"), ("c", "relocation_not_supported")):
        path = f"data/{namespace}/tags/block/{tag_name}.json"
        tracked.add(path)
        ids = {v if isinstance(v, str) else v["id"] for v in read(path)["values"]}
        require(all(f"{MOD}:{name}" in ids for name in EXTRAS), f"Missing socket components in {path}")
    for name in blocks:
        key = f"{MOD}:{name}"
        require(key in pickaxe, f"Missing pickaxe tag for {name}")
        loot = f"{DATA}/loot_table/blocks/{name}.json"
        state = f"{ASSETS}/blockstates/{name}.json"
        block = f"{ASSETS}/models/block/{name}.json"
        item = f"{ASSETS}/models/item/{name}.json"
        tracked.update((loot, state, block, item))
        model = f"{MOD}:block/{name}"
        if name in MACHINES or name.endswith("_controller"):
            require(read(state)["variants"][""]["model"] == model, f"Wrong blockstate {name}")
        else:
            for ref, sprite in component_models(read(state), name).items():
                path = f"{ASSETS}/models/block/{ref}.json"
                tracked.add(path)
                textures.update(check_cube(read(path), ref, sprite))
        drop = read(loot)
        require(drop["type"] == "minecraft:block", f"Bad loot type for {name}")
        pools = drop["pools"]
        if name in MACHINES:
            require(pools == [], f"{name} must use getDrops, never a second loot pool")
            continue
        require(len(pools) == 1 and pools[0]["rolls"] == 1 and
                pools[0]["entries"] == [{"type": "minecraft:item", "name": key}], f"Bad component drop {name}")
        require(read(item)["parent"] == model, f"Wrong item parent for {name}")
        if name.endswith("_controller"):
            textures.update(check_cube(read(block), name, name))
    for texture in sorted(textures):
        path = f"{ASSETS}/textures/block/{texture}.png"
        tracked.add(path)
        animated = texture.startswith("flux_lit_")
        with Image.open(RES / path) as image:
            width, height = image.size
            require(width == 16 and height % width == 0 and (height > width) == animated, f"Wrong PNG size {path}")
            image.verify()
        if animated:
            meta = path + ".mcmeta"
            tracked.add(meta)
            require(read(meta)["animation"]["frametime"] > 0, f"Invalid animation {meta}")


def check_sheet(image, name, base):
    require(image.format == "PNG" and image.mode == "RGBA" and image.size == (128, 96),
            f"Expected 128x96 RGBA PNG for connected/{name}")
    for index, mask in enumerate(FULL):
        x, y = index % 8 * 16, index // 8 * 16
        cell = image.crop((x, y, x + 16, y + 16))
        expected = tile(name, mask) if mask else base.convert("RGBA")
        require(cell.tobytes() == expected.tobytes(),
                f"Wrong connected/{name} cell {index} mask {mask}")
        require(cell.getbbox() or (name == "containment_glass" and mask == 255),
                f"Empty connected/{name} mask {mask}")


def check_fusion_metadata():
    pack = read(PACK + "pack.mcmeta")["pack"]
    require(pack["pack_format"] == 34 and pack["description"], "Invalid connected resource pack")
    for name, path in MODELS.items():
        model = read(path)
        require(model["loader"] == "fusion:model" and model["type"] == "fusion:connecting"
                and model["connections"] == {"type": f"{MOD}:machine_panel"}, f"Invalid Fusion model {path}")
        side, end = PANEL_FACES[name]
        prefix = f"{MOD}:block/connected/"
        parent = "minecraft:block/" + ("cube_column" if end else "cube_all")
        faces = {"side": prefix + side, "end": prefix + end} if end else {"all": prefix + side}
        require(model["parent"] == parent and model["textures"] == faces, f"Wrong connected faces in {path}")
    for name, path in SHEETS.items():
        fusion = {"type": "fusion:connecting", "layout": "full"}
        if name == "containment_glass":
            fusion["render_type"] = "cutout"
        require(read(path + ".mcmeta")["fusion"] == fusion, f"Wrong Fusion metadata for {name}")


def check_connected(tracked):
    require(not any(p.is_file() for p in (RES / PROTOTYPE).rglob("*")), "Old prototype textures remain")
    actual = {p.relative_to(RES).as_posix() for p in (RES / PACK).rglob("*") if p.is_file()}
    require(len(NAMES) == len(SHEETS) and set(NAMES) == SHEETS.keys(), "Fusion atlas list differs")
    require(actual == PACK_FILES, f"Connected files differ: {sorted(actual ^ PACK_FILES)}")
    check_fusion_metadata()
    bases = dict(images())
    for name, path in SHEETS.items():
        with Image.open(RES / path) as image:
            check_sheet(image, name, bases[name])
    tracked.update(PACK_FILES)


def check_layers(cells, height, name):
    """Build upward by face contact, without temporary supports or later layers."""
    below = set()
    for y in range(height):
        layer = {(x, z) for x, level, z in cells if level == y}
        require(layer, f"{name}: empty layer y={y}")
        # A single base, then each separate column can start on a block below.
        pending = list(layer & below) if y else [min(layer)]
        missing = layer.difference(pending)
        while pending:
            x, z = pending.pop()
            for point in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
                if point in missing:
                    missing.remove(point)
                    pending.append(point)
        if missing:
            x, z = min(missing)
            raise ValueError(f"{name}: disconnected or floating section at {(x, y, z)}")
        below = layer


def resources(labels):
    tracked, textures, blocks = set(), set(), set(MACHINES) | EXTRAS
    check_baseline(tracked)
    for height in (12, 18):
        path = f"{DATA}/structure/gametest_empty_16x{height}x16.nbt"
        fixture = nbtlib.load(RES / path)
        require(tuple(fixture["size"]) == (16, height, 16) and not fixture["blocks"]
                and not fixture["entities"], f"Bad GameTest fixture {path}")
        tracked.add(path)
    for name, (size, controller, light, parts) in MACHINES.items():
        blocks.update(parts)
        blocks.add(controller)
        materials = {f"{MOD}:{k}": v for k, v in parts.items()}
        materials[f"{MOD}:{controller}"] = 1
        path = f"{DATA}/structure/multiblocks/{name}.nbt"
        gui = f"{ASSETS}/textures/gui/{name}.png"
        tracked.update((path, gui))
        ports = fittings(*size[:2], controller)
        cells = blueprint(nbtlib.load(RES / path), size, materials, ports)
        check_layers(cells, size[1], name)
        block = read(f"{ASSETS}/models/block/{name}.json")
        item = read(f"{ASSETS}/models/item/{name}.json")
        textures.update(body(block, controller))
        require(item.get("elements"), f"No item thumbnail for {name}")
        thumbnail = vanilla(item, name)
        require(light in thumbnail, f"Missing core sprite for {name}")
        textures.update(thumbnail)
        for version in ("051", "060", "061"):
            old = nbtlib.load(RES / f"{DATA}/legacy/v{version}/{name}.nbt")
            previous = {tuple(map(int, b["pos"])): str(old["palette"][int(b["state"])]["Name"])
                        for b in old["blocks"]}
            require(previous != cells, f"Unchanged v{version} layout for {name}")
            if version == "061":
                require(previous.keys() != cells.keys(), f"Unchanged v061 occupancy for {name}")
                print(f"{name}: {len(previous.keys() - cells.keys())} occupied positions moved since v061")
        with Image.open(RES / gui) as image:
            require(image.size == (512, 256), f"Incorrect panel size {gui}")
            image.verify()
        for role, (_, face, _) in ports.items():
            labels.add(f"gui.{MOD}.advanced.port.{role.lower()}")
            labels.add(f"gui.{MOD}.advanced.face.{face}")
        print(f"{name}: {len(cells)} cells, 4 casing sockets, 4 ports and 3 controls")
    check_assets(tracked, sorted(blocks), textures)
    check_connected(tracked)
    check_language(tracked, blocks, labels)
    for path in tracked:
        require((RES / path).stat().st_size, f"Empty resource {path}")
    return tracked


def inspect_jar(path, files, sources):
    version = next(line.split("=", 1)[1].strip() for line in
                   (ROOT / "gradle.properties").read_text().splitlines() if line.startswith("mod_version="))
    require(path.name == f"{MOD}-{version}.jar", "Version and filename differ")
    with ZipFile(path) as jar:
        entries = set(jar.namelist())
        require(len(jar.namelist()) == len(entries), "Duplicate JAR entries")
        require(not OBSOLETE_MANUAL.intersection(entries), "Old IE manual still packaged")
        require(not any(n.startswith(f"{PACKAGE}/scene/") and n.endswith(".class") for n in entries),
                "Test scene class packaged")
        require(not any(n.startswith(f"{PACKAGE}/feature/advanced/MachinePerf") and n.endswith(".class")
                        for n in entries), "Machine performance probe packaged")
        require(not any(n.startswith("data/ctc_perf/") for n in entries), "Machine performance fixture packaged")
        require(not any(n.startswith("data/crust_to_cosmos/recipe/scene_") for n in entries),
                "Test scene recipe packaged")
        require(not any(n.startswith(PROTOTYPE) and not n.endswith("/") for n in entries), "Old prototype in JAR")
        connected = {n for n in entries if n.startswith(PACK) and not n.endswith("/")}
        require(connected == PACK_FILES, f"Connected JAR files differ: {sorted(connected ^ PACK_FILES)}")
        toml = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode())
        require(any(m["modId"] == MOD and m["version"] == version for m in toml["mods"]), "Wrong JAR version")
        for entry in sorted(files):
            require((RES / entry).read_bytes() == jar.read(entry), f"Stale asset {entry}")
        classes = {n for n in entries if n.startswith(PACKAGE + "/") and n.endswith(".class")}
        compiled = {p.relative_to(CLASSES).as_posix() for p in (CLASSES / PACKAGE).rglob("*.class")}
        require(classes == compiled, f"Build/JAR class set differs: {sorted(classes ^ compiled)[:5]}")
        for source in sources:
            require(f"{PACKAGE}/{source}.class" in classes, f"Missing {source}.class")
        for entry in sorted(classes):
            data = jar.read(entry)
            require((CLASSES / entry).read_bytes() == data, f"Stale class {entry}")
            check_class(entry.removeprefix(PACKAGE + "/"), data, sources)
    digest = hashlib.sha256(path.read_bytes()).hexdigest().upper()
    print(f"{path.name}  SHA-256 {digest}")
    return digest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--compare", type=Path)
    args = parser.parse_args()
    if args.compare and not args.jar:
        parser.error("--compare requires --jar")
    sources, labels = check_sources(ROOT / "src/main/java" / PACKAGE, MACHINES, EXTRAS)
    files = resources(labels)
    if args.jar:
        digest = inspect_jar(args.jar, files, sources)
        if args.compare:
            require(args.compare.name == args.jar.name and
                    hashlib.sha256(args.compare.read_bytes()).hexdigest().upper() == digest,
                    "STOP: different artifact for this version")
            print("Compared copy: identical")
    print(f"Static checks OK, {len(files)} resources")


if __name__ == "__main__":
    try:
        main()
    except (OSError, BadZipFile, ValueError, KeyError, IndexError, TypeError, EOFError, StopIteration) as error:
        sys.exit(f"Advanced machine check failed: {error}")
