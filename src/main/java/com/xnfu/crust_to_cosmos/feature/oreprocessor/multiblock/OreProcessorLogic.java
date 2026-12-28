package com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IClientTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IServerTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IInitialMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockLogic;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.CapabilityPosition;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MBInventoryUtils;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.ShapeType;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.FoundryMoldRegistry;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Core server & client logic for the 15x8x9 Integrated Ore Processing Plant.
 * Handles O(1) batched parallel execution, dynamic mold substitution, anti-jam waste
 * venting, auto-export, throttled sync, and smooth IE-style client animation updates + particles.
 */
public class OreProcessorLogic implements
        IMultiblockLogic<OreProcessorState>,
        IServerTickableComponent<OreProcessorState>,
        IClientTickableComponent<OreProcessorState> {

    private static final ResourceLocation SO2_ID =
            ResourceLocation.fromNamespaceAndPath("immersivegeology", "fluid_sulfur_dioxide");
    private static final ResourceLocation WASTE_ID =
            ResourceLocation.fromNamespaceAndPath("immersivegeology", "fluid_chemical_waste");

    @Override
    public OreProcessorState createInitialState(IInitialMultiblockContext<OreProcessorState> context) {
        return new OreProcessorState(context.getMarkDirtyRunnable(), context.getSyncRunnable());
    }

    @Override
    public Function<BlockPos, VoxelShape> shapeGetter(ShapeType forType) {
        return OreProcessorStructure.INSTANCE::getShape;
    }

    @Override
    public void registerCapabilities(CapabilityRegistrar<OreProcessorState> registrar) {
        for (BlockPos pos : OreProcessorStructure.ENERGY_INPUTS) {
            registrar.registerAtOrNull(
                    Capabilities.EnergyStorage.BLOCK,
                    new CapabilityPosition(pos, OreProcessorStructure.FACE_UP),
                    state -> state.hvEnergyInput
            );
        }
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.PRIMARY_ITEM_IN, OreProcessorStructure.FACE_BACK),
                state -> state.primaryInputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.ADDITIVE_ITEM_IN, OreProcessorStructure.FACE_BACK),
                state -> state.additiveInputView
        );
        for (BlockPos pos : OreProcessorStructure.FLUID_INPUTS) {
            registrar.registerAtOrNull(
                    Capabilities.FluidHandler.BLOCK,
                    new CapabilityPosition(pos, OreProcessorStructure.FACE_WEST),
                    state -> state.smartInputFluidHandler
            );
        }
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.PRIMARY_ITEM_OUT, OreProcessorStructure.FACE_EAST),
                state -> state.primaryOutputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.BYPRODUCT_ITEM_OUT, OreProcessorStructure.FACE_EAST),
                state -> state.byproductOutputView
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.FLUID_OUT_BYPRODUCT, OreProcessorStructure.FACE_EAST),
                state -> state.byproductFluidOutHandler
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(OreProcessorStructure.FLUID_OUT_GAS, OreProcessorStructure.FACE_EAST),
                state -> state.gasFluidOutHandler
        );
    }

    @Override
    public void tickServer(IMultiblockContext<OreProcessorState> context) {
        OreProcessorState state = context.getState();
        state.tickCounter++;

        boolean rsEnabled = state.rsState.isEnabled(context);

        if (state.autoExport && state.tickCounter % 10 == 0) {
            autoExportItems(context, state);
        }

        if (!rsEnabled) {
            if (state.status != OreProcessorState.Status.REDSTONE_DISABLED) {
                state.status = OreProcessorState.Status.REDSTONE_DISABLED;
                state.stateVersion++;
                context.markDirtyAndSync();
            }
            return;
        }

        if (state.activeJob != null) {
            OreProcessorState.ActiveJob job = state.activeJob;
            if (job.progress < job.totalTicks) {
                if (state.energy.extractLongEnergy(job.fePerTick, true) >= job.fePerTick) {
                    state.energy.extractLongEnergy(job.fePerTick, false);
                    job.progress++;
                    state.stateVersion++;
                    OreProcessorState.Status next = job.moldFallback
                            ? OreProcessorState.Status.MOLD_FALLBACK
                            : OreProcessorState.Status.RUNNING;
                    if (state.status != next) {
                        state.status = next;
                        state.stateVersion++;
                        context.markDirtyAndSync();
                    } else {
                        context.markMasterDirty();
                        state.dirtySync = true;
                    }
                } else if (state.status != OreProcessorState.Status.NO_ENERGY) {
                    state.status = OreProcessorState.Status.NO_ENERGY;
                    state.stateVersion++;
                    context.markDirtyAndSync();
                }
            }
            if (job.progress >= job.totalTicks) {
                if (tryCompleteJob(state, job)) {
                    state.activeJob = null;
                    state.status = OreProcessorState.Status.IDLE;
                    state.inputsDirty = true;
                    state.stateVersion++;
                    context.markDirtyAndSync();
                } else if (state.status != OreProcessorState.Status.OUTPUT_FULL) {
                    state.status = OreProcessorState.Status.OUTPUT_FULL;
                    state.stateVersion++;
                    context.markDirtyAndSync();
                }
            }
        } else if ((state.inputsDirty && state.tickCounter % 5 == 0) || state.tickCounter % 40 == 0) {
            tryStartNewBatch(context, state);
        }

        flushSyncIfDirty(context, state);
    }

    private static void flushSyncIfDirty(IMultiblockContext<OreProcessorState> context, OreProcessorState state) {
        if (state.dirtySync && state.tickCounter % 10 == 0) {
            state.dirtySync = false;
            context.requestMasterBESync();
        }
    }

    private static void tryStartNewBatch(IMultiblockContext<OreProcessorState> context, OreProcessorState state) {
        state.inputsDirty = false;
        int maxParallel = Math.max(1, CtcServerConfig.OP_MAX_PARALLEL.get());
        ItemStack moldStack = state.inventory.getStackInSlot(OreProcessorState.SLOT_MOLD);
        FoundryMoldRegistry moldRegistry = OreProcessorRecipeCache.getMoldRegistry();
        RandomSource rng = context.getLevel().getRawLevel().random;

        CompiledOreRoute bestRoute = null;
        int bestPrimarySlot = -1;
        int bestParallel = 0;

        boolean sawAnyInput = false;
        for (int slot = OreProcessorState.SLOT_PRIMARY_IN_START; slot < OreProcessorState.SLOT_PRIMARY_IN_END; slot++) {
            ItemStack inStack = state.inventory.getStackInSlot(slot);
            if (inStack.isEmpty()) {
                continue;
            }
            List<CompiledOreRoute> candidates = OreProcessorRecipeCache.getRoutesForInput(inStack.getItem());
            if (candidates.isEmpty()) {
                continue;
            }
            sawAnyInput = true;

            if (state.routeLocked && state.lockedRouteId != null) {
                CompiledOreRoute locked = null;
                for (CompiledOreRoute c : candidates) {
                    if (c.routeId().equals(state.lockedRouteId)) {
                        locked = c;
                        break;
                    }
                }
                if (locked != null) {
                    int p = computeMaxParallel(state, locked, inStack, maxParallel);
                    if (p > 0) {
                        bestRoute = locked;
                        bestPrimarySlot = slot;
                        bestParallel = p;
                        break;
                    }
                }
                continue;
            }

            for (CompiledOreRoute route : candidates) {
                int p = computeMaxParallel(state, route, inStack, maxParallel);
                if (p > 0) {
                    if (bestRoute == null || route.priorityScore() > bestRoute.priorityScore()) {
                        bestRoute = route;
                        bestPrimarySlot = slot;
                        bestParallel = p;
                    }
                    break;
                }
            }
        }

        if (bestRoute == null || bestPrimarySlot < 0 || bestParallel <= 0) {
            OreProcessorState.Status next = sawAnyInput ? OreProcessorState.Status.NO_INPUT : OreProcessorState.Status.IDLE;
            if (state.status != next) {
                state.status = next;
                state.stateVersion++;
                state.dirtySync = true;
            }
            return;
        }

        ItemStack primaryStack = state.inventory.getStackInSlot(bestPrimarySlot);
        double gradeMult = OreProcessorRecipeCache.getGradeMultiplier(primaryStack.getItem());
        double effectiveUnits = bestParallel * gradeMult;

        state.inventory.extractItem(bestPrimarySlot, bestParallel, false);

        for (CompiledOreRoute.AdditiveCost add : bestRoute.additives()) {
            double totalNeed = add.netAmountPerUnit() * bestParallel;
            int consumeCount = rollExpected(totalNeed, rng);
            consumeMatchingAdditive(state, add, consumeCount);
        }

        for (FluidStack fs : bestRoute.fluidInputs()) {
            int needMb = fs.getAmount() * bestParallel;
            consumeInputFluid(state, fs.getFluid(), needMb);
        }

        OreProcessorState.ActiveJob job = new OreProcessorState.ActiveJob();
        job.routeId = bestRoute.routeId();
        job.parallelCount = bestParallel;
        job.progress = 0;
        job.totalTicks = Math.max(1, bestRoute.baseTimeTicks());
        long totalFe = Math.max(1L, bestRoute.baseEnergy() * bestParallel);
        job.fePerTick = (totalFe + job.totalTicks - 1L) / job.totalTicks;

        Map<ItemStackKey, Integer> mergedPrimary = new LinkedHashMap<>();
        for (CompiledOreRoute.ChancedItem ci : bestRoute.primaryOutputs()) {
            int qty = rollExpected(ci.expectedCount() * effectiveUnits, rng);
            if (qty > 0) {
                mergedPrimary.merge(new ItemStackKey(ci.stack()), qty, Integer::sum);
            }
        }
        boolean usedFallback = false;
        for (CompiledOreRoute.MoltenOutput mo : bestRoute.moltenOutputs()) {
            FoundryMoldRegistry.CastResolution res = moldRegistry.resolveCast(mo.fluid(), mo.amountMb() * effectiveUnits, moldStack);
            if (res != null) {
                if (res.usedFallback()) {
                    usedFallback = true;
                }
                int qty = rollExpected(res.expectedCount(), rng);
                if (qty > 0) {
                    mergedPrimary.merge(new ItemStackKey(res.output()), qty, Integer::sum);
                }
            }
        }
        job.moldFallback = usedFallback;
        for (Map.Entry<ItemStackKey, Integer> e : mergedPrimary.entrySet()) {
            MultiblockInventoryUtils.splitStacks(job.primaryOutputs, e.getKey().stack, e.getValue());
        }

        Map<ItemStackKey, Integer> mergedByp = new LinkedHashMap<>();
        for (CompiledOreRoute.ChancedItem ci : bestRoute.byproducts()) {
            int qty = rollExpected(ci.expectedCount() * effectiveUnits, rng);
            if (qty > 0) {
                mergedByp.merge(new ItemStackKey(ci.stack()), qty, Integer::sum);
            }
        }
        for (Map.Entry<ItemStackKey, Integer> e : mergedByp.entrySet()) {
            MultiblockInventoryUtils.splitStacks(job.byproducts, e.getKey().stack, e.getValue());
        }

        for (FluidStack fs : bestRoute.fluidOutputs()) {
            int amt = (int) Math.round(fs.getAmount() * effectiveUnits);
            if (amt > 0) {
                job.fluidOutputs.add(new FluidStack(fs.getFluid(), amt));
            }
        }

        state.activeJob = job;
        state.lastMatchedRouteId = bestRoute.routeId();
        state.status = state.energy.getLongEnergyStored() >= job.fePerTick
                ? (job.moldFallback ? OreProcessorState.Status.MOLD_FALLBACK : OreProcessorState.Status.RUNNING)
                : OreProcessorState.Status.NO_ENERGY;
        state.stateVersion++;
        context.markDirtyAndSync();
    }

    private static boolean tryCompleteJob(OreProcessorState state, OreProcessorState.ActiveJob job) {
        if (!MultiblockInventoryUtils.canInsertAll(state.inventory, job.primaryOutputs,
                OreProcessorState.SLOT_PRIMARY_OUT_START, OreProcessorState.SLOT_PRIMARY_OUT_END)) {
            return false;
        }
        if (!state.voidOverflowByproducts && !MultiblockInventoryUtils.canInsertAll(state.inventory, job.byproducts,
                OreProcessorState.SLOT_BYPRODUCT_START, OreProcessorState.SLOT_BYPRODUCT_END)) {
            return false;
        }
        // Cumulative per-tank simulation prevents partial voiding when multiple outputs share a tank
        FluidStack[] simTanks = new FluidStack[OreProcessorState.OUTPUT_TANK_COUNT];
        for (int i = 0; i < OreProcessorState.OUTPUT_TANK_COUNT; i++) {
            simTanks[i] = state.outputTanks[i].getFluid().copy();
        }
        for (FluidStack fs : job.fluidOutputs) {
            if (isWasteOrGasFluid(fs.getFluid()) && state.voidWasteFluids) {
                continue;
            }
            int tankIdx = isGasFluid(fs.getFluid()) ? 1 : 0;
            FluidStack sim = simTanks[tankIdx];
            if (sim.isEmpty()) {
                if (fs.getAmount() > OreProcessorState.TANK_CAPACITY_MB) {
                    return false;
                }
                simTanks[tankIdx] = fs.copy();
            } else {
                if (!FluidStack.isSameFluidSameComponents(sim, fs)) {
                    return false;
                }
                if (sim.getAmount() + fs.getAmount() > OreProcessorState.TANK_CAPACITY_MB) {
                    return false;
                }
                sim.grow(fs.getAmount());
            }
        }

        for (ItemStack s : job.primaryOutputs) {
            MultiblockInventoryUtils.insertRange(state.inventory, s.copy(),
                    OreProcessorState.SLOT_PRIMARY_OUT_START, OreProcessorState.SLOT_PRIMARY_OUT_END);
        }
        for (ItemStack s : job.byproducts) {
            MultiblockInventoryUtils.insertRange(state.inventory, s.copy(),
                    OreProcessorState.SLOT_BYPRODUCT_START, OreProcessorState.SLOT_BYPRODUCT_END);
        }
        for (FluidStack fs : job.fluidOutputs) {
            int tankIdx = isGasFluid(fs.getFluid()) ? 1 : 0;
            state.outputTanks[tankIdx].fill(fs, IFluidHandler.FluidAction.EXECUTE);
        }
        return true;
    }

    private static int computeMaxParallel(
            OreProcessorState state,
            CompiledOreRoute route,
            ItemStack primaryStack,
            int maxParallel
    ) {
        int p = Math.min(maxParallel, primaryStack.getCount());
        if (p <= 0) {
            return 0;
        }
        for (CompiledOreRoute.AdditiveCost add : route.additives()) {
            int avail = countMatchingAdditives(state, add);
            int perBatchNeed = (int) Math.ceil(add.netAmountPerUnit());
            if (perBatchNeed <= 0) {
                continue;
            }
            if (add.netAmountPerUnit() < 1.0) {
                int maxFromAdd = Math.max(0, (int) Math.floor(avail / add.netAmountPerUnit()));
                p = Math.min(p, Math.min(maxParallel, avail >= 1 ? Math.max(1, maxFromAdd) : 0));
            } else {
                p = Math.min(p, (int) Math.floor(avail / add.netAmountPerUnit()));
            }
            if (p <= 0) {
                return 0;
            }
        }
        for (FluidStack fs : route.fluidInputs()) {
            int availMb = countInputFluid(state, fs.getFluid());
            p = Math.min(p, availMb / Math.max(1, fs.getAmount()));
            if (p <= 0) {
                return 0;
            }
        }
        return p;
    }

    private static int countMatchingAdditives(OreProcessorState state, CompiledOreRoute.AdditiveCost add) {
        int total = 0;
        for (int i = OreProcessorState.SLOT_ADDITIVE_START; i < OreProcessorState.SLOT_ADDITIVE_END; i++) {
            ItemStack s = state.inventory.getStackInSlot(i);
            if (add.matches(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    private static void consumeMatchingAdditive(OreProcessorState state, CompiledOreRoute.AdditiveCost add, int amount) {
        int remaining = amount;
        for (int i = OreProcessorState.SLOT_ADDITIVE_START; i < OreProcessorState.SLOT_ADDITIVE_END && remaining > 0; i++) {
            ItemStack s = state.inventory.getStackInSlot(i);
            if (add.matches(s)) {
                ItemStack extracted = state.inventory.extractItem(i, remaining, false);
                remaining -= extracted.getCount();
            }
        }
    }

    private static int countInputFluid(OreProcessorState state, Fluid fluid) {
        int total = 0;
        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
            FluidStack fs = state.inputTanks[i].getFluid();
            if (!fs.isEmpty() && fs.getFluid() == fluid) {
                total += fs.getAmount();
            }
        }
        return total;
    }

    private static void consumeInputFluid(OreProcessorState state, Fluid fluid, int amountMb) {
        int remaining = amountMb;
        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT && remaining > 0; i++) {
            FluidStack fs = state.inputTanks[i].getFluid();
            if (!fs.isEmpty() && fs.getFluid() == fluid) {
                FluidStack drained = state.inputTanks[i].drain(remaining, IFluidHandler.FluidAction.EXECUTE);
                remaining -= drained.getAmount();
            }
        }
    }

    private static void autoExportItems(IMultiblockContext<OreProcessorState> context, OreProcessorState state) {
        Level rawLevel = context.getLevel().getRawLevel();
        Direction eastWorldDir = context.getLevel().toAbsolute(OreProcessorStructure.FACE_EAST);
        Direction accessSide = eastWorldDir.getOpposite();
        BlockPos priOutWorld = context.getLevel().toAbsolute(OreProcessorStructure.PRIMARY_ITEM_OUT).relative(eastWorldDir);
        BlockPos bypOutWorld = context.getLevel().toAbsolute(OreProcessorStructure.BYPRODUCT_ITEM_OUT).relative(eastWorldDir);
        BlockPos fluidBypWorld = context.getLevel().toAbsolute(OreProcessorStructure.FLUID_OUT_BYPRODUCT).relative(eastWorldDir);
        BlockPos fluidGasWorld = context.getLevel().toAbsolute(OreProcessorStructure.FLUID_OUT_GAS).relative(eastWorldDir);

        MultiblockInventoryUtils.pushRangeToNeighbor(rawLevel, priOutWorld, accessSide, state.inventory,
                OreProcessorState.SLOT_PRIMARY_OUT_START, OreProcessorState.SLOT_PRIMARY_OUT_END);
        MultiblockInventoryUtils.pushRangeToNeighbor(rawLevel, bypOutWorld, accessSide, state.inventory,
                OreProcessorState.SLOT_BYPRODUCT_START, OreProcessorState.SLOT_BYPRODUCT_END);
        MultiblockInventoryUtils.pushFluidToNeighbor(rawLevel, fluidBypWorld, accessSide, state.outputTanks[0]);
        MultiblockInventoryUtils.pushFluidToNeighbor(rawLevel, fluidGasWorld, accessSide, state.outputTanks[1]);
    }

    private static int rollExpected(double expected, RandomSource rng) {
        if (expected <= 0.0) {
            return 0;
        }
        int base = (int) Math.floor(expected);
        double frac = expected - base;
        if (frac > 1e-6 && rng.nextDouble() < frac) {
            base++;
        }
        return base;
    }

    public static boolean isGasFluid(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return SO2_ID.equals(id);
    }

    public static boolean isWasteOrGasFluid(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return SO2_ID.equals(id) || WASTE_ID.equals(id);
    }

    @Override
    public void tickClient(IMultiblockContext<OreProcessorState> context) {
        OreProcessorState state = context.getState();
        if (!state.clientModelRefreshed
                && MultiblockInventoryUtils.refreshFormedModels(context, OreProcessorStructure.INSTANCE)) {
            state.clientModelRefreshed = true;
        }
        state.prevDrumAngle = state.drumAngle;
        state.prevCentrifugeAngle = state.centrifugeAngle;
        state.prevElectrodeLift = state.electrodeLift;
        state.prevHeatGlow = state.heatGlow;

        boolean running = state.clientActive;
        float targetDrumSpeed = running ? 3.2F : 0.0F;
        float targetCentrifugeSpeed = running ? 11.5F : 0.0F;
        float targetHeat = running ? 1.0F : 0.0F;

        state.drumSpeed = Mth.lerp(running ? 0.05F : 0.03F, state.drumSpeed, targetDrumSpeed);
        state.centrifugeSpeed = Mth.lerp(running ? 0.06F : 0.025F, state.centrifugeSpeed, targetCentrifugeSpeed);
        state.drumAngle = (state.drumAngle + state.drumSpeed) % 360.0F;
        state.centrifugeAngle = (state.centrifugeAngle + state.centrifugeSpeed) % 360.0F;
        state.heatGlow = Mth.lerp(running ? 0.035F : 0.012F, state.heatGlow, targetHeat);

        long time = context.getLevel().getRawLevel().getGameTime();
        float targetLift = running ? (0.5F + 0.45F * Mth.sin(time * 0.09F)) : 0.9F;
        state.electrodeLift = Mth.lerp(0.1F, state.electrodeLift, targetLift);

        if (!running) {
            return;
        }
        Level level = context.getLevel().getRawLevel();
        RandomSource rng = level.random;
        if (context.getLevel().shouldTickModulo(4)) {
            Vec3 ch1 = context.getLevel().toAbsolute(new Vec3(11.5, 8.05, 3.5));
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, ch1.x, ch1.y, ch1.z,
                    (rng.nextDouble() - 0.5) * 0.02, 0.07 + rng.nextDouble() * 0.03, (rng.nextDouble() - 0.5) * 0.02);
        }
        if (context.getLevel().shouldTickModulo(6)) {
            Vec3 ch2 = context.getLevel().toAbsolute(new Vec3(13.5, 8.05, 3.5));
            level.addParticle(ParticleTypes.SMOKE, ch2.x, ch2.y, ch2.z,
                    (rng.nextDouble() - 0.5) * 0.015, 0.06, (rng.nextDouble() - 0.5) * 0.015);
        }
        if (context.getLevel().shouldTickModulo(18)) {
            Vec3 coil = context.getLevel().toAbsolute(new Vec3(6.5 + rng.nextInt(3), 3.02, 0.5));
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, coil.x, coil.y, coil.z,
                    (rng.nextDouble() - 0.5) * 0.08, 0.04, (rng.nextDouble() - 0.5) * 0.08);
        }
        if (context.getLevel().shouldTickModulo(14)) {
            Vec3 rad = context.getLevel().toAbsolute(new Vec3(15.02, 3.5, 6.1 + rng.nextDouble()*0.8));
            level.addParticle(ParticleTypes.CLOUD, rad.x, rad.y, rad.z, 0.03, 0.02, 0.0);
        }
    }

    @Override
    public ItemInteractionResult click(
            IMultiblockContext<OreProcessorState> context,
            BlockPos posInMultiblock,
            Player player,
            InteractionHand hand,
            BlockHitResult absoluteHit,
            boolean isClient
    ) {
        if (posInMultiblock.equals(OreProcessorStructure.REDSTONE_POS)
                && player.getItemInHand(hand).is(net.minecraft.world.item.Items.LEVER)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (posInMultiblock.equals(OreProcessorStructure.REDSTONE_POS)
                && MultiblockInventoryUtils.isHammer(player.getItemInHand(hand))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (isClient) {
            return ItemInteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos masterWorld = context.getLevel().toAbsolute(OreProcessorStructure.MASTER_POS);
            serverPlayer.openMenu(new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.crust_to_cosmos.ore_processor");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                    return new OreProcessorMenu(containerId, inv, context, masterWorld);
                }
            }, buf -> buf.writeBlockPos(masterWorld));
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void dropExtraItems(OreProcessorState state, Consumer<ItemStack> drop) {
        MBInventoryUtils.dropItems(state.inventory, drop);
    }

    private static final class ItemStackKey {
        final ItemStack stack;

        ItemStackKey(ItemStack stack) {
            this.stack = stack.copyWithCount(1);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ItemStackKey other && ItemStack.isSameItemSameComponents(this.stack, other.stack);
        }

        @Override
        public int hashCode() {
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).hashCode();
        }
    }
}
