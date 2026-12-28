"""Collect installed IE-family multiblock reference files into build/ie-reference only.

Python 3.11+, standard library. Run with the instance's minecraft/mods directory
as the argument. The original assets are local reference material, not source files.
All paths in resources.json are relative to its parent, including cross-mod links.
"""
import argparse
import json
import re
import tomllib
from collections import defaultdict
from functools import cache
from pathlib import Path, PurePosixPath
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2] / "build/ie-reference"
IE = "immersiveengineering"
IC = "immersiveconvergence"
IM = "immersive_mechanical"
IT = "immersivetechnology"
IG = "immersivegeology"
IP = "immersivepetroleum"
CTC = "crust_to_cosmos"
FAMILY = {IE, IM, IT, IG, IP, IC, CTC}
ALIASES = {
    (IE, "sheetmetal_tank"): ["tank"],
    (IE, "improved_blast_furnace"): ["advanced_blast_furnace", "blast_furnace_advanced", "blastfurnace_fan"],
    (IE, "excavator_full"): ["excavator", "bucket_wheel"],
    (IE, "shelf"): ["shelf2"],
    (IM, "large_battery_demo"): ["large_battery"],
    (IM, "flywheel_endpoint"): ["endpoint"],
    (IT, "solar_tower"): ["solar_receiver"],
}
EXTRAS = {
    IE: ["feedthrough", "blastfurnace_preheater"],
    IC: ["rotor_creative"],
    IG: ["chemicalvat", "hydrojet", "industrial_sluice", "neoie", "trommel"],
    IT: ["rotor"],
}
TEMPLATE = re.compile(r"data/([^/]+)/structures?/multiblocks?/(.+)\.nbt$")
MODEL_EXT = (".obj", ".obj.ie", ".mtl", ".json", ".gltf", ".glb", ".bbmodel", ".obj.old")
REF = re.compile(r'([a-z0-9_]+):([a-z0-9_.\-/]+)')
LINK = re.compile(rb'blusunrize/immersiveengineering/|immersive(?:convergence|technology|petroleum|geology)/')
MULTI = re.compile(rb'blusunrize/immersiveengineering/(?:api/multiblocks|common/blocks/multiblocks)/')


def metadata(z):
    for path in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
        if path in z.NameToInfo:
            text = z.read(path).decode("utf-8-sig")
            try:
                meta = tomllib.loads(text)
                return ([m["modId"] for m in meta["mods"]],
                        sorted({d["modId"] for arr in meta.get("dependencies", {}).values() for d in arr}))
            except (ValueError, KeyError, AttributeError, TypeError):
                ids = re.findall(r"""modId\s*=\s*["']([^"']+)""", text)
                if ids:
                    return ids[:1], sorted(set(ids[1:]))
    if "fabric.mod.json" in z.NameToInfo:
        meta = json.loads(z.read("fabric.mod.json"))
        return [meta["id"]], sorted(meta.get("depends", {}))
    return [Path(z.filename).stem], []


def key(text):
    return re.sub("[^a-z0-9]", "", text.lower())


def scan(mods):
    installed = []
    jars = {}
    files = {}
    for path in sorted(mods.glob("*.jar")):
        with ZipFile(path) as z:
            ids, deps = metadata(z)
            mod = ids[0]
            signals = []
            if mod in FAMILY or "immersive" in path.name.lower():
                signals.append("family")
            if FAMILY.intersection(deps):
                signals.append("dependency")
            paths = []
            templates = []
            related = []
            api = []
            for n in z.namelist():
                if n.endswith("/"):
                    continue
                if n.startswith("assets/") or TEMPLATE.fullmatch(n) or n.startswith(f"data/{mod}/tags/block/multiblock/"):
                    files.setdefault(n, mod)
                    if n.startswith("assets/" + mod + "/"):
                        paths.append(n)
                    if TEMPLATE.fullmatch(n):
                        templates.append(n)
                if mod not in FAMILY:
                    if any(x in n.lower() for x in FAMILY - {CTC}):
                        related.append(n)
                    if n.endswith(".class"):
                        data = z.read(n)
                        if LINK.search(data):
                            related.append(n)
                            if MULTI.search(data):
                                api.append(n)
            if related:
                signals.append("integration")
            if api:
                signals.append("multiblock_api")
            if templates:
                signals.append("templates")
            installed.append(dict(id=mod, ids=ids, dependencies=deps, jar=path.name,
                                  evidence=signals, examples=sorted(set(api + related))[:8],
                                  templates=sorted(templates), paths=sorted(paths)))
            jars[mod] = path
    vanilla = mods.parents[3] / "libraries/com/mojang/minecraft/1.21.1/minecraft-1.21.1-client.jar"
    if vanilla.is_file():
        jars["minecraft"] = vanilla
        with ZipFile(vanilla) as z:
            for n in z.namelist():
                if n.startswith("assets/minecraft/"):
                    files.setdefault(n, "minecraft")
    return installed, jars, files


