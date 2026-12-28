package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import blusunrize.immersiveengineering.api.crafting.BottlingMachineRecipe;
import blusunrize.immersiveengineering.api.crafting.FermenterRecipe;
import blusunrize.immersiveengineering.api.crafting.IERecipeTypes;
import blusunrize.immersiveengineering.api.crafting.MixerRecipe;
import blusunrize.immersiveengineering.api.crafting.RefineryRecipe;
import blusunrize.immersiveengineering.api.crafting.SqueezerRecipe;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;

/**
 * Mode-specific recipe matching, batching (default 32x parallel), and input consumption
 * for the Universal High-Pressure Processor.
 *
 * Fixes:
 * - Splits item outputs into legal {@code maxStackSize} stacks (prevents >64 NBT crashes).
 * - Uses greedy slot-pool matching via {@link MultiblockInventoryUtils#computeMaxItemParallel}
 *   so overlapping ingredients cannot double-count items in the same slot.
 * - Refinery checks every input slot as optional non-consumed catalyst AND empty fallback.
 */
public final class ModeRecipeAdapter {
    private ModeRecipeAdapter() {
    }

    public record StartResult(UniversalProcessorState.ActiveJob job, boolean outputBlocked) {
        public static final StartResult NONE = new StartResult(null, false);
        public static final StartResult BLOCKED = new StartResult(null, true);

        public static StartResult of(UniversalProcessorState.ActiveJob job) {
            return new StartResult(job, false);
        }
    }

    public static StartResult tryStart(UniversalProcessorState state, Level level) {
        int maxP = Math.max(1, CtcServerConfig.UP_MAX_PARALLEL.get());
        double speedMult = Math.max(0.25, CtcServerConfig.UP_SPEED_MULTIPLIER.get());
        double energyMult = Math.max(0.1, CtcServerConfig.UP_ENERGY_MULTIPLIER.get());
        int minTicks = Math.max(1, CtcServerConfig.UP_MIN_PROCESS_TICKS.get());

        return switch (state.mode) {
            case SQUEEZER -> trySqueezer(state, level, maxP, speedMult, energyMult, minTicks);
            case FERMENTER -> tryFermenter(state, level, maxP, speedMult, energyMult, minTicks);
            case REFINERY -> tryRefinery(state, level, maxP, speedMult, energyMult, minTicks);
            case BOTTLING -> tryBottling(state, level, maxP, speedMult, energyMult, minTicks);
            case MIXER -> tryMixer(state, level, maxP, speedMult, energyMult, minTicks);
        };
    }

    private static StartResult trySqueezer(
            UniversalProcessorState state, Level level, int maxP, double speedMult, double energyMult, int minTicks) {
        boolean blocked = false;
        for (int i = UniversalProcessorState.SLOT_IN_START; i < UniversalProcessorState.SLOT_IN_END; i++) {
            ItemStack in = state.inventory.getStackInSlot(i);
            if (in.isEmpty()) continue;
            RecipeHolder<SqueezerRecipe> holder = SqueezerRecipe.findRecipe(level, in);
            if (holder == null) continue;
            SqueezerRecipe r = holder.value();
            int perIn = Math.max(1, r.input.getCount());
            int p = Math.min(maxP, in.getCount() / perIn);
            if (p <= 0) continue;

            FluidStack outF = r.fluidOutput.copy();
            ItemStack outI = r.itemOutput.get();
            p = clampFluidOutput(state.outputTank, outF, p);
            if (p <= 0) {
                blocked = true;
                continue;
            }
            p = clampItemOutput(state, outI, p);
            if (p <= 0) {
                blocked = true;
                continue;
            }

            state.inventory.extractItem(i, perIn * p, false);
            List<ItemStack> batchItems = new ArrayList<>();
            if (!outI.isEmpty()) {
                MultiblockInventoryUtils.splitStacks(batchItems, outI, outI.getCount() * p);
            }
            return StartResult.of(buildJob(p, r.getTotalProcessTime(), r.getTotalProcessEnergy(), speedMult, energyMult, minTicks,
                    batchItems,
                    outF.isEmpty() ? FluidStack.EMPTY : outF.copyWithAmount(outF.getAmount() * p),
                    in.copyWithCount(1), outI.isEmpty() ? ItemStack.EMPTY : outI.copyWithCount(1),
                    outF.isEmpty() ? FluidStack.EMPTY : outF.copyWithAmount(Math.max(1, outF.getAmount()))));
        }
        return blocked ? StartResult.BLOCKED : StartResult.NONE;
    }

