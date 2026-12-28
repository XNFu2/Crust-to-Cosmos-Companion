package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.*;

/** Server work is independent of the number of shell blocks, including when power is insufficient. */
final class AdvancedLogic {
    private final Map<RecipeManager, List<AdvancedRecipe>> recipes = new WeakHashMap<>();

    void tickServer(Level level, AdvancedBlockEntity master) {
        var machine = master.machine();
        var layout = machine.layout;
        var rotation = master.rotation();
        var anchor = master.getBlockPos();
        var state = master.state();
        ++state.tick;
        if (state.export && state.tick % 10 == 0 && !AdvancedBatch.empty(state.inventory, BANK, SLOTS)) {
            var side = rotation.rotate(layout.getVisualFacing(layout.output));
            var port = layout.world(anchor, layout.output, rotation);
            var neighbor = port.relative(side);
            if (level.hasChunkAt(port) && level.hasChunkAt(neighbor)) {
                var target = level.getCapability(Capabilities.ItemHandler.BLOCK, neighbor, side.getOpposite());
                if (target != null) for (int slot = BANK; slot < SLOTS; slot++) {
                    var stack = state.inventory.getStackInSlot(slot);
                    if (stack.isEmpty()) continue;
                    int before = stack.getCount();
                    int left = ItemHandlerHelper.insertItemStacked(target, stack.copy(), false).getCount();
                    if (before > left) state.inventory.extractItem(slot, before - left, false);
                }
            }
        }
        var entries = recipes.computeIfAbsent(level.getRecipeManager(), manager ->
                manager.getAllRecipesFor(machine.type()).stream()
                        .sorted(Comparator.comparing(RecipeHolder::id)).map(RecipeHolder::value).toList());
        BlockPos redstone = layout.world(anchor, layout.redstonePos(), rotation);
        boolean enabled = level.hasChunkAt(redstone) && level.getBlockEntity(redstone) instanceof AdvancedBlockEntity port
                && port.master() == master && level.hasNeighborSignal(redstone) == state.inverted;
        AdvancedBatch.tick(state, entries, enabled);
        int signal = state.signal();
        if (state.lastStatus != state.status || state.lastSignal != signal) {
            if (state.lastSignal != signal) {
                var gauge = layout.world(anchor, layout.comparatorPos(), rotation);
                if (level.hasChunkAt(gauge)) level.updateNeighbourForOutputSignal(gauge, machine.block());
            }
            state.lastSignal = signal;
            state.lastStatus = state.status;
            master.sync();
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
