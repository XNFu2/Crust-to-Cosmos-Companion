"""python -B tools/test_check_advanced.py — read-only negative controls, in-memory changes only."""
import unittest
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
from unittest.mock import patch

import nbtlib
from PIL import Image
from multiblocks.refining_connected import _valid, tile
from multiblocks.refining_assets import images
from check_advanced import check_layers, FULL, PROTOTYPE, PACK_FILES, SHEETS, MODELS, PACK, check_sheet, check_fusion_metadata

from advanced.contracts import check_assembly_tool, check_class, code, check_upgrades
from advanced.geometry import blueprint, fittings, body, vanilla, check_cube, component_models
from check_advanced import ASSETS, DATA, MACHINES, MOD, PACKAGE, RES, ROOT, read, check_language, check_baseline, inspect_jar


class GeometryTests(unittest.TestCase):
    name = "plasma_refining_tower"

    def setUp(self):
        size, controller, _, parts = MACHINES[self.name]
        self.controller = controller
        self.size = size
        self.ports = fittings(*size[:2], controller)
        self.materials = {f"{MOD}:{k}": v for k, v in parts.items()}
        self.materials[f"{MOD}:{controller}"] = 1
        self.template = nbtlib.load(RES / f"{DATA}/structure/multiblocks/{self.name}.nbt")
        self.block = read(f"{ASSETS}/models/block/{self.name}.json")

    def layout(self):
        return blueprint(self.template, self.size, self.materials, self.ports)

    def test_current_layout(self):
        self.assertEqual(len(self.layout()), sum(self.materials.values()))

    def test_partial_cell(self):
        for field in ("ctc_boxes", "ctc_bounds"):
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "Partial"):
                self.template["blocks"][0][field] = nbtlib.IntArray([0, 0, 0, 8, 16, 16])
                self.layout()
            del self.template["blocks"][0][field]

    def test_layer_support(self):
        base = {(x, 0, 0) for x in range(3)}
        pillars = {(0, 1, 0), (2, 1, 0)}
        bridge = {(x, 2, 0) for x in range(3)}
        check_layers(base | pillars | bridge, 3, "supported")
        for cells in (base - {(1, 0, 0)}, base | pillars | {(1, 1, 1)},
                      # Connected in 3D only via the later bridge.
                      {(0, 0, 0)} | pillars | bridge):
            with self.subTest(cells=cells), self.assertRaisesRegex(ValueError, "disconnected or floating"):
                check_layers(cells, 3, "unsupported")
        with self.assertRaisesRegex(ValueError, "empty layer"):
            check_layers(base | bridge, 3, "gap")

    def test_swapped_socket(self):
        for name, (size, controller, _, parts) in MACHINES.items():
            template = nbtlib.load(RES / f"{DATA}/structure/multiblocks/{name}.nbt")
            materials = {f"{MOD}:{k}": v for k, v in parts.items()}
            materials[f"{MOD}:{controller}"] = 1
            ports = fittings(*size[:2], controller)
            blocks = {tuple(b["pos"]): b for b in template["blocks"]}
            blueprint(template, size, materials, ports)
            for x in (size[0] // 2 - 1, size[0] // 2 + 1):
                for z in (0, size[2] - 1):
                    socket = blocks[x, 1, z]
                    other = next(b for b in blocks.values()
                                 if b["state"] != socket["state"] and "ctc_role" not in b)
                    casing = socket["state"]
                    with (
                        self.subTest(name=name, x=x, z=z),
                        patch.dict(socket, state=other["state"]),
                        patch.dict(other, state=casing),
                        self.assertRaisesRegex(ValueError, "socket"),
                    ):
                        blueprint(template, size, materials, ports)

    def test_wrong_port_direction(self):
        inlet = next(b for b in self.template["blocks"] if b.get("ctc_role") == "PORT_INPUT_ITEM")
        inlet["ctc_face"] = nbtlib.String("east")
        with self.assertRaisesRegex(ValueError, "Misplaced"):
            self.layout()

    def test_non_local_palette(self):
        self.template["palette"][0]["Name"] = nbtlib.String("immersiveengineering:heavy_engineering")
        with self.assertRaisesRegex(ValueError, "palette"):
            self.layout()

    def test_bad_variant(self):
        variant = {"model": MOD + ":block/item_inlet"}
        self.assertEqual(component_models({"variants": {"": variant}}, "item_inlet"), {"item_inlet": "flux_feed"})
        for variants in ({"detail=plain": variant}, {"": variant, "detail=plain": variant},
                         {"": {"model": "minecraft:block/stone"}}):
            with self.subTest(variants=variants), self.assertRaises(ValueError):
                component_models({"variants": variants}, "item_inlet")

    def test_port_texture_swapped(self):
        cube = read(f"{ASSETS}/models/block/item_outlet.json")
        with self.assertRaisesRegex(ValueError, "sprite"):
            check_cube(cube, "item_inlet", "flux_feed")

    def test_thumbnail(self):
        item = read(f"{ASSETS}/models/item/{self.name}.json")
        vanilla(item, self.name)
        face = next(iter(item["elements"][0]["faces"].values()))
        with patch.dict(face, uv=[0, 0, 17, 16]), self.assertRaisesRegex(ValueError, "UV"):
            vanilla(item, self.name)
        face["texture"] = "#not_registered"
        with self.assertRaisesRegex(ValueError, "Unknown texture"):
            vanilla(item, self.name)

    def test_body(self):
        body(self.block, self.controller)
        for key, value in (("loader", MOD + ":multiblock_part"), ("controller", "electromagnetic_controller"),
                           ("parts", [])):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "header"):
                body({**self.block, key: value}, self.controller)