    private static StartResult tryFermenter(
            UniversalProcessorState state, Level level, int maxP, double speedMult, double energyMult, int minTicks) {
        boolean blocked = false;
        for (int i = UniversalProcessorState.SLOT_IN_START; i < UniversalProcessorState.SLOT_IN_END; i++) {
            ItemStack in = state.inventory.getStackInSlot(i);
            if (in.isEmpty()) continue;
            RecipeHolder<FermenterRecipe> holder = FermenterRecipe.findRecipe(level, in);
            if (holder == null) continue;
            FermenterRecipe r = holder.value();
            int perIn = Math.max(1, r.input.getCount());
            int p = Math.min(maxP, in.getCount() / perIn);
            if (p <= 0) continue;

            FluidStack outF = r.fluidOutput.copy();
            ItemStack outI = r.itemOutput.get();
            p = clampFluidOutput(state.outputTank, outF, p);
            if (p <= 0) {
                blocked = true;
                continue;
            }
            p = clampItemOutput(state, outI, p);
            if (p <= 0) {
                blocked = true;
                continue;
            }

            state.inventory.extractItem(i, perIn * p, false);
            List<ItemStack> batchItems = new ArrayList<>();
            if (!outI.isEmpty()) {
                MultiblockInventoryUtils.splitStacks(batchItems, outI, outI.getCount() * p);
            }
            return StartResult.of(buildJob(p, r.getTotalProcessTime(), r.getTotalProcessEnergy(), speedMult, energyMult, minTicks,
                    batchItems,
                    outF.isEmpty() ? FluidStack.EMPTY : outF.copyWithAmount(outF.getAmount() * p),
                    in.copyWithCount(1), outI.isEmpty() ? ItemStack.EMPTY : outI.copyWithCount(1),
                    outF.isEmpty() ? FluidStack.EMPTY : outF.copyWithAmount(Math.max(1, outF.getAmount()))));
        }
        return blocked ? StartResult.BLOCKED : StartResult.NONE;
    }

    private static StartResult tryRefinery(
            UniversalProcessorState state, Level level, int maxP, double speedMult, double energyMult, int minTicks) {
        FluidStack f0 = state.inputTanks[0].getFluid();
        FluidStack f1 = state.inputTanks[1].getFluid();
        if (f0.isEmpty() && f1.isEmpty()) {
            return StartResult.NONE;
        }

        // Collect every distinct non-empty slot item as catalyst candidate, plus empty fallback
        List<ItemStack> catalystCandidates = new ArrayList<>();
        for (int i = UniversalProcessorState.SLOT_IN_START; i < UniversalProcessorState.SLOT_IN_END; i++) {
            ItemStack s = state.inventory.getStackInSlot(i);
            if (!s.isEmpty()) {
                boolean dup = false;
                for (ItemStack existing : catalystCandidates) {
                    if (ItemStack.isSameItemSameComponents(existing, s)) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) {
                    catalystCandidates.add(s);
                }
            }
        }
        catalystCandidates.add(ItemStack.EMPTY);

        RecipeHolder<RefineryRecipe> holder = null;
        ItemStack matchedCatalyst = ItemStack.EMPTY;
        for (ItemStack cat : catalystCandidates) {
            holder = RefineryRecipe.findRecipe(level, f0, f1, cat);
            if (holder == null) {
                holder = RefineryRecipe.findRecipe(level, f1, f0, cat);
            }
            if (holder != null) {
                matchedCatalyst = cat;
                break;
            }
        }
        if (holder == null) {
            return StartResult.NONE;
        }
        RefineryRecipe r = holder.value();
        int[] pairing = resolveRefineryTanks(r, f0, f1);
        if (pairing == null) {
            return StartResult.NONE;
        }
        int tankFor0 = pairing[0];
        int tankFor1 = pairing[1];
        int p = maxP;
        if (tankFor0 >= 0) {
            p = Math.min(p, state.inputTanks[tankFor0].getFluidAmount() / Math.max(1, r.input0.amount()));
        }
        if (tankFor1 >= 0) {
            p = Math.min(p, state.inputTanks[tankFor1].getFluidAmount() / Math.max(1, r.input1.amount()));
        }
        if (p <= 0) return StartResult.NONE;

        FluidStack outF = r.output.copy();
        p = clampFluidOutput(state.outputTank, outF, p);
        if (p <= 0) return StartResult.BLOCKED;

        // Consume fluids (catalyst is NOT consumed in IE Refinery!)
        if (tankFor0 >= 0) {
            state.inputTanks[tankFor0].drain(r.input0.amount() * p, IFluidHandler.FluidAction.EXECUTE);
        }
        if (tankFor1 >= 0) {
            state.inputTanks[tankFor1].drain(r.input1.amount() * p, IFluidHandler.FluidAction.EXECUTE);
        }

        return StartResult.of(buildJob(p, r.getTotalProcessTime(), r.getTotalProcessEnergy(), speedMult, energyMult, minTicks,
                List.of(),
                outF.copyWithAmount(outF.getAmount() * p),
                matchedCatalyst.isEmpty() ? ItemStack.EMPTY : matchedCatalyst.copyWithCount(1),
                ItemStack.EMPTY,
                outF.copyWithAmount(Math.max(1, outF.getAmount()))));
    }

