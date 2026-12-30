package com.xnfu.crust_to_cosmos.feature.advanced;

import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.RangedWrapper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.*;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.Status.*;

/** Master-only scheduler. No ingredient or inventory scans while a job consumes power. */
final class AdvancedBatch {
    private AdvancedBatch() {}

    static void tick(AdvancedState state, List<AdvancedRecipe> recipes, boolean enabled) {
        if (state.recipes != recipes) {
            state.recipes = recipes;
            state.changed = true;
        }
        if (!enabled) {
            if (state.status != REDSTONE_DISABLED) state.changed = true;
            state.status = REDSTONE_DISABLED;
            return;
        }

        if (state.job == null) {
            if (!state.changed && !(state.outputChanged && state.status == OUTPUT_FULL)) return;
            state.changed = state.outputChanged = false;
            state.status = IDLE;
            if (empty(state.inventory, 0, BANK)) return;
            for (AdvancedRecipe recipe : recipes) {
                if (recipe.secondary() == state.secondary && start(state, recipe)) break;
            }
            if (state.job == null) return;
        }

        Job job = state.job;
        if (job.progress < job.schedule.ticks()) {
            if (!state.energy.pay(job.schedule.charge(job.progress))) {
                state.status = NO_ENERGY;
                return;
            }
            state.status = RUNNING;
            ++job.progress;
            state.markDirty.run();
            if (job.progress < job.schedule.ticks()) return;
        } else if (state.status == OUTPUT_FULL && !state.outputChanged) return;

        // Hold the complete output list until all products fit, including after reload. Never bill twice.
        state.outputChanged = false;
        if (!fits(state.inventory, job.results)) {
            state.status = OUTPUT_FULL;
            return;
        }
        var outputs = new RangedWrapper(state.inventory, BANK, SLOTS);
        for (ItemStack stack : job.results) ItemHandlerHelper.insertItemStacked(outputs, stack, false);
        state.job = null;
        state.changed = true;
        state.status = IDLE;
        state.markDirty.run();
    }

    static boolean empty(ItemStackHandler inv, int from, int to) {
        for (int i = from; i < to; ++i) if (!inv.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    private static boolean fits(ItemStackHandler inventory, List<ItemStack> results) {
        // Run the same merge-first insertion on a private copy. Count every co-product together.
        var trial = new ItemStackHandler(BANK);
        for (int i = 0; i < BANK; i++) trial.setStackInSlot(i, inventory.getStackInSlot(BANK + i).copy());
        for (var result : results) {
            if (!ItemHandlerHelper.insertItemStacked(trial, result.copy(), false).isEmpty()) return false;
        }
        return true;
    }

    private static int available(ItemStackHandler inv, List<SizedIngredient> inputs, int limit) {
        // One ingredient cannot compete with another for a slot. Count it once, including
        // split stacks. Keep the original ordered reservation simulation for overlapping inputs.
        if (inputs.size() == 1) {
            var input = inputs.getFirst();
            long total = 0;
            for (int i = 0; i < BANK; i++) {
                var stack = inv.getStackInSlot(i);
                if (stack.isEmpty() || !input.ingredient().test(stack)) continue;
                total += stack.getCount();
                if (total >= (long) input.count() * limit) return limit;
            }
            return (int) (total / input.count());
        }
        int[] remaining = new int[BANK];
        return BatchSchedule.largestFitting(limit, count -> {
            for (int i = 0; i < BANK; i++) remaining[i] = inv.getStackInSlot(i).getCount();
            for (var input : inputs) {
                int needed = count * input.count();
                for (int i = 0; i < BANK && needed > 0; i++) {
                    if (remaining[i] == 0 || !input.ingredient().test(inv.getStackInSlot(i))) continue;
                    int taken = Math.min(remaining[i], needed);
                    needed -= taken;
                    remaining[i] -= taken;
                }
                if (needed > 0) return false;
            }
            return true;
        });
    }

    private static boolean start(AdvancedState state, AdvancedRecipe recipe) {
        var inv = state.inventory;
        var unit = BatchSchedule.upgraded(recipe.time(), recipe.energy(),
                state.parallelUpgrades, state.speedUpgrades, state.efficiencyUpgrades);
        int limit = unit.limit();
        var liquid = recipe.fluidInput().orElse(null);
        if (liquid != null) {
            if (!liquid.test(state.tank.getFluid())) return false;
            limit = Math.min(limit, state.tank.getFluidAmount() / liquid.amount());
        }
        int available = available(inv, recipe.inputs(), limit);
        if (available == 0) return false;
        // Only the simulator sees aggregate counts. Split to legal stacks once for the selected batch.
        List<ItemStack> totals = recipe.outputs().stream().map(ItemStack::copy).toList();
        int count = BatchSchedule.largestFitting(available, candidate -> {
            for (int i = 0; i < totals.size(); i++) {
                totals.get(i).setCount(candidate * recipe.outputs().get(i).getCount());
            }
            return fits(inv, totals);
        });
        if (count == 0) {
            state.status = OUTPUT_FULL;
            return false;
        }
        List<ItemStack> results = new ArrayList<>();
        for (var stack : recipe.outputs()) {
            int total = stack.getCount() * count;
            while (total > 0) {
                int amount = Math.min(total, stack.getMaxStackSize());
                results.add(stack.copyWithCount(amount));
                total -= amount;
            }
        }
        // Match the same greedy order as available. Keep actual components for dismantling.
        List<ItemStack> reserved = new ArrayList<>();
        for (SizedIngredient item : recipe.inputs()) {
            int remaining = item.count() * count;
            for (int i = 0; i < BANK && remaining > 0; i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (stack.isEmpty() || !item.ingredient().test(stack)) continue;
                ItemStack taken = inv.extractItem(i, remaining, false);
                remaining -= taken.getCount();
                reserved.add(taken);
            }
        }
        if (liquid != null) state.tank.drain(liquid.amount() * count, IFluidHandler.FluidAction.EXECUTE);
        var schedule = unit.batch(count);
        state.job = new Job(schedule, reserved, results);
        state.markDirty.run();
        return true;
    }
}
