"""python -B tools/test_check_advanced.py — read-only negative controls, in-memory changes only."""
import unittest

import nbtlib

from advanced.contracts import check_assembly_tool, check_class, code
from advanced.geometry import blueprint, fittings, mesh
from check_advanced import ASSETS, DATA, MACHINES, MOD, PACKAGE, RES, ROOT, read


class GeometryTests(unittest.TestCase):
    name = "plasma_refining_tower"

    def setUp(self):
        size, controller, self.light, parts = MACHINES[self.name]
        self.size = size
        self.ports = fittings(*size[:2], controller)
        self.materials = {f"{MOD}:{k}": v for k, v in parts.items()}
        self.materials[f"{MOD}:{controller}"] = 1
        self.template = nbtlib.load(RES / f"{DATA}/structure/multiblocks/{self.name}.nbt")
        self.block = read(f"{ASSETS}/models/block/{self.name}.json")

    def layout(self):
        return blueprint(self.template, self.size, self.materials, self.ports)

    def render_check(self):
        cells, volume = self.layout()
        return mesh(self.block, self.name, self.size, cells, self.light, volume, self.ports)

    def test_fully_enclosed_cells_need_no_faces(self):
        self.assertIn(self.light, self.render_check())

    def test_wrong_port_direction(self):
        inlet = next(b for b in self.template["blocks"] if b.get("ctc_role") == "PORT_INPUT_ITEM")
        inlet["ctc_face"] = nbtlib.String("east")
        with self.assertRaisesRegex(ValueError, "Misplaced"):
            self.layout()

    def test_non_local_palette(self):
        self.template["palette"][0]["Name"] = nbtlib.String("immersiveengineering:heavy_engineering")
        with self.assertRaisesRegex(ValueError, "palette"):
            self.layout()

    def test_missing_surface(self):
        self.block["parts"][0]["faces"].pop()
        with self.assertRaisesRegex(ValueError, "Missing surfaces"):
            self.render_check()

    def test_duplicate_surface(self):
        faces = self.block["parts"][0]["faces"]
        faces.append(faces[0])
        with self.assertRaisesRegex(ValueError, "duplicate face"):
            self.render_check()

    def test_bad_uv(self):
        self.block["parts"][0]["faces"][0][8] = 16
        with self.assertRaisesRegex(ValueError, "UV"):
            self.render_check()

    def test_wrong_loader(self):
        self.block["loader"] = MOD + ":multiblock_part"
        with self.assertRaisesRegex(ValueError, "header"):
            self.render_check()


class DependencyTests(unittest.TestCase):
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