class Collector:
    def __init__(self, jars, files):
        self.jars = jars
        self.files = files
        self.saved = {}
        self.edges = {}
        self.unresolved = defaultdict(set)

    @cache
    def archive(self, owner):
        return ZipFile(self.jars[owner])

    def read(self, n):
        return self.archive(self.files[n]).read(n)

    def save(self, n):
        if n not in self.saved:
            owner = self.files[n]
            path = ROOT / "assets" / owner / PurePosixPath(n)
            if not path.resolve().is_relative_to((ROOT / "assets").resolve()):
                raise ValueError(n)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(self.read(n))
            self.saved[n] = path.relative_to(ROOT).as_posix()
        return self.saved[n]

    def references(self, n):
        if n in self.edges:
            return self.edges[n]
        links = set()
        if n.endswith(".png") and n + ".mcmeta" in self.files:
            links.add(n + ".mcmeta")
        if n.endswith(MODEL_EXT):
            text = self.read(n).decode("utf-8-sig", errors="replace")
            if n.endswith((".obj", ".obj.ie", ".obj.old")):
                for name in re.findall(r"(?m)^\s*mtllib\s+(\S+)", text):
                    ref = str(PurePosixPath(n).parent / name)
                    if ref in self.files:
                        links.add(ref)
                    elif ":" not in name:
                        self.unresolved[n].add(name)
            for ns, ref in set(REF.findall(text)):
                base = "assets/" + ns + "/"
                choices = (base + ref, base + "models/" + ref, base + "models/" + ref + ".json",
                           base + "textures/" + ref + ".png", base + "textures/" + ref)
                found = [x for x in choices if x in self.files]
                if not found and (n.endswith(".mtl") or ref.endswith((".obj", ".obj.ie", ".mtl"))):
                    self.unresolved[n].add(ns + ":" + ref)
                links.update(found)
            if self.files[n] == CTC and "/models/block/" in n and n.endswith(".json"):
                # MachineMesh stores sprite paths in index 7 of each compact face.
                mesh = json.loads(text)
                sprites = {face[7] for part in mesh.get("parts", []) for face in part["faces"]}
                for tile in tuple(sprites):
                    if tile.startswith("metal_device/capacitor_hv_") and tile.endswith("_in"):
                        sprites.update(tile[:-2] + mode for mode in ("out", "none"))
                for tile in sprites:
                    ns = CTC if tile.startswith("ctc/") else IE
                    candidate = f"assets/{ns}/textures/block/{tile.removeprefix('ctc/')}.png"
                    if candidate in self.files:
                        links.add(candidate)
                    else:
                        self.unresolved[n].add(candidate)
        self.edges[n] = sorted(links)
        return self.edges[n]

    def closure(self, roots):
        seen, todo = set(), list(roots)
        while todo:
            n = todo.pop()
            if n not in seen:
                seen.add(n)
                todo.extend(self.references(n))
        return seen

    def lists(self, names):
        paths = [self.save(n) for n in sorted(names)]
        return dict(models=[n for n in paths if n.endswith(MODEL_EXT)],
                    textures=[n for n in paths if n.endswith(".png")],
                    metadata=[n for n in paths if n.endswith(".mcmeta")])

    def names(self, mod):
        lang = {}
        for code in ("en_us", "zh_cn"):
            name = f"assets/{mod}/lang/{code}.json"
            if name in self.files:
                try:
                    for k, v in json.loads(self.read(name).decode("utf-8-sig")).items():
                        if k.startswith("block."):
                            lang[key(k.split(".")[-1])] = v
                except ValueError:
                    print("Invalid language file", name)
        return lang

    def collect(self, info):
        mod = info["id"]
        paths = info.pop("paths")
        templates = info.pop("templates")
        lang = self.names(mod)
        machines = []
        extras = []
        assigned = set()
        structure = {Path(n).stem: n for n in templates}
        catalog = sorted(set(structure) | set(EXTRAS.get(mod, [])))
        # Prefer the most specific owner (e.g. coil_vertical over coil).
        all_ids = {key(alias) for m in catalog for alias in [m, *ALIASES.get((mod, m), [])]}
        for machine in catalog:
            aliases = [machine, *ALIASES.get((mod, machine), [])]
            ids = [key(x) for x in aliases]
            roots, variants = set(), set()
            for n in paths:
                if not n.endswith(MODEL_EXT + (".png",)):
                    continue
                stem = n.rsplit("/", 1)[1].split(".")[0]
                parent = n.split("/")[2:-1]
                exact = key(stem) in ids
                in_folder = any(key(x) in ids for x in parent)
                prefix = max((x for x in all_ids if key(stem).startswith(x)), key=len, default=None)
                matching = exact or in_folder or prefix in ids
                if not matching:
                    continue
                if "/blockstates/" in n and exact:
                    roots.add(n)
                elif "/models/" in n and (exact or in_folder or "multiblock" in n or "/dynamic/" in n
                                            or stem.endswith("_split")):
                    roots.add(n)
                elif "/textures/" in n and n.endswith(".png") and ("multiblock" in n or exact or in_folder):
                    variants.add(n)
            reached = self.closure(roots)
            extra = self.closure(variants) - reached
            assigned.update(reached | extra)
            name = next((lang[x] for x in ids if x in lang), machine)
            obj = dict(id=machine, name=name,
                       kind="template" if machine in structure else "procedural" if machine == "feedthrough" else "asset_only",
                       structures=[self.save(structure[machine])] if machine in structure else [],
                       **self.lists(reached))
            alternative = self.lists(extra)
            obj["metadata"].extend(alternative["metadata"])
            obj["variants"] = alternative["textures"]
            (machines if machine in structure else extras).append(obj)
        remaining = {n for n in paths if mod in FAMILY and "multiblock" in n and n.endswith(MODEL_EXT + (".png",))
                     and ("/models/" in n or "/textures/" in n)} - assigned
        supplementary = self.lists(self.closure(remaining))
        info.update(machines=machines, extras=extras, supplementary=supplementary,
                    multiblockTags=[self.save(n) for n in sorted(self.files)
                                    if n.startswith(f"data/{mod}/tags/block/multiblock/")],
                    category="templates" if machines else "framework" if mod == IC else "integration")
        return info


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mods", type=Path, help="Instance minecraft/mods directory")
    args = parser.parse_args()
    mods = args.mods.resolve()
    if not mods.is_dir():
        parser.error("Directory not found")
    installed, jars, files = scan(mods)
    c = Collector(jars, files)
    selected = []
    for info in installed:
        if info["evidence"]:
            c.collect(info)
            selected.append(info)
            print(info["id"], len(info["machines"]), info["evidence"])
    report = dict(schema=1, scanned=len(installed), mods=selected,
                  otherJars=[i["jar"] for i in installed if not i["evidence"]],
                  references={c.saved[n]: [c.saved[x] for x in links]
                              for n, links in sorted(c.edges.items()) if links},
                  unresolved={c.saved[n]: sorted(v) for n, v in sorted(c.unresolved.items())})
    ROOT.mkdir(parents=True, exist_ok=True)
    (ROOT / "resources.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(len(installed), "JARs,", len(c.saved), "files,", len(c.unresolved), "unresolved sources")


if __name__ == "__main__":
    main()