class ConnectedTests(unittest.TestCase):
    def test_fusion_metadata(self):
        docs = {PACK + "pack.mcmeta": {"pack": {"pack_format": 34, "description": "test"}}}
        for name, path in MODELS.items():
            ordinary = read(f"{ASSETS}/models/block/{name}.json")
            textures = {key: sprite.replace(":block/", ":block/connected/")
                        for key, sprite in ordinary["textures"].items()}
            docs[path] = {"loader": "fusion:model", "type": "fusion:connecting",
                          "connections": {"type": f"{MOD}:machine_panel"},
                          "parent": ordinary["parent"], "textures": textures}
        for path in SHEETS.values():
            docs[path + ".mcmeta"] = {"fusion": {"type": "fusion:connecting", "layout": "full"}}
        glass = docs[SHEETS["containment_glass"] + ".mcmeta"]["fusion"]
        glass["render_type"] = "cutout"
        self.assertEqual((len(MODELS), len(SHEETS), len(PACK_FILES)), (22, 21, 65))
        winding = docs[MODELS["field_winding"]]
        with patch("check_advanced.read", side_effect=docs.__getitem__):
            check_fusion_metadata()
            for obj, change in ((glass, {"render_type": "solid"}), (glass, {"layout": "simple"}),
                                (winding, {"connections": {"type": "fusion:is_same_block"}}),
                                (winding, {"textures": {"side": f"{MOD}:block/connected/field_winding"}})):
                with self.subTest(change=change), patch.dict(obj, change), self.assertRaises(ValueError):
                    check_fusion_metadata()

            for name, face, wrong in (("item_inlet", "side", "flux_eject"),
                                      ("flux_port_fluid", "side", "flux_feed"),
                                      ("advanced_casing_switch", "end", "flux_lid"),
                                      ("energy_inlet", "all", "flux_port"),
                                      ("speed_module", "side", "efficiency_module")):
                textures = docs[MODELS[name]]["textures"]
                with self.subTest(name=name, face=face), patch.dict(textures, {face: f"{MOD}:block/connected/{wrong}"}):
                    with self.assertRaisesRegex(ValueError, f"Wrong connected faces in {MODELS[name]}"):
                        check_fusion_metadata()

    def test_fusion_full_glass_and_isolated_faces(self):
        name = "containment_glass"
        base = dict(images())[name]
        sheet = Image.new("RGBA", (128, 96))
        self.assertCountEqual(FULL, [m for m in range(256) if _valid(m)] + [None])
        for i, mask in enumerate(FULL):
            sheet.paste(tile(name, mask) if mask else base, (16 * (i % 8), 16 * (i // 8)))

        def audit(image):
            data = BytesIO()
            image.save(data, "PNG")
            with Image.open(data) as png:
                check_sheet(png, name, base)

        audit(sheet)
        for image in (sheet.convert("RGB"), sheet.crop((0, 0, 128, 128))):
            with self.assertRaisesRegex(ValueError, "RGBA PNG"):
                audit(image)
        for index in (0, 1, 18, 41, 47):
            bad = sheet.copy()
            bad.paste(tile(name, 0), (16 * (index % 8), 16 * (index // 8)))
            with self.subTest(index=index), self.assertRaisesRegex(ValueError, f"cell {index} "):
                audit(bad)


class DependencyTests(unittest.TestCase):
    def reject_jar(self, entries, files, error):
        version = next(line.split("=")[1].strip() for line in (ROOT / "gradle.properties").read_text().splitlines()
                       if line.startswith("mod_version="))
        binary = BytesIO()
        with ZipFile(binary, "w") as jar:
            jar.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="{MOD}"\nversion="{version}"')
            for entry in entries:
                jar.writestr(entry, b"outdated")
        with patch("check_advanced.ZipFile", return_value=ZipFile(binary)), self.assertRaisesRegex(ValueError, error):
            inspect_jar(Path(f"{MOD}-{version}.jar"), files, set())

    def test_stale_jar_resource(self):
        entry = f"{DATA}/legacy/v051/plasma_refining_tower.nbt"
        self.reject_jar(PACK_FILES | {entry}, {entry}, "Stale asset")

    def test_connected_jar(self):
        sheet = min(SHEETS.values())
        self.reject_jar(PACK_FILES - {sheet}, PACK_FILES, "Connected JAR files differ")
        self.reject_jar(PACK_FILES | {sheet + ".extra"}, PACK_FILES, "Connected JAR files differ")
        self.reject_jar(PACK_FILES | {PROTOTYPE + "core_frame.png"}, PACK_FILES, "Old prototype")
        with patch.object(type(RES), "read_bytes", return_value=b"current"):
            self.reject_jar(PACK_FILES, PACK_FILES, "Stale asset")
        for scene in ("Scene", "Scene$1", "PreviewSample", "PreviewChecks"):
            self.reject_jar(PACK_FILES | {f"{PACKAGE}/scene/{scene}.class"}, PACK_FILES, "Test scene")

    def test_no_machine_perf_in_jar(self):
        self.reject_jar(PACK_FILES | {"data/ctc_perf/structure/gametest_empty_16x18x16.nbt"}, PACK_FILES,
                        "Machine performance fixture")
        for probe in ("MachinePerf", "MachinePerf$Probe", "MachinePerf$Probe$Metric"):
            self.reject_jar(PACK_FILES | {f"{PACKAGE}/feature/advanced/{probe}.class"}, PACK_FILES,
                            "Machine performance probe")

    def test_corrupted_compatibility_file(self):
        actual = type(RES).read_bytes
        for folder, version in (("v020", "released 0.2.0"), ("v051", "0.5.1"),
                                ("v060", "0.6.0"), ("v061", "0.6.1")):
            target = RES / f"{DATA}/legacy/{folder}/plasma_refining_tower.nbt"
            with patch.object(type(RES), "read_bytes", lambda p: b"bad" if p == target else actual(p)):
                with self.assertRaisesRegex(ValueError, version + " structure"):
                    check_baseline(set())

    def test_placeholder_mismatch(self):
        key = "gui.crust_to_cosmos.advanced.upgrades"
        with patch("check_advanced.read", side_effect=[{key: "%s %s %s"}, {key: "%s %s"}]):
            with self.assertRaisesRegex(ValueError, "placeholder"):
                check_language(set(), set(), {key})

    def test_module_and_inventory_guards(self):
        base = ROOT / "src/main/java" / PACKAGE / "feature/advanced"
        schedule, state = (code(base / f"{name}.java") for name in ("BatchSchedule", "AdvancedState"))
        check_upgrades(schedule, state)
        for key in ("parallel", "speed", "efficiency"):
            with self.subTest(key=key), self.assertRaises(ValueError):
                check_upgrades(schedule.replace(key + "<=2", key + "<=3"), state)
        with self.assertRaises(ValueError):
            check_upgrades(schedule, state.replace("BANK+slot-LEGACY_BANK", "slot"))

    def test_assembly_requires_placement_approval_before_charging(self):
        source = code(ROOT / "src/main/java" / PACKAGE / "feature/advanced/AssemblyToolItem.java")
        check_assembly_tool(source)
        for call in ("AdvancedAssembly.inspect(", "level.isUnobstructed(", "before.restore()"):
            with self.subTest(missing=call), self.assertRaisesRegex(ValueError, "missing"):
                check_assembly_tool(source.replace(call, ""))
        debit = "inventory.removeItem(slot,1)"
        with self.assertRaisesRegex(ValueError, "after placement approval"):
            check_assembly_tool(debit + ";" + source.replace(debit, ""))

    def test_constant_pool_references(self):
        common = "feature/advanced/AdvancedMachine"
        client = "client/advanced/AdvancedModel"
        sources = {common, client}
        client_api = b"net/minecraft/client/renderer/RenderType"
        old_api = b"blusunrize/immersiveengineering/api/multiblocks/MultiblockHandler"
        check_class(client + ".class", client_api, sources)
        check_class("feature/ieext/common/IeExtRegistration.class", old_api, sources)
        for name, ref in [(common + "$Layout", old_api), (client, old_api), (common, client_api),
                          ("feature/ieext/advanced/AdvancedState", b""),
                          ("compat/jei/CtcJeiPlugin", b"/client/ieext/AdvancedScreen")]:
            with self.subTest(name=name, ref=ref), self.assertRaises(ValueError):
                check_class(name + ".class", ref, sources)


if __name__ == "__main__":
    unittest.main()
