package com.xnfu.crust_to_cosmos.scene;

import com.xnfu.crust_to_cosmos.client.advanced.AdvancedPreview;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Synchronous, client-only fixtures in Scene's disposable guide shots. */
final class PreviewChecks {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ClientLevel level;
    private final AdvancedMachine.Layout layout;
    private final BlockPos anchor;
    private final Object guide;
    private final Map<BlockPos, Object> cells;
    private final Map<Object, Object[]> models;
    private final List<Object> ghosts;
    private final Map<BlockPos, BlockState> original = new HashMap<>(), expected = new HashMap<>();
    private final Method refresh, bake;
    private final Field actual, hidden, status, priority, errors, limit;

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        var result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    @SuppressWarnings("unchecked")
    private PreviewChecks(Minecraft mc, AdvancedMachine machine) throws ReflectiveOperationException {
        var type = AdvancedPreview.class;
        guide = field(type, "active").get(null);
        level = mc.level;
        layout = machine.layout;
        anchor = new BlockPos(machine == AdvancedMachine.SEPARATOR ? 40 : 72, -58, 8);
        if (System.getProperty("ctc.test.scene") == null || !mc.isSameThread() || mc.getSingleplayerServer() == null
                || guide == null || field(type, "level").get(guide) != level || field(type, "machine").get(guide) != machine
                || !anchor.equals(field(type, "anchor").get(guide)) || field(type, "rotation").get(guide) != Rotation.NONE
                || level.getBlockState(anchor).getBlock().asItem() != machine.controller())
            throw new AssertionError("Expected isolated south-facing guide " + machine);
        cells = (Map<BlockPos, Object>) field(type, "cells").get(guide);
        models = (Map<Object, Object[]>) field(type, "models").get(guide);
        ghosts = (List<Object>) field(type, "ghosts").get(guide);
        var cell = cells.get(anchor).getClass();
        actual = field(cell, "actual");
        hidden = field(cell, "hiddenFaces");
        status = field(cell, "status");
        priority = field(type, "priorityY");
        errors = field(type, "errors");
        limit = field(type, "moduleLimit");
        refresh = type.getDeclaredMethod("refresh", ItemStack.class);
        bake = type.getDeclaredMethod("bake", cell);
        refresh.setAccessible(true);
        bake.setAccessible(true);
        for (var local : BlockPos.betweenClosed(0, 0, 0, layout.sizeX()-1, layout.sizeY()-1, layout.sizeZ()-1)) {
            var pos = world(local);
            if (!cells.containsKey(pos) || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                    || (!pos.equals(anchor) && !level.getBlockState(pos).isAir()))
                throw new AssertionError("Guide not empty or unloaded at " + pos);
            if (layout.getBlueprint().containsKey(local))
                expected.put(pos, AdvancedSocket.preview(layout, local, Rotation.NONE));
        }
        if (ghosts.size() != expected.size()-1 || models.size() != ghosts.size() || !models.keySet().containsAll(ghosts))
            throw new AssertionError("Cold preview");
    }

    private BlockPos world(BlockPos local) {
        return layout.world(anchor, local, Rotation.NONE);
    }

    private void put(BlockPos pos, BlockState state) {
        if (!expected.containsKey(pos) || pos.equals(anchor)) throw new AssertionError("Unsafe fixture " + pos);
        original.putIfAbsent(pos, level.getBlockState(pos));
        if (level.getBlockState(pos) != state && !level.setBlock(pos, state, FLAGS))
            throw new AssertionError("Fixture failed at " + pos);
    }

