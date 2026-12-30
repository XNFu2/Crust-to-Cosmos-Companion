package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.*;

/** Server work is independent of the number of shell blocks, including when power is insufficient. */
final class AdvancedLogic {
    private final Map<RecipeManager, List<AdvancedRecipe>> recipes = new WeakHashMap<>();

    // Direct power comes from an adjacent block, conducted power from one further out.
    // The 24 positions at Manhattan distances 1 and 2 cover both. Read the loaded
    // chunks afresh. Only normal air and our non-emitting shell may skip the vanilla query.
    private record SignalArea(ChunkPos chunk, BlockPos[] positions) {
        static SignalArea[] around(BlockPos center) {
            var groups = new LinkedHashMap<ChunkPos, List<BlockPos>>();
            for (var cursor : BlockPos.withinManhattan(center, 2, 2, 2)) {
                int distance = cursor.distManhattan(center);
                if (distance > 2) break;
                if (distance != 0) groups.computeIfAbsent(new ChunkPos(cursor), key -> new ArrayList<>())
                        .add(cursor.immutable());
            }
            var areas = new SignalArea[groups.size()];
            int i = 0;
            for (var entry : groups.entrySet())
                areas[i++] = new SignalArea(entry.getKey(), entry.getValue().toArray(BlockPos[]::new));
            return areas;
        }

        boolean inert(Level level) {
            var loaded = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
            if (loaded == null) return false;
            for (var pos : positions) {
                var block = loaded.getBlockState(pos).getBlock();
                if (block != Blocks.AIR && !(block instanceof AdvancedPartBlock)) return false;
            }
            return true;
        }
    }

    // This is owned by a single master. A reload or turn can change its plan.
    static final class Wiring {
        final AdvancedMachine.Layout layout;
        final Rotation rotation;
        final BlockPos redstone, gauge, outlet;
        private final BlockPos front;
        private final Direction outward;
        final BlockPos[] bays;
        private final SignalArea[] signalAreas;

        boolean powered(Level level) {
            // Check the exposed face first. Positive direct power is conclusive, even
            // on conductors. Never assume an unpowered front rules out other inputs.
            var chunk = level.getChunkSource().getChunkNow(front.getX() >> 4, front.getZ() >> 4);
            if (chunk != null) {
                var source = chunk.getBlockState(front);
                if (source.isSignalSource() && source.getSignal(level, front, outward) > 0) return true;
            }
            for (var area : signalAreas) if (!area.inert(level)) return level.hasNeighborSignal(redstone);
            return false;
        }

        Wiring(AdvancedMachine.Layout layout, Rotation rotation, BlockPos anchor) {
            this.layout = layout;
            this.rotation = rotation;
            redstone = layout.world(anchor, layout.redstonePos(), rotation);
            outward = rotation.rotate(layout.getVisualFacing(layout.redstonePos()));
            front = redstone.relative(outward);
            signalAreas = SignalArea.around(redstone);
            gauge = layout.world(anchor, layout.comparatorPos(), rotation);
            outlet = layout.world(anchor, layout.output, rotation);
            var locals = AdvancedSocket.bays(layout);
            bays = new BlockPos[locals.size()];
            for (int i = 0; i < bays.length; ++i) bays[i] = layout.world(anchor, locals.get(i), rotation);
        }
    }

    void tickServer(Level level, AdvancedBlockEntity master) {
        var machine = master.machine();
        var layout = master.layout();
        var rotation = master.rotation();
        var state = master.state();
        var wiring = state.wiring;
        if (wiring == null || wiring.layout != layout || wiring.rotation != rotation)
            state.wiring = wiring = new Wiring(layout, rotation, master.getBlockPos());
        ++state.tick;
        if (state.export && state.tick % 10 == 0 && !AdvancedBatch.empty(state.inventory, BANK, SLOTS)) {
            push(level, master, wiring.outlet);
            for (var bay : wiring.bays) {
                if (AdvancedBatch.empty(state.inventory, BANK, SLOTS)) break;
                push(level, master, bay);
            }
        }
        var manager = level.getRecipeManager();
        var entries = recipes.get(manager);
        if (entries == null) {
            entries = manager.getAllRecipesFor(machine.type()).stream()
                    .sorted(Comparator.comparing(RecipeHolder::id)).map(RecipeHolder::value).toList();
            recipes.put(manager, entries);
        }
        var redstone = wiring.redstone;
        boolean enabled = level.hasChunkAt(redstone) && level.getBlockEntity(redstone) instanceof AdvancedBlockEntity port
                && port.isSwitchFor(master) && wiring.powered(level) == state.inverted;
        AdvancedBatch.tick(state, entries, enabled);
        int signal = state.signal();
        if (state.lastStatus != state.status || state.lastSignal != signal) {
            if (state.lastSignal != signal) {
                var gauge = wiring.gauge;
                if (level.hasChunkAt(gauge)) level.updateNeighbourForOutputSignal(gauge, machine.block());
            }
            state.lastSignal = signal;
            state.lastStatus = state.status;
            master.sync();
        }
    }

    private static void push(Level level, AdvancedBlockEntity master, BlockPos port) {
        if (!level.hasChunkAt(port) || !(level.getBlockEntity(port) instanceof AdvancedBlockEntity part)
                || !part.hasPort(master.layout().output) || part.master() != master) return;
        var side = part.portFace();
        var neighbor = port.relative(side);
        if (!level.hasChunkAt(neighbor)) return;
        var target = level.getCapability(Capabilities.ItemHandler.BLOCK, neighbor, side.getOpposite());
        if (target == null) return;
        var inventory = master.state().inventory;
        for (int slot = BANK; slot < SLOTS; slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            int before = stack.getCount();
            int left = ItemHandlerHelper.insertItemStacked(target, stack.copy(), false).getCount();
            if (before > left) inventory.extractItem(slot, before - left, false);
        }
    }

    void dropExtraItems(AdvancedState state, Consumer<ItemStack> drop) {
        for (int i = 0; i < SLOTS; i++) {
            var stack = state.inventory.extractItem(i, Integer.MAX_VALUE, false);
            if (!stack.isEmpty()) drop.accept(stack);
        }
        var job = state.job;
        state.job = null;
        if (job != null) (job.progress == job.schedule.ticks() ? job.results : job.reserved).forEach(drop);
    }
}
