package com.xnfu.crust_to_cosmos.scene;

import com.xnfu.crust_to_cosmos.client.advanced.SurfaceView;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.IntFunction;

/** Read client-baked CTC faces against a virtual neighbourhood, never the player's blocks. */
final class SurfaceProbe {
    private static final String MOD = "crust_to_cosmos";
    private static final String[] MATERIALS = {"advanced_casing", "containment_glass", "core_frame",
            "field_winding", "torch_insulator"};

    // Packed slots in Fusion 1.3.20 FULL. The only transparent subimage is the window centre.
    private static final java.util.List<Integer> FULL = java.util.List.of(
            0, 2, 10, 8, 6, 12, 7, 14, 4, 38, 110, 76, 3, 9, 11, 13,
            5, 55, 255, 205, 23, 46, 39, 78, 1, 19, 155, 137, 139, 77, 27, 141,
            95, 15, 63, 111, 47, 79, 223, 191, 175, -1, 159, 207, 31, 143, 239, 127);

    static String verify(Minecraft mc) {
        boolean connected = ModList.get().isLoaded("fusion");
        for (String name : MATERIALS) {
            var state = block(name);
            String detail = switch (name) {
                case "field_winding", "torch_insulator" -> "core";
                default -> null;
            };
            var special = detail == null ? null : with(state, state.getBlock().getStateDefinition().getProperty("detail"), detail);
            for (Direction face : Direction.values()) {
                boolean cap = face.getAxis() == Direction.Axis.Y && "core".equals(detail);
                String texture = MOD + ":block/" + (connected ? "connected/" : "") + name + (cap ? "_top" : "");
                checkFace(mc, state, special, face, texture, connected);
            }
        }
        int pairs = checkPanels(mc, connected);
        return "CTC surfaces: 5 materials x 6 faces x 256 neighbourhoods, "
                + (connected ? "47 distinct tiles/face" : "static base sprites")
                + ", " + pairs + " panel neighbours, occlusion, removal and core boundaries passed\n";
    }

    /** The same unformed south face before assembly and after dismantling. */
    static String verifyLoose(Minecraft mc, AdvancedMachine machine, BlockPos anchor) {
        boolean connected = ModList.get().isLoaded("fusion");
        String controller = machine == AdvancedMachine.SEPARATOR ? "electromagnetic_controller" : "plasma_controller";
        // A A controller A A / A port A port A. Only the two outer pairs of plain casings join.
        boolean separator = machine == AdvancedMachine.SEPARATOR;
        consoleFace(mc, anchor.west(), Direction.SOUTH, "advanced_casing", 8, connected);
        consoleFace(mc, anchor, Direction.SOUTH, controller, 0, connected);
        consoleFace(mc, anchor.east(), Direction.SOUTH, "advanced_casing", 2, connected);
        consoleFace(mc, anchor.west().below(), Direction.SOUTH, separator ? "flux_feed" : "flux_fluid", 0, connected);
        consoleFace(mc, anchor.below(), Direction.SOUTH, "advanced_casing", 0, connected);
        consoleFace(mc, anchor.east().below(), Direction.SOUTH, separator ? "flux_eject" : "flux_power", 0, connected);
        consoleFace(mc, anchor, Direction.UP, "flux_lid", 0, connected);
        return "loose console " + machine + " at " + anchor + ": 6 fronts and 1 cap passed\n";
    }

    /** Scene's south-facing, formed machines before and after swapping both front bays. */
    static String verifyConsole(Minecraft mc, AdvancedMachine machine, BlockPos anchor, boolean ports) {
        boolean connected = ModList.get().isLoaded("fusion");
        boolean separator = machine == AdvancedMachine.SEPARATOR;
        String controller = separator ? "electromagnetic_controller" : "plasma_controller";
        String[] upper = {"flux_switch", controller, "flux_gauge"};
        String[] lower = !ports ? new String[]{"speed_module", "advanced_casing", "flux_bay"}
                : separator ? new String[]{"flux_feed", "advanced_casing", "flux_eject"}
                            : new String[]{"flux_fluid", "advanced_casing", "flux_power"};
        // Both templates continue the two front rows to x +/-2. No titanium above
        // or below: E/S/W + SE/SW = 110, N/E/W + NE/NW = 155 (face-local).
        // From above, the separator's rear strip is F A A A F under non-occluding
        // glass. The tower has ceramic behind the lip, leaving only E/W = 10.
        int[] caps = separator ? new int[]{27, 155, 139} : new int[]{10, 10, 10};
        for (int i = 0; i < 3; i++) {
            var pos = anchor.offset(i - 1, 0, 0);
            consoleFace(mc, pos, Direction.SOUTH, upper[i], 110, connected);
            consoleFace(mc, pos.below(), Direction.SOUTH, lower[i], 155, connected);
            consoleFace(mc, pos, Direction.UP, i == 1 ? "flux_lid" : "advanced_casing", caps[i], connected);
        }
        return "formed console " + machine + (ports ? " ports" : " bays") + " at " + anchor + ": 6 fronts and 3 caps passed\n";
    }

