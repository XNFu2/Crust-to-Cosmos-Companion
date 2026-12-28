"""Offline, read-only: python -B tools/check_advanced.py [--jar build/libs/crust_to_cosmos-0.4.0.jar].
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

from advanced.geometry import blueprint, fittings, mesh, require
from advanced.contracts import check_sources, check_class

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
CLASSES = ROOT / "build/classes/java/main"
MOD = "crust_to_cosmos"
PACKAGE = f"com/xnfu/{MOD}"
ASSETS = f"assets/{MOD}"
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
    for path in OBSOLETE_MANUAL:
        require(not (RES / path).exists(), f"Stale IE manual entry {path}")
    print("0.2.0: 2 recovery templates and 5 original machine templates match byte for byte")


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
    for name in blocks:
        key = f"{MOD}:{name}"
        require(key in pickaxe, f"Missing pickaxe tag for {name}")
        loot = f"{DATA}/loot_table/blocks/{name}.json"
        state = f"{ASSETS}/blockstates/{name}.json"
        block = f"{ASSETS}/models/block/{name}.json"
        item = f"{ASSETS}/models/item/{name}.json"
        tracked.update((loot, state, block, item))
        model = f"{MOD}:block/{name}"
        require(read(state)["variants"][""]["model"] == model, f"Wrong blockstate {name}")
        drop = read(loot)
        require(drop["type"] == "minecraft:block", f"Bad loot type for {name}")
        pools = drop["pools"]
        if name in MACHINES:
            require(pools == [], f"{name} must use getDrops, never a second loot pool")
            continue
        require(len(pools) == 1 and pools[0]["rolls"] == 1 and
                pools[0]["entries"] == [{"type": "minecraft:item", "name": key}], f"Bad component drop {name}")
        cube = read(block)
        require(read(item)["parent"] == model and cube["parent"].startswith("minecraft:block/"),
                f"Wrong component model for {name}")
        for tile in cube["textures"].values():
            require(re.fullmatch(r"crust_to_cosmos:block/[a-z0-9_]+", tile), f"Bad component sprite {tile}")
            textures.add(tile.split("/")[1])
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


def resources(labels):
    tracked, textures, blocks = set(), set(), set(MACHINES)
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
        cells, volume = blueprint(nbtlib.load(RES / path), size, materials, ports)
        block = read(f"{ASSETS}/models/block/{name}.json")
        item = read(f"{ASSETS}/models/item/{name}.json")
        textures.update(mesh(block, name, size, cells, light, volume, ports))
        textures.update(mesh(item, name, (1, 1, 1), {(0, 0, 0)}, light))
        with Image.open(RES / gui) as image:
            require(image.size == (256, 256), f"Incorrect panel size {gui}")
            image.verify()
        for role, (_, face, _) in ports.items():
            labels.add(f"gui.{MOD}.advanced.port.{role.lower()}")
            labels.add(f"gui.{MOD}.advanced.face.{face}")
        print(f"{name}: {len(cells)} cells, all exposed surfaces, 4 ports and 3 controls")
    check_assets(tracked, sorted(blocks), textures)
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
    sources, labels = check_sources(ROOT / "src/main/java" / PACKAGE, MACHINES)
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
