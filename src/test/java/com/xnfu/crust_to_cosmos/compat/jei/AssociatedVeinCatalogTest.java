package com.xnfu.crust_to_cosmos.compat.jei;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AssociatedVeinCatalogTest {
    @TempDir
    Path dataRoot;

    private void put(String relative, String json) throws IOException {
        Path path = dataRoot.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, json);
    }

    @Test
    void loadsConfiguredPlacedAndBiomeModifierDefinitions() throws IOException {
        put("crust_to_cosmos/worldgen/configured_feature/veins/demo.json", """
                {
                  "type": "crust_to_cosmos:ig_associated_vein",
                  "config": {
                    "dimension": "minecraft:overworld",
                    "pattern": "BANDED",
                    "size": 12,
                    "half_height": 7,
                    "density": 0.18,
                    "hosts": [
                      {"host": "minecraft:stone", "ores": [
                        {"block": "minecraft:coal_ore", "weight": 43},
                        {"block": "actuallyadditions:black_quartz_ore", "weight": 15}
                      ]},
                      {"host": "minecraft:deepslate", "ores": [
                        {"block": "minecraft:deepslate_coal_ore", "weight": 20}
                      ]}
                    ]
                  }
                }
                """);
        put("crust_to_cosmos/worldgen/placed_feature/veins/demo.json", """
                {
                  "feature": "crust_to_cosmos:veins/demo",
                  "placement": [
                    {"type": "minecraft:rarity_filter", "chance": 14},
                    {"type": "minecraft:in_square"},
                    {"type": "minecraft:height_range", "height": {
                      "type": "minecraft:uniform",
                      "min_inclusive": {"absolute": -20},
                      "max_inclusive": {"absolute": 40}
                    }},
                    {"type": "minecraft:biome"}
                  ]
                }
                """);
        put("othermod/neoforge/biome_modifier/veins/demo.json", """
                {
                  "type": "neoforge:add_features",
                  "biomes": ["minecraft:plains", "minecraft:desert"],
                  "features": "crust_to_cosmos:veins/demo",
                  "step": "underground_decoration"
                }
                """);
        // Unrelated feature types and unplaced features must not leak into the category.
        put("crust_to_cosmos/worldgen/configured_feature/veins/node.json",
                "{\"type\":\"oritech:resource_node\",\"config\":{}}");
        put("crust_to_cosmos/worldgen/placed_feature/veins/node.json",
                "{\"feature\":\"crust_to_cosmos:veins/node\",\"placement\":[]}");

        List<AssociatedVeinInfo> veins = AssociatedVeinCatalog.load(dataRoot);
        assertEquals(1, veins.size());
        AssociatedVeinInfo vein = veins.get(0);
        assertEquals("crust_to_cosmos:veins/demo", vein.id());
        assertEquals("demo", vein.name());
        assertEquals("minecraft:overworld", vein.dimension());
        assertEquals("BANDED", vein.pattern());
        assertEquals(12, vein.size());
        assertEquals(7, vein.halfHeight());
        assertEquals(0.18, vein.density(), 1e-9);
        assertEquals(14, vein.rarityChance());
        assertEquals(AssociatedVeinInfo.HeightKind.ABSOLUTE, vein.height().kind());
        assertEquals(-20, vein.height().min());
        assertEquals(40, vein.height().max());

        assertEquals(2, vein.hosts().size());
        AssociatedVeinInfo.Host stone = vein.hosts().get(0);
        assertEquals("minecraft:stone", stone.block());
        assertEquals(2, stone.ores().size());
        assertEquals(43, stone.ores().get(0).weight());
        assertEquals("actuallyadditions:black_quartz_ore", stone.ores().get(1).block());
        assertEquals(58, stone.totalWeight());
        assertEquals(20, vein.hosts().get(1).totalWeight());

        assertEquals(List.of("minecraft:plains", "minecraft:desert"), vein.biomes());
        assertEquals("underground_decoration", vein.step());
        assertEquals("othermod:veins/demo", vein.modifierId());
    }

    @Test
    void parsesHeightmapRandomOffsetAndSkipsNonPositiveWeights() throws IOException {
        put("crust_to_cosmos/worldgen/configured_feature/veins/shallow.json", """
                {
                  "type": "crust_to_cosmos:ig_associated_vein",
                  "config": {
                    "dimension": "minecraft:overworld",
                    "pattern": "TUBE",
                    "size": 24,
                    "half_height": 5,
                    "density": 0.16,
                    "hosts": [{"host": "minecraft:stone", "ores": [
                      {"block": "immersivegeology:minecraft_poor_ore_block_hematite_stone", "weight": 44},
                      {"block": "minecraft:coal_ore", "weight": 0}
                    ]}]
                  }
                }
                """);
        put("crust_to_cosmos/worldgen/placed_feature/veins/shallow.json", """
                {
                  "feature": "crust_to_cosmos:veins/shallow",
                  "placement": [
                    {"type": "minecraft:rarity_filter", "chance": 32},
                    {"type": "minecraft:in_square"},
                    {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR_WG"},
                    {"type": "minecraft:random_offset", "xz_spread": 0, "y_spread": {
                      "type": "minecraft:uniform", "min_inclusive": -16, "max_inclusive": -12
                    }},
                    {"type": "minecraft:biome"}
                  ]
                }
                """);

        List<AssociatedVeinInfo> veins = AssociatedVeinCatalog.load(dataRoot);
        assertEquals(1, veins.size());
        AssociatedVeinInfo vein = veins.get(0);
        assertEquals(AssociatedVeinInfo.HeightKind.HEIGHTMAP_OFFSET, vein.height().kind());
        assertEquals("OCEAN_FLOOR_WG", vein.height().heightmap());
        assertEquals(-16, vein.height().min());
        assertEquals(-12, vein.height().max());
        assertEquals(1, vein.hosts().get(0).ores().size());
        assertEquals(44, vein.hosts().get(0).totalWeight());
        assertTrue(vein.biomes().isEmpty());
        assertEquals("", vein.step());
    }

    @Test
    void missingRootAndMalformedFilesYieldEmptyCatalog() throws IOException {
        assertTrue(AssociatedVeinCatalog.load(dataRoot.resolve("absent")).isEmpty());
        put("crust_to_cosmos/worldgen/placed_feature/veins/broken.json", "{ not json");
        put("crust_to_cosmos/worldgen/configured_feature/veins/empty.json",
                "{\"type\":\"crust_to_cosmos:ig_associated_vein\",\"config\":{}}");
        assertNotNull(AssociatedVeinCatalog.load(dataRoot));
        assertTrue(AssociatedVeinCatalog.load(dataRoot).isEmpty());
    }

    @Test
    void sortsEntriesByPlacedFeatureId() throws IOException {
        put("crust_to_cosmos/worldgen/configured_feature/veins/b.json", """
                {"type":"crust_to_cosmos:ig_associated_vein","config":{"dimension":"minecraft:the_end",
                 "pattern":"TUBE","size":20,"half_height":6,"density":0.19,
                 "hosts":[{"host":"minecraft:end_stone","ores":[{"block":"rftoolsbase:dimensionalshard_end","weight":21}]}]}}
                """);
        put("crust_to_cosmos/worldgen/placed_feature/veins/b.json",
                "{\"feature\":\"crust_to_cosmos:veins/b\",\"placement\":[{\"type\":\"minecraft:rarity_filter\",\"chance\":19}]}");
        put("crust_to_cosmos/worldgen/configured_feature/veins/a.json", """
                {"type":"crust_to_cosmos:ig_associated_vein","config":{"dimension":"minecraft:the_end",
                 "pattern":"TUBE","size":20,"half_height":6,"density":0.19,
                 "hosts":[{"host":"minecraft:end_stone","ores":[{"block":"rftoolsbase:dimensionalshard_end","weight":21}]}]}}
                """);
        put("crust_to_cosmos/worldgen/placed_feature/veins/a.json",
                "{\"feature\":\"crust_to_cosmos:veins/a\",\"placement\":[{\"type\":\"minecraft:rarity_filter\",\"chance\":19}]}");
        assertEquals(List.of("crust_to_cosmos:veins/a", "crust_to_cosmos:veins/b"),
                AssociatedVeinCatalog.load(dataRoot).stream().map(AssociatedVeinInfo::id).toList());
    }

    @Test
    void realModpackDataPackParsesAllElevenAssociatedVeinsWhenProvided() {
        String real = System.getProperty("ctc.realVeinData");
        if (real == null || real.isBlank()) real = System.getenv("CTC_REAL_VEIN_DATA");
        assumeTrue(real != null && !real.isBlank(), "set CTC_REAL_VEIN_DATA=<minecraft/kubejs/data> to check live data");
        List<AssociatedVeinInfo> veins = AssociatedVeinCatalog.load(Path.of(real));
        assertEquals(11, veins.size());
        for (AssociatedVeinInfo vein : veins) {
            assertTrue(vein.id().startsWith("crust_to_cosmos:veins/"), vein.id());
            assertTrue(vein.rarityChance() > 0, vein.id() + " rarity");
            assertTrue(vein.height().kind() != AssociatedVeinInfo.HeightKind.UNKNOWN, vein.id() + " height");
            assertTrue(!vein.hosts().isEmpty(), vein.id() + " hosts");
            assertTrue(!vein.biomes().isEmpty(), vein.id() + " biomes");
            assertEquals("underground_decoration", vein.step(), vein.id() + " step");
            for (AssociatedVeinInfo.Host host : vein.hosts()) {
                assertTrue(host.totalWeight() > 0 && host.totalWeight() <= 100, vein.id() + "/" + host.block());
            }
        }
        assertTrue(veins.stream().anyMatch(v -> v.id().equals("crust_to_cosmos:veins/weathered_contact")
                && v.height().kind() == AssociatedVeinInfo.HeightKind.HEIGHTMAP_OFFSET
                && "OCEAN_FLOOR_WG".equals(v.height().heightmap())
                && v.height().min() == -16 && v.height().max() == -12));
    }
}
