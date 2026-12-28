package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import blusunrize.immersiveengineering.api.IEApiDataComponents;
import blusunrize.immersiveengineering.api.crafting.BlueprintCraftingRecipe;
import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IClientTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IServerTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IInitialMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockLogic;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.CapabilityPosition;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MBInventoryUtils;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.ShapeType;
import blusunrize.immersiveengineering.common.items.EngineersBlueprintItem;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.Faces;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Server & client logic for the 5x3x4 Precision Blueprint Assembly Line.
 * Prioritizes custom liquid-solid {@link PrecisionAssemblyRecipe} entries,
 * then falls back to native {@link BlueprintCraftingRecipe} across all 8 installed blueprints.
 */
public class PrecisionAssemblerLogic implements
        IMultiblockLogic<PrecisionAssemblerState>,
        IServerTickableComponent<PrecisionAssemblerState>,
        IClientTickableComponent<PrecisionAssemblerState> {

    @Override
    public PrecisionAssemblerState createInitialState(IInitialMultiblockContext<PrecisionAssemblerState> context) {
        return new PrecisionAssemblerState(context.getMarkDirtyRunnable(), context.getSyncRunnable());
    }

    @Override
    public Function<BlockPos, VoxelShape> shapeGetter(ShapeType forType) {
        return PrecisionAssemblerStructure.INSTANCE::getShape;
    }

    @Override
    public void registerCapabilities(CapabilityRegistrar<PrecisionAssemblerState> registrar) {
        registrar.registerAtOrNull(
                Capabilities.EnergyStorage.BLOCK,
                new CapabilityPosition(PrecisionAssemblerStructure.ENERGY_IN, Faces.UP),
                state -> state.energyInputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(PrecisionAssemblerStructure.ITEM_IN, Faces.WEST_X0),
                state -> state.inputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(PrecisionAssemblerStructure.ITEM_OUT, Faces.EAST_XMAX),
                state -> state.outputView
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(PrecisionAssemblerStructure.FLUID_IN, Faces.WEST_X0),
                state -> state.fluidInputView
        );
    }

    @Override
    public void onEntityCollision(
            IMultiblockContext<PrecisionAssemblerState> context,
            BlockPos posInMultiblock,
            Entity entity
    ) {
        if (context.getLevel().getRawLevel().isClientSide || !(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive()) {
            return;
        }
        if (!posInMultiblock.equals(PrecisionAssemblerStructure.ITEM_IN)) {
            return;
        }
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty()) return;
        PrecisionAssemblerState state = context.getState();
        ItemStack rem = stack.copy();
        for (int s = PrecisionAssemblerState.SLOT_IN_START; s < PrecisionAssemblerState.SLOT_IN_END && !rem.isEmpty(); s++) {
            rem = state.inventory.insertItem(s, rem, false);
        }
        if (rem.getCount() != stack.getCount()) {
            if (rem.isEmpty()) itemEntity.discard();
            else itemEntity.setItem(rem);
        }
    }

    @Override
    public void tickServer(IMultiblockContext<PrecisionAssemblerState> context) {
        PrecisionAssemblerState state = context.getState();
        Level level = context.getLevel().getRawLevel();
        state.tickCounter++;

        if (state.autoExport && state.tickCounter % 10 == 0) {
            Direction outDir = context.getLevel().toAbsolute(Faces.EAST_XMAX);
            BlockPos target = context.getLevel().toAbsolute(PrecisionAssemblerStructure.ITEM_OUT).relative(outDir);
            MultiblockInventoryUtils.pushRangeToNeighbor(
                    level, target, outDir.getOpposite(),
                    state.inventory, PrecisionAssemblerState.SLOT_OUT_START, PrecisionAssemblerState.SLOT_OUT_END
            );
        }

        if (!state.rsState.isEnabled(context)) {
            if (state.status != PrecisionAssemblerState.Status.REDSTONE_DISABLED) {
                state.status = PrecisionAssemblerState.Status.REDSTONE_DISABLED;
                state.dirtySync = true;
            }
            flushSync(context, state);
            return;
        }

        if (state.activeJob != null) {
            PrecisionAssemblerState.ActiveJob job = state.activeJob;
            if (job.progress < job.totalTicks) {
                if (state.energy.extractLongEnergy(job.fePerTick, true) >= job.fePerTick) {
                    state.energy.extractLongEnergy(job.fePerTick, false);
                    job.progress++;
                    state.status = PrecisionAssemblerState.Status.RUNNING;
                    state.dirtySync = true;
                } else if (state.status != PrecisionAssemblerState.Status.NO_ENERGY) {
                    state.status = PrecisionAssemblerState.Status.NO_ENERGY;
                    state.dirtySync = true;
                }
            }
            if (job.progress >= job.totalTicks) {
                if (MultiblockInventoryUtils.canInsertAll(state.inventory, job.outputs,
                        PrecisionAssemblerState.SLOT_OUT_START, PrecisionAssemblerState.SLOT_OUT_END)) {
                    for (ItemStack s : job.outputs) {
                        MultiblockInventoryUtils.insertRange(state.inventory, s.copy(),
                                PrecisionAssemblerState.SLOT_OUT_START, PrecisionAssemblerState.SLOT_OUT_END);
                    }
                    state.activeJob = null;
                    state.status = PrecisionAssemblerState.Status.IDLE;
                    state.inputsDirty = true;
                    context.markDirtyAndSync();
                } else if (state.status != PrecisionAssemblerState.Status.OUTPUT_FULL) {
                    state.status = PrecisionAssemblerState.Status.OUTPUT_FULL;
                    state.dirtySync = true;
                }
            }
        } else if ((state.inputsDirty && state.tickCounter % 5 == 0) || state.tickCounter % 40 == 0) {
            tryStartBatch(context, state, level);
        }

        flushSync(context, state);
    }

    private static void flushSync(IMultiblockContext<PrecisionAssemblerState> context, PrecisionAssemblerState state) {
        if (state.dirtySync && state.tickCounter % 6 == 0) {
            state.dirtySync = false;
            context.requestMasterBESync();
        }
    }

    public static List<ResourceLocation> collectAvailableRecipeIds(PrecisionAssemblerState state, Level level) {
        Set<String> bpCategories = collectBlueprintCategories(state);
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (RecipeHolder<PrecisionAssemblyRecipe> h : level.getRecipeManager()
                .getAllRecipesFor(IeExtRegistration.PRECISION_ASSEMBLY_TYPE.get())) {
            String req = h.value().blueprintCategory();
            if (req == null || req.isEmpty() || bpCategories.contains(req)) {
                ids.add(h.id());
            }
        }
        for (int s = PrecisionAssemblerState.SLOT_BP_START; s < PrecisionAssemblerState.SLOT_BP_END; s++) {
            ItemStack bp = state.inventory.getStackInSlot(s);
            if (!bp.isEmpty() && bp.getItem() instanceof EngineersBlueprintItem) {
                for (RecipeHolder<BlueprintCraftingRecipe> h : EngineersBlueprintItem.getRecipes(level, bp)) {
                    ids.add(h.id());
                }
            }
        }
        return new ArrayList<>(ids);
    }

    private static Set<String> collectBlueprintCategories(PrecisionAssemblerState state) {
        Set<String> cats = new LinkedHashSet<>();
        for (int s = PrecisionAssemblerState.SLOT_BP_START; s < PrecisionAssemblerState.SLOT_BP_END; s++) {
            ItemStack bp = state.inventory.getStackInSlot(s);
            if (!bp.isEmpty() && bp.getItem() instanceof EngineersBlueprintItem) {
                String type = IEApiDataComponents.getBlueprintType(bp);
                if (type != null && !type.isEmpty()) {
                    cats.add(type);
                }
            }
        }
        return cats;
    }

    private static void tryStartBatch(IMultiblockContext<PrecisionAssemblerState> context, PrecisionAssemblerState state, Level level) {
        state.inputsDirty = false;
        int maxP = Math.max(1, CtcServerConfig.PA_MAX_PARALLEL.get());
        double speedMult = Math.max(0.25, CtcServerConfig.PA_SPEED_MULTIPLIER.get());
        double energyMult = Math.max(0.1, CtcServerConfig.PA_ENERGY_MULTIPLIER.get());
        int minTicks = Math.max(1, CtcServerConfig.PA_MIN_PROCESS_TICKS.get());
        Set<String> bpCategories = collectBlueprintCategories(state);

        boolean blockedByOutput = false;

        // 1. Priority: Custom liquid-solid PrecisionAssemblyRecipe
        for (RecipeHolder<PrecisionAssemblyRecipe> holder : level.getRecipeManager()
                .getAllRecipesFor(IeExtRegistration.PRECISION_ASSEMBLY_TYPE.get())) {
            if (state.recipeLocked && state.lockedRecipeId != null && !holder.id().equals(state.lockedRecipeId)) {
                continue;
            }
            PrecisionAssemblyRecipe r = holder.value();
            String reqCat = r.blueprintCategory();
            if (reqCat != null && !reqCat.isEmpty() && !bpCategories.contains(reqCat)) {
                continue;
            }
            int p = maxP;
            if (r.fluidInput().isPresent()) {
                var fi = r.fluidInput().get();
                FluidStack tankFluid = state.fluidTank.getFluid();
                if (tankFluid.isEmpty() || !fi.test(tankFluid)) continue;
                p = Math.min(p, tankFluid.getAmount() / Math.max(1, fi.amount()));
            }
            p = MultiblockInventoryUtils.computeMaxItemParallel(
                    state.inventory, PrecisionAssemblerState.SLOT_IN_START, PrecisionAssemblerState.SLOT_IN_END, r.inputs(), p);
            if (p <= 0) continue;
            p = clampOutputs(state, r.outputs(), p);
            if (p <= 0) {
                blockedByOutput = true;
                continue;
            }

            if (r.fluidInput().isPresent()) {
                state.fluidTank.drain(r.fluidInput().get().amount() * p, IFluidHandler.FluidAction.EXECUTE);
            }
            MultiblockInventoryUtils.consumeItemInputs(
                    state.inventory, PrecisionAssemblerState.SLOT_IN_START, PrecisionAssemblerState.SLOT_IN_END, r.inputs(), p);

            List<ItemStack> batchOuts = new ArrayList<>();
            for (ItemStack o : r.outputs()) {
                if (!o.isEmpty()) MultiblockInventoryUtils.splitStacks(batchOuts, o, o.getCount() * p);
            }
            launchJob(context, state, holder.id(), p, r.time(), r.energy(), speedMult, energyMult, minTicks,
                    batchOuts, firstStack(r.inputs()), r.outputs().isEmpty() ? ItemStack.EMPTY : r.outputs().get(0).copyWithCount(1));
            return;
        }

        // 2. Fallback: Native IE BlueprintCraftingRecipe across all 8 installed blueprints
        for (int s = PrecisionAssemblerState.SLOT_BP_START; s < PrecisionAssemblerState.SLOT_BP_END; s++) {
            ItemStack bp = state.inventory.getStackInSlot(s);
            if (bp.isEmpty() || !(bp.getItem() instanceof EngineersBlueprintItem)) {
                continue;
            }
            for (RecipeHolder<BlueprintCraftingRecipe> holder : EngineersBlueprintItem.getRecipes(level, bp)) {
                if (state.recipeLocked && state.lockedRecipeId != null && !holder.id().equals(state.lockedRecipeId)) {
                    continue;
                }
                BlueprintCraftingRecipe r = holder.value();
                int p = MultiblockInventoryUtils.computeMaxItemParallel(
                        state.inventory, PrecisionAssemblerState.SLOT_IN_START, PrecisionAssemblerState.SLOT_IN_END, r.inputs, maxP);
                if (p <= 0) continue;
                ItemStack singleOut = r.output.get();
                if (singleOut.isEmpty()) continue;
                p = clampOutputs(state, List.of(singleOut), p);
                if (p <= 0) {
                    blockedByOutput = true;
                    continue;
                }

                MultiblockInventoryUtils.consumeItemInputs(
                        state.inventory, PrecisionAssemblerState.SLOT_IN_START, PrecisionAssemblerState.SLOT_IN_END, r.inputs, p);
                List<ItemStack> batchOuts = new ArrayList<>();
                MultiblockInventoryUtils.splitStacks(batchOuts, singleOut, singleOut.getCount() * p);
                launchJob(context, state, holder.id(), p, Math.max(20, r.getTotalProcessTime()),
                        Math.max(500, r.getTotalProcessEnergy()), speedMult, energyMult, minTicks,
                        batchOuts, firstStack(r.inputs), singleOut.copyWithCount(1));
                return;
            }
        }

        PrecisionAssemblerState.Status next = blockedByOutput
                ? PrecisionAssemblerState.Status.OUTPUT_FULL
                : PrecisionAssemblerState.Status.IDLE;
        if (state.status != next) {
            state.status = next;
            state.dirtySync = true;
        }
    }

    private static void launchJob(
            IMultiblockContext<PrecisionAssemblerState> context,
            PrecisionAssemblerState state,
            ResourceLocation id,
            int p, int baseTime, int baseEnergy, double speedMult, double energyMult, int minTicks,
            List<ItemStack> outs, ItemStack pIn, ItemStack pOut
    ) {
        PrecisionAssemblerState.ActiveJob job = new PrecisionAssemblerState.ActiveJob();
        job.recipeId = id;
        job.parallel = p;
        job.progress = 0;
        job.totalTicks = Math.max(minTicks, (int) Math.round(Math.max(1, baseTime) / speedMult));
        long totalFe = Math.max(1L, Math.round(Math.max(1, baseEnergy) * energyMult * p));
        job.fePerTick = (totalFe + job.totalTicks - 1L) / job.totalTicks;
        job.outputs.addAll(outs);
        job.previewIn = pIn;
        job.previewOut = pOut;
        state.activeJob = job;
        state.lastMatchedRecipeId = id;
        state.status = state.energy.getLongEnergyStored() >= job.fePerTick
                ? PrecisionAssemblerState.Status.RUNNING
                : PrecisionAssemblerState.Status.NO_ENERGY;
        context.markDirtyAndSync();
    }

    private static int clampOutputs(PrecisionAssemblerState state, List<ItemStack> outs, int p) {
        for (int cur = p; cur >= 1; cur--) {
            List<ItemStack> test = new ArrayList<>();
            for (ItemStack s : outs) {
                if (!s.isEmpty()) MultiblockInventoryUtils.splitStacks(test, s, s.getCount() * cur);
            }
            if (MultiblockInventoryUtils.canInsertAll(state.inventory, test,
                    PrecisionAssemblerState.SLOT_OUT_START, PrecisionAssemblerState.SLOT_OUT_END)) {
                return cur;
            }
        }
        return 0;
    }

    private static ItemStack firstStack(List<IngredientWithSize> reqs) {
        if (reqs.isEmpty()) return ItemStack.EMPTY;
        ItemStack[] ms = reqs.get(0).getMatchingStacks();
        return ms.length == 0 ? ItemStack.EMPTY : ms[0].copyWithCount(1);
    }

    @Override
    public void tickClient(IMultiblockContext<PrecisionAssemblerState> context) {
        PrecisionAssemblerState state = context.getState();
        if (!state.clientModelRefreshed
                && MultiblockInventoryUtils.refreshFormedModels(context, PrecisionAssemblerStructure.INSTANCE)) {
            state.clientModelRefreshed = true;
        }
        state.prevAnimPhase = state.animPhase;
        if (state.clientActive) {
            state.animPhase = (state.animPhase + 0.055F) % 1.0F;
            if (context.getLevel().shouldTickModulo(9)) {
                Level level = context.getLevel().getRawLevel();
                RandomSource rng = level.random;
                double armX = rng.nextBoolean() ? 1.5 : 3.5;
                Vec3 spark = context.getLevel().toAbsolute(new Vec3(armX, 1.18, 3.4));
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, spark.x, spark.y, spark.z,
                        (rng.nextDouble() - 0.5) * 0.05, 0.03, (rng.nextDouble() - 0.5) * 0.05);
            }
        } else {
            state.animPhase = Mth.lerp(0.1F, state.animPhase, 0.0F);
        }
    }

    @Override
    public ItemInteractionResult click(
            IMultiblockContext<PrecisionAssemblerState> context,
            BlockPos posInMultiblock,
            Player player,
            InteractionHand hand,
            BlockHitResult absoluteHit,
            boolean isClient
    ) {
        if (posInMultiblock.equals(PrecisionAssemblerStructure.REDSTONE_POS)
                && player.getItemInHand(hand).is(net.minecraft.world.item.Items.LEVER)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (posInMultiblock.equals(PrecisionAssemblerStructure.REDSTONE_POS)
                && MultiblockInventoryUtils.isHammer(player.getItemInHand(hand))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (isClient) return ItemInteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos masterWorld = context.getLevel().toAbsolute(PrecisionAssemblerStructure.MASTER_POS);
            serverPlayer.openMenu(new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.crust_to_cosmos.precision_assembler");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                    return new PrecisionAssemblerMenu(containerId, inv, context, masterWorld);
                }
            }, buf -> buf.writeBlockPos(masterWorld));
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void dropExtraItems(PrecisionAssemblerState state, Consumer<ItemStack> drop) {
        MBInventoryUtils.dropItems(state.inventory, drop);
    }
}
