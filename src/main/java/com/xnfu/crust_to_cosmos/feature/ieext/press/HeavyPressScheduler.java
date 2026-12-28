package com.xnfu.crust_to_cosmos.feature.ieext.press;

import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressState.*;

/** Plans one simultaneous stroke. All reservations are local until the plan is committed. */
final class HeavyPressScheduler {
    private final HeavyPressState state;
    private final int[] used = new int[TOTAL_SLOTS];
    private final List<Product> products = new ArrayList<>();
    private final ActiveJob job = new ActiveJob();
    private int emptySlots;
    private boolean blocked;
    private long energy;
    private int duration;

    private HeavyPressScheduler(HeavyPressState state) {
        this.state = state;
        job.parallel = 0;
        for (int i = SLOT_OUT_START; i < SLOT_OUT_END; i++) {
            if (state.inventory.getStackInSlot(i).isEmpty()) emptySlots++;
        }
    }

    static void start(HeavyPressState state, Level level) {
        HeavyPressScheduler plan = new HeavyPressScheduler(state);
        int limit = Math.max(1, CtcServerConfig.HP_MAX_PARALLEL.get());
        List<Station> stations = new ArrayList<>(MOLD_COUNT);
        for (int i = 0; i < MOLD_COUNT; i++) {
            int m = (state.nextStation + i) % MOLD_COUNT;
            if (!state.moldEnabled[m] || (state.lockedMoldSlot >= 0 && state.lockedMoldSlot != m)) continue;
            ItemStack mold = state.inventory.getStackInSlot(m);
            if (!mold.isEmpty()) stations.add(plan.new Station(m, mold));
        }
        // One operation per station per round. A partial final round rotates priority
        // for the next stroke, including when only one item arrives at a time.
        while (!stations.isEmpty() && plan.job.parallel < limit) {
            for (var it = stations.iterator(); it.hasNext() && plan.job.parallel < limit;) {
                if (!it.next().reserveOne(level)) it.remove();
            }
        }
        plan.commit();
    }

    private final class Station {
        private final int index;
        private final ItemStack mold;
        private int source;
        private MetalPressRecipe recipe;

        Station(int index, ItemStack mold) {
            this.index = index;
            this.mold = mold;
            source = SLOT_DEDICATED_START + index;
        }

        boolean reserveOne(Level level) {
            // A failed source cannot gain material or output space within this plan.
            while (source != SLOT_IN_END) {
                ItemStack stack = state.inventory.getStackInSlot(source);
                ItemStack filter = state.moldFilter[index];
                if (stack.getCount() > used[source] && (filter.isEmpty() || ItemStack.isSameItem(stack, filter))) {
                    if (recipe == null) {
                        var holder = MetalPressRecipe.findRecipe(mold, stack, level);
                        if (holder != null) recipe = holder.value();
                    }
                    if (recipe != null && reserveRecipe(stack)) return true;
                }
                source = source >= SLOT_DEDICATED_START ? SLOT_IN_START : source + 1;
                recipe = null;
            }
            return false;
        }

        private boolean reserveRecipe(ItemStack stack) {
            int cost = Math.max(1, recipe.input.getCount());
            if (stack.getCount() - used[source] < cost) return false;
            ItemStack result = recipe.output.get();
            if (result.isEmpty()) return false;
            if (!reserveOutput(result)) {
                blocked = true;
                return false;
            }
            if (job.parallel == 0) {
                job.moldSlot = index;
                job.inputPreview = stack.copyWithCount(1);
                job.moldPreview = mold.copyWithCount(1);
            }
            job.parallel++;
            job.stationMask |= 1 << index;
            used[source] += cost;
            duration = Math.max(duration, recipe.getTotalProcessTime());
            energy += recipe.getTotalProcessEnergy();
            state.nextStation = (index + 1) % MOLD_COUNT;
            return true;
        }
    }

    private static final class Product {
        final ItemStack type;
        int capacity;
        int count;

        Product(ItemStack type) {
            this.type = type;
        }
    }

    private boolean reserveOutput(ItemStack result) {
        Product product = null;
        for (Product existing : products) {
            if (ItemStack.isSameItemSameComponents(existing.type, result)) {
                product = existing;
                break;
            }
        }
        int max = Math.min(result.getMaxStackSize(), state.inventory.getSlotLimit(SLOT_OUT_START));
        if (product == null) {
            product = new Product(result);
            for (int i = SLOT_OUT_START; i < SLOT_OUT_END; i++) {
                ItemStack stack = state.inventory.getStackInSlot(i);
                if (ItemStack.isSameItemSameComponents(stack, result)) {
                    product.capacity += Math.max(0, max - stack.getCount());
                }
            }
        }
        int needed = product.count + result.getCount() - product.capacity;
        int slots = needed > 0 ? Math.ceilDiv(needed, max) : 0;
        if (slots > emptySlots) return false;
        if (product.count == 0) products.add(product);
        emptySlots -= slots;
        product.capacity += slots * max;
        product.count += result.getCount();
        return true;
    }

    private void commit() {
        if (job.parallel == 0) {
            state.status = blocked ? Status.OUTPUT_FULL : Status.IDLE;
            return;
        }
        for (Product p : products) MultiblockInventoryUtils.splitStacks(job.outputs, p.type, p.count);
        double speed = Math.max(0.25, CtcServerConfig.HP_SPEED_MULTIPLIER.get());
        job.totalTicks = Math.max(CtcServerConfig.HP_MIN_PROCESS_TICKS.get(), (int) Math.round(duration / speed));
        long totalFe = Math.max(1L, Math.round(energy * CtcServerConfig.HP_ENERGY_MULTIPLIER.get()));
        job.fePerTick = Math.ceilDiv(totalFe, job.totalTicks);
        for (int slot = SLOT_IN_START; slot < TOTAL_SLOTS; slot++) {
            if (used[slot] > 0) state.inventory.extractItem(slot, used[slot], false);
        }
        state.activeJob = job;
        state.status = state.energy.getLongEnergyStored() >= job.fePerTick ? Status.RUNNING : Status.NO_ENERGY;
    }
}