    private static void consoleFace(Minecraft mc, BlockPos pos, Direction face, String texture,
                                    int mask, boolean connected) {
        var level = mc.level;
        var state = level.getBlockState(pos);
        if (!level.getBlockState(pos.relative(face)).isAir())
            throw new AssertionError("Obstructed console " + pos + " " + face);
        var model = mc.getBlockRenderer().getBlockModel(state);
        var data = model.getModelData(level, pos, state, ModelData.EMPTY);
        var quads = model.getQuads(state, face, RandomSource.create(42), data, null);
        int slot = FULL.indexOf(mask);
        if (slot < 0) throw new AssertionError("Invalid console mask " + mask);
        String expected = MOD + ":block/" + (connected ? "connected/" : "") + texture
                + (connected && slot > 0 ? "_sub_texture_" + (slot + 1) : "");
        String actual = quads.size() == 1 ? quads.getFirst().getSprite().contents().name().toString()
                : quads.size() + " quads";
        if (!expected.equals(actual))
            throw new AssertionError("Console " + pos + " " + face + " " + state + " mask " + mask
                    + " expected " + expected + " got " + actual);
    }

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(MOD, name))
                .orElseThrow().defaultBlockState();
    }

    private static BlockState property(BlockState state, String key, String value) {
        return with(state, state.getBlock().getStateDefinition().getProperty(key), value);
    }

    private record Panel(BlockState state, BlockState display, String assembly, String side, String cap) {
        Panel(String name, String detail, String assembly, String side) {
            this(property(property(block(name), "detail", detail), "assembly", assembly), null, assembly, side,
                    name.equals("advanced_casing") ? name : side.equals("flux_power") ? side : "flux_lid");
        }

        Panel(String actual, String icon, String assembly) {
            this(block(actual), block(icon), assembly, icon, "flux_lid");
        }

        boolean casing() {
            return side.equals("advanced_casing");
        }
    }

    private static int checkPanels(Minecraft mc, boolean connected) {
        var panels = new ArrayList<Panel>();
        for (String assembly : new String[]{"none", "separator", "tower"}) {
            for (String name : new String[]{"advanced_casing", "flux_port", "parallel_module", "speed_module", "efficiency_module"})
                panels.add(new Panel(name, "plain", assembly, name));
            for (String detail : new String[]{"switch", "gauge", "bay"})
                panels.add(new Panel("advanced_casing", detail, assembly, "flux_" + detail));
            for (String detail : new String[]{"feed", "eject", "fluid", "power"})
                panels.add(new Panel("flux_port", detail, assembly, "flux_" + detail));
            panels.add(new Panel("item_inlet", "plain", assembly, "flux_feed"));
            panels.add(new Panel("item_outlet", "plain", assembly, "flux_eject"));
            panels.add(new Panel("fluid_inlet", "plain", assembly, "flux_fluid"));
            panels.add(new Panel("energy_inlet", "plain", assembly, "flux_power"));
        }
        // Controllers have no assembly property. Mirror AdvancedModel's display delegation
        // while leaving the actual master at the origin for Fusion's world lookup.
        panels.add(new Panel("electromagnetic_controller", "electromagnetic_controller", "none"));
        panels.add(new Panel("plasma_controller", "plasma_controller", "none"));
        panels.add(new Panel("electromagnetic_separator", "electromagnetic_controller", "separator"));
        panels.add(new Panel("plasma_refining_tower", "plasma_controller", "tower"));
        int pairs = 0;
        for (Panel panel : panels) {
            for (Direction face : Direction.values()) {
                String texture = MOD + ":block/" + (connected ? "connected/" : "")
                        + (face.getAxis() == Direction.Axis.Y ? panel.cap : panel.side);
                Map<BlockPos, BlockState> cells = new HashMap<>();
                var sample = sampler(mc, panel.state, panel.display == null ? panel.state : panel.display,
                        face, texture, connected, cells);
                String isolated = sample.apply(0);
                var edge = BlockPos.ZERO.relative(firstEdge(face));
                // All ordered pairs on north. Check both directions against casing on every face.
                for (Panel other : panels) {
                    if (face != Direction.NORTH && !panel.casing() && !other.casing()) continue;
                    cells.put(edge, other.state);
                    boolean joins = panel.assembly.equals(other.assembly)
                            && (!panel.assembly.equals("none") || (panel.casing() && other.casing()));
                    checkJoin(sample, isolated, connected && joins, panel, face, other.state);
                    pairs++;
                }
            }
        }
        return pairs;
    }

    private static void checkJoin(IntFunction<String> sample, String isolated, boolean joins, Panel panel,
                                  Direction face, BlockState neighbour) {
        if (sample.apply(joins ? 1 : 0).equals(isolated) == joins)
            throw new AssertionError(panel.state + " " + face + " expected join=" + joins + " with " + neighbour);
    }

    private static Direction firstEdge(Direction face) {
        return face == Direction.DOWN ? Direction.SOUTH : face == Direction.UP ? Direction.NORTH : Direction.UP;
    }

    private static IntFunction<String> sampler(Minecraft mc, BlockState actual, BlockState state, Direction face,
                                               String texture,
                                               boolean connected, Map<BlockPos, BlockState> cells) {
        var view = new SurfaceView(mc.level, p -> p.equals(BlockPos.ZERO) ? actual : cells.get(p));
        var model = mc.getBlockRenderer().getBlockModel(state);
        String label = actual + " " + texture + " " + face;
        boolean glass = texture.endsWith("containment_glass");
        return key -> {
            int slot = connected ? FULL.indexOf(key) : 0;
            boolean empty = glass && slot == 18;
            var data = model.getModelData(view, BlockPos.ZERO, state, ModelData.EMPTY);
            var quads = model.getQuads(state, face, RandomSource.create(42), data, null);
            if (empty && quads.isEmpty()) return "clear";
            if (quads.size() != 1) throw new AssertionError(label + " neighbours " + cells + " mask " + key + " quad count " + quads.size());
            var quad = quads.getFirst();
            var sprite = quad.getSprite().contents().name();
            int number = slot + (glass && slot > 18 ? 0 : 1);
            String expected = slot == 0 ? texture : texture + "_sub_texture_" + number;
            if (empty || !expected.equals(sprite.toString()))
                throw new AssertionError(label + " neighbours " + cells + " mask " + key + " expected " + expected + " got " + sprite);
            // Snapshot raw UV0 bits before asking for another quad. Block vertices use XYZ, colour, UV0.
            int[] vertices = quad.getVertices();
            var uv = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                int start = i * (vertices.length / 4);
                uv.append(vertices[start + 4]).append(',').append(vertices[start + 5]).append('/');
            }
            return uv.toString();
        };
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return state.setValue(property, property.getValue(value).orElseThrow());
    }

    // Bits 0..3 follow the edges in cyclic order; corner i joins edges i and i+1.
    private static void checkFace(Minecraft mc, BlockState state, BlockState special, Direction face,
                                  String texture, boolean connected) {
        Direction a = firstEdge(face);
        Direction b = switch (face) {
            case NORTH -> Direction.WEST;
            case EAST -> Direction.NORTH;
            case WEST -> Direction.SOUTH;
            default -> Direction.EAST;
        };
        Direction[] edges = {a, b, a.getOpposite(), b.getOpposite()};
        BlockPos[] offsets = new BlockPos[8];
        for (int i = 0; i < 4; i++) {
            offsets[i] = BlockPos.ZERO.relative(edges[i]);
            offsets[i + 4] = offsets[i].relative(edges[(i + 1) % 4]);
        }
        Map<BlockPos, BlockState> cells = new HashMap<>();
        String label = texture + " " + face;
        var sample = sampler(mc, state, state, face, texture, connected, cells);
        Map<Integer, String> tiles = new HashMap<>();
        for (int mask = 0; mask < 256; mask++) {
            cells.clear();
            for (int i = 0; i < 8; i++) if ((mask & (1 << i)) != 0) cells.put(offsets[i], state);
            int key = mask;
            for (int i = 0; i < 4; i++) {
                int pair = (1 << i) | (1 << ((i + 1) % 4));
                if ((mask & pair) != pair) key &= ~(16 << i);
            }
            var uv = sample.apply(key);
            if (key == mask) tiles.put(key, uv);
            else if (!uv.equals(tiles.get(key))) throw new AssertionError(label + " orphan diagonal " + mask);
        }
        int count = new HashSet<>(tiles.values()).size();
        if (tiles.size() != 47 || count != (connected ? 47 : 1))
            throw new AssertionError(label + " distinct UV count " + count);
        cells.clear();
        String isolated = tiles.get(0);
        if (!isolated.equals(sample.apply(0))) throw new AssertionError(label + " stale after removal");
        cells.put(offsets[0], state);
        var front = offsets[0].relative(face);
        cells.put(front, Blocks.STONE.defaultBlockState());
        if (!isolated.equals(sample.apply(0))) throw new AssertionError(label + " opaque obstruction");
        cells.put(front, state);
        if (!isolated.equals(sample.apply(0))) throw new AssertionError(label + " same-material obstruction");
        if (special != null) {
            cells.clear();
            cells.put(offsets[0], special);
            if (!isolated.equals(sample.apply(0))) throw new AssertionError(label + " joined " + special);
        }
    }
}