    private static int[] resolveRefineryTanks(RefineryRecipe r, FluidStack f0, FluidStack f1) {
        if (r.input0 != null && r.input1 != null) {
            if (!f0.isEmpty() && r.input0.test(f0) && !f1.isEmpty() && r.input1.test(f1)) {
                return new int[]{0, 1};
            }
            if (!f1.isEmpty() && r.input0.test(f1) && !f0.isEmpty() && r.input1.test(f0)) {
                return new int[]{1, 0};
            }
            return null;
        }
        int t0 = -1;
        int t1 = -1;
        if (r.input0 != null) {
            if (!f0.isEmpty() && r.input0.test(f0)) t0 = 0;
            else if (!f1.isEmpty() && r.input0.test(f1)) t0 = 1;
            else return null;
        }
        if (r.input1 != null) {
            if (!f0.isEmpty() && r.input1.test(f0)) t1 = 0;
            else if (!f1.isEmpty() && r.input1.test(f1)) t1 = 1;
            else return null;
        }
        return new int[]{t0, t1};
    }

    private static StartResult tryBottling(
            UniversalProcessorState state, Level level, int maxP, double speedMult, double energyMult, int minTicks) {
        boolean blocked = false;
        for (int t = 0; t < UniversalProcessorState.INPUT_TANKS; t++) {
            FluidStack tankFluid = state.inputTanks[t].getFluid();
            if (tankFluid.isEmpty()) continue;

            for (RecipeHolder<BottlingMachineRecipe> holder : level.getRecipeManager().getAllRecipesFor(IERecipeTypes.BOTTLING_MACHINE.get())) {
                BottlingMachineRecipe r = holder.value();
                if (r.fluidInput == null || !r.fluidInput.test(tankFluid)) {
                    continue;
                }
                int fluidCap = tankFluid.getAmount() / Math.max(1, r.fluidInput.amount());
                int p = MultiblockInventoryUtils.computeMaxItemParallel(
                        state.inventory,
                        UniversalProcessorState.SLOT_IN_START,
                        UniversalProcessorState.SLOT_IN_END,
                        r.inputs,
                        Math.min(maxP, fluidCap)
                );
                if (p <= 0) continue;

                List<ItemStack> singleOuts = r.output.get();
                p = clampMultiItemOutput(state, singleOuts, p);
                if (p <= 0) {
                    blocked = true;
                    continue;
                }

                state.inputTanks[t].drain(r.fluidInput.amount() * p, IFluidHandler.FluidAction.EXECUTE);
                MultiblockInventoryUtils.consumeItemInputs(
                        state.inventory,
                        UniversalProcessorState.SLOT_IN_START,
                        UniversalProcessorState.SLOT_IN_END,
                        r.inputs,
                        p
                );

                List<ItemStack> batchOuts = new ArrayList<>();
                for (ItemStack so : singleOuts) {
                    if (!so.isEmpty()) {
                        MultiblockInventoryUtils.splitStacks(batchOuts, so, so.getCount() * p);
                    }
                }
                ItemStack previewIn = r.inputs.isEmpty() || r.inputs.get(0).getMatchingStacks().length == 0
                        ? ItemStack.EMPTY : r.inputs.get(0).getMatchingStacks()[0].copyWithCount(1);
                ItemStack previewOut = singleOuts.isEmpty() ? ItemStack.EMPTY : singleOuts.get(0).copyWithCount(1);
                return StartResult.of(buildJob(p, r.getTotalProcessTime(), r.getTotalProcessEnergy(), speedMult, energyMult, minTicks,
                        batchOuts, FluidStack.EMPTY, previewIn, previewOut, tankFluid.copyWithAmount(1000)));
            }
        }
        return blocked ? StartResult.BLOCKED : StartResult.NONE;
    }