    // Derive missing cells and culling from the blueprint and live air, never the cached statuses.
    private int check(BlockPos glass, BlockPos excess) throws ReflectiveOperationException {
        var before = new HashMap<>(models);
        refresh.invoke(guide, ItemStack.EMPTY);
        var missing = new HashMap<>(expected);
        missing.keySet().removeIf(p -> !level.getBlockState(p).isAir());
        int lowest = missing.keySet().stream().mapToInt(BlockPos::getY).min().orElseThrow();
        var wrong = excess == null ? List.of() : List.of(cells.get(excess));
        if (priority.getInt(guide) != lowest || !wrong.equals(errors.get(guide)) || limit.getBoolean(guide) != (excess != null))
            throw new AssertionError("Expected lowest=" + lowest + " excess=" + excess);
        var remaining = new HashSet<>(ghosts);
        int misses = 0;
        for (var entry : cells.entrySet()) {
            var pos = entry.getKey();
            var cell = entry.getValue();
            String wanted = !expected.containsKey(pos) ? "EMPTY" : missing.containsKey(pos) ? "MISSING"
                    : pos.equals(excess) ? "WRONG" : "BUILT";
            if (actual.get(cell) != level.getBlockState(pos) || !wanted.equals(status.get(cell).toString()))
                throw new AssertionError("Expected " + wanted + " at " + pos);
            if (!missing.containsKey(pos)) continue;
            int mask = 0;
            for (var dir : Direction.values()) {
                if (dir == Direction.UP && pos.getY() == lowest) continue;
                if (missing.get(pos.relative(dir)) == missing.get(pos)) mask |= 1 << dir.ordinal();
            }
            if (!remaining.remove(cell) || hidden.getInt(cell) != mask)
                throw new AssertionError("Expected ghost mask " + mask + " at " + pos);
            if (glass != null && pos.distSqr(glass) > 3 && models.get(cell) != before.get(cell))
                throw new AssertionError("Remote eviction at " + pos);
            if (models.get(cell) == null) {
                models.put(cell, (Object[]) bake.invoke(guide, cell));
                misses++;
            }
        }
        if (!remaining.isEmpty() || ghosts.size() != missing.size() || models.size() != missing.size()
                || glass != null && (misses == 0 || misses > 27))
            throw new AssertionError("Ghost/cache mismatch, misses=" + misses);
        return misses;
    }

    static String verify(Minecraft mc, AdvancedMachine machine) throws ReflectiveOperationException {
        var test = new PreviewChecks(mc, machine);
        var layout = test.layout;
        var glass = layout.getBlueprint().entrySet().stream()
                .filter(e -> e.getValue().getPath().equals("containment_glass")).findFirst().orElseThrow().getKey();
        var pos = test.world(glass);
        var floor = layout.getBlueprint().keySet().stream().filter(p -> p.getY() == 0).toList();
        var bays = AdvancedSocket.bays(layout).stream().map(test::world).toList();
        var speed = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(
                "crust_to_cosmos", "speed_module")).orElseThrow().defaultBlockState();
        try {
            test.check(null, null);
            test.put(pos, layout.getTemplateState(glass));
            int put = test.check(pos, null);
            test.put(pos, test.original.get(pos));
            int remove = test.check(pos, null);
            for (var local : floor) test.put(test.world(local), layout.getTemplateState(local));
            test.check(null, null);
            for (var local : floor) test.put(test.world(local), test.original.get(test.world(local)));
            test.check(null, null);
            // Place both front modules first, then an earlier cell in the template scan.
            test.put(bays.get(0), speed);
            test.put(bays.get(1), speed);
            test.check(null, null);
            test.put(bays.get(2), speed);
            test.check(null, bays.get(2));
            test.put(bays.get(0), test.original.get(bays.get(0)));
            test.check(null, null);
            test.put(bays.get(3), speed);
            test.check(null, bays.get(3));
            test.put(bays.get(1), test.original.get(bays.get(1)));
            test.check(null, null);
            return "preview checks " + machine + " glass misses=" + put + "/" + remove
                    + " remote cache, actual, hidden faces, priority and module recovery passed\n";
        } finally {
            BlockPos failed = null;
            for (var entry : test.original.entrySet()) {
                var at = entry.getKey();
                if (test.level.getBlockState(at) != entry.getValue()) test.level.setBlock(at, entry.getValue(), FLAGS);
                if (test.level.getBlockState(at) != entry.getValue()) failed = at;
            }
            if (failed != null) throw new AssertionError("Could not restore guide at " + failed);
            test.refresh.invoke(test.guide, mc.player.getMainHandItem());
            for (var ghost : test.ghosts)
                if (test.models.get(ghost) == null) test.models.put(ghost, (Object[]) test.bake.invoke(test.guide, ghost));
        }
    }
}