    private static StartResult tryMixer(
            UniversalProcessorState state, Level level, int maxP, double speedMult, double energyMult, int minTicks) {
        NonNullList<ItemStack> inputStacks = NonNullList.create();
        for (int i = UniversalProcessorState.SLOT_IN_START; i < UniversalProcessorState.SLOT_IN_END; i++) {
            inputStacks.add(state.inventory.getStackInSlot(i));
        }

        boolean blocked = false;
        for (int t = 0; t < UniversalProcessorState.INPUT_TANKS; t++) {
            FluidStack tankFluid = state.inputTanks[t].getFluid();
            if (tankFluid.isEmpty()) continue;

            RecipeHolder<MixerRecipe> holder = MixerRecipe.findRecipe(level, tankFluid, inputStacks);
            if (holder == null) continue;
            MixerRecipe r = holder.value();
            int fluidCap = tankFluid.getAmount() / Math.max(1, r.fluidInput.amount());
            int p = MultiblockInventoryUtils.computeMaxItemParallel(
                    state.inventory,
                    UniversalProcessorState.SLOT_IN_START,
                    UniversalProcessorState.SLOT_IN_END,
                    r.itemInputs,
                    Math.min(maxP, fluidCap)
            );
            if (p <= 0) continue;

            FluidStack outF = r.getFluidOutput(tankFluid, inputStacks);
            if (outF.isEmpty()) {
                outF = r.fluidOutput.copy();
            }
            p = clampFluidOutput(state.outputTank, outF, p);
            if (p <= 0) {
                blocked = true;
                continue;
            }

            state.inputTanks[t].drain(r.fluidInput.amount() * p, IFluidHandler.FluidAction.EXECUTE);
            MultiblockInventoryUtils.consumeItemInputs(
                    state.inventory,
                    UniversalProcessorState.SLOT_IN_START,
                    UniversalProcessorState.SLOT_IN_END,
                    r.itemInputs,
                    p
            );

            ItemStack previewIn = r.itemInputs.isEmpty() || r.itemInputs.get(0).getMatchingStacks().length == 0
                    ? ItemStack.EMPTY : r.itemInputs.get(0).getMatchingStacks()[0].copyWithCount(1);
            return StartResult.of(buildJob(p, r.getTotalProcessTime(), r.getTotalProcessEnergy(), speedMult, energyMult, minTicks,
                    List.of(), outF.copyWithAmount(outF.getAmount() * p),
                    previewIn, ItemStack.EMPTY, outF.copyWithAmount(Math.max(1, outF.getAmount()))));
        }
        return blocked ? StartResult.BLOCKED : StartResult.NONE;
    }

    private static int clampFluidOutput(FluidTank tank, FluidStack perBatch, int p) {
        if (perBatch.isEmpty()) {
            return p;
        }
        FluidStack existing = tank.getFluid();
        if (!existing.isEmpty() && !FluidStack.isSameFluidSameComponents(existing, perBatch)) {
            return 0;
        }
        int space = tank.getCapacity() - existing.getAmount();
        return Math.min(p, space / Math.max(1, perBatch.getAmount()));
    }

    private static int clampItemOutput(UniversalProcessorState state, ItemStack perBatch, int p) {
        if (perBatch.isEmpty()) {
            return p;
        }
        for (int cur = p; cur > 0; cur--) {
            List<ItemStack> test = new ArrayList<>();
            MultiblockInventoryUtils.splitStacks(test, perBatch, perBatch.getCount() * cur);
            if (MultiblockInventoryUtils.canInsertAll(state.inventory, test,
                    UniversalProcessorState.SLOT_OUT_START, UniversalProcessorState.SLOT_OUT_END)) {
                return cur;
            }
        }
        return 0;
    }

    private static int clampMultiItemOutput(UniversalProcessorState state, List<ItemStack> outs, int p) {
        if (outs.isEmpty()) {
            return p;
        }
        for (int cur = p; cur > 0; cur--) {
            List<ItemStack> test = new ArrayList<>();
            for (ItemStack s : outs) {
                if (!s.isEmpty()) {
                    MultiblockInventoryUtils.splitStacks(test, s, s.getCount() * cur);
                }
            }
            if (MultiblockInventoryUtils.canInsertAll(state.inventory, test,
                    UniversalProcessorState.SLOT_OUT_START, UniversalProcessorState.SLOT_OUT_END)) {
                return cur;
            }
        }
        return 0;
    }

    private static UniversalProcessorState.ActiveJob buildJob(
            int p, int baseTime, int baseEnergy, double speedMult, double energyMult, int minTicks,
            List<ItemStack> outItems, FluidStack outFluid,
            ItemStack previewIn, ItemStack previewOut, FluidStack previewFluid
    ) {
        UniversalProcessorState.ActiveJob job = new UniversalProcessorState.ActiveJob();
        job.parallel = p;
        job.progress = 0;
        job.totalTicks = Math.max(minTicks, (int) Math.round(Math.max(1, baseTime) / speedMult));
        long totalFe = Math.max(1L, Math.round(Math.max(1, baseEnergy) * energyMult * p));
        job.fePerTick = (totalFe + job.totalTicks - 1L) / job.totalTicks;
        job.itemOutputs.addAll(outItems);
        job.fluidOutput = outFluid;
        job.previewItemIn = previewIn;
        job.previewItemOut = previewOut;
        job.previewFluid = previewFluid;
        return job;
    }
}
