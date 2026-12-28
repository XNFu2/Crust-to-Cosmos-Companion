package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IClientTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IServerTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IInitialMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockLogic;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.CapabilityPosition;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MBInventoryUtils;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.ShapeType;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.Faces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Server & client logic for the 5x5x3 Universal High-Pressure Processor (32x parallel).
 */
public class UniversalProcessorLogic implements
        IMultiblockLogic<UniversalProcessorState>,
        IServerTickableComponent<UniversalProcessorState>,
        IClientTickableComponent<UniversalProcessorState> {

    @Override
    public UniversalProcessorState createInitialState(IInitialMultiblockContext<UniversalProcessorState> context) {
        return new UniversalProcessorState(context.getMarkDirtyRunnable(), context.getSyncRunnable());
    }

    @Override
    public Function<BlockPos, VoxelShape> shapeGetter(ShapeType forType) {
        return UniversalProcessorStructure.INSTANCE::getShape;
    }

    @Override
    public void registerCapabilities(CapabilityRegistrar<UniversalProcessorState> registrar) {
        registrar.registerAtOrNull(
                Capabilities.EnergyStorage.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.ENERGY_IN, Faces.UP),
                state -> state.energyInputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.ITEM_IN, Faces.BACK),
                state -> state.inputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.ITEM_OUT, Faces.EAST_XMAX),
                state -> state.outputView
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.FLUID_IN_1, Faces.WEST_X0),
                state -> state.smartFluidInput
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.FLUID_IN_2, Faces.WEST_X0),
                state -> state.smartFluidInput
        );
        registrar.registerAtOrNull(
                Capabilities.FluidHandler.BLOCK,
                new CapabilityPosition(UniversalProcessorStructure.FLUID_OUT, Faces.EAST_XMAX),
                state -> state.fluidOutputView
        );
    }

    @Override
    public void tickServer(IMultiblockContext<UniversalProcessorState> context) {
        UniversalProcessorState state = context.getState();
        Level level = context.getLevel().getRawLevel();
        state.tickCounter++;

        if (state.autoExport && state.tickCounter % 10 == 0) {
            Direction eastDir = context.getLevel().toAbsolute(Faces.EAST_XMAX);
            BlockPos itemOutPos = context.getLevel().toAbsolute(UniversalProcessorStructure.ITEM_OUT).relative(eastDir);
            MultiblockInventoryUtils.pushRangeToNeighbor(
                    level, itemOutPos, eastDir.getOpposite(),
                    state.inventory, UniversalProcessorState.SLOT_OUT_START, UniversalProcessorState.SLOT_OUT_END
            );
            BlockPos fluidOutPos = context.getLevel().toAbsolute(UniversalProcessorStructure.FLUID_OUT).relative(eastDir);
            MultiblockInventoryUtils.pushFluidToNeighbor(level, fluidOutPos, eastDir.getOpposite(), state.outputTank);
        }

        if (!state.rsState.isEnabled(context)) {
            if (state.status != UniversalProcessorState.Status.REDSTONE_DISABLED) {
                state.status = UniversalProcessorState.Status.REDSTONE_DISABLED;
                state.dirtySync = true;
            }
            flushSync(context, state);
            return;
        }

        if (state.activeJob != null) {
            UniversalProcessorState.ActiveJob job = state.activeJob;
            if (job.progress < job.totalTicks) {
                if (state.energy.extractLongEnergy(job.fePerTick, true) >= job.fePerTick) {
                    state.energy.extractLongEnergy(job.fePerTick, false);
                    job.progress++;
                    state.status = UniversalProcessorState.Status.RUNNING;
                    state.dirtySync = true;
                } else if (state.status != UniversalProcessorState.Status.NO_ENERGY) {
                    state.status = UniversalProcessorState.Status.NO_ENERGY;
                    state.dirtySync = true;
                }
            }
            if (job.progress >= job.totalTicks) {
                boolean itemsOk = MultiblockInventoryUtils.canInsertAll(state.inventory, job.itemOutputs,
                        UniversalProcessorState.SLOT_OUT_START, UniversalProcessorState.SLOT_OUT_END);
                boolean fluidOk = job.fluidOutput.isEmpty()
                        || state.outputTank.fill(job.fluidOutput, IFluidHandler.FluidAction.SIMULATE) >= job.fluidOutput.getAmount();
                if (itemsOk && fluidOk) {
                    for (ItemStack s : job.itemOutputs) {
                        MultiblockInventoryUtils.insertRange(state.inventory, s.copy(),
                                UniversalProcessorState.SLOT_OUT_START, UniversalProcessorState.SLOT_OUT_END);
                    }
                    if (!job.fluidOutput.isEmpty()) {
                        state.outputTank.fill(job.fluidOutput, IFluidHandler.FluidAction.EXECUTE);
                    }
                    state.activeJob = null;
                    state.status = UniversalProcessorState.Status.IDLE;
                    state.inputsDirty = true;
                    context.markDirtyAndSync();
                } else if (state.status != UniversalProcessorState.Status.OUTPUT_FULL) {
                    state.status = UniversalProcessorState.Status.OUTPUT_FULL;
                    state.dirtySync = true;
                }
            }
        } else if ((state.inputsDirty && state.tickCounter % 5 == 0) || state.tickCounter % 40 == 0) {
            state.inputsDirty = false;
            ModeRecipeAdapter.StartResult res = ModeRecipeAdapter.tryStart(state, level);
            if (res.job() != null) {
                state.activeJob = res.job();
                state.status = state.energy.getLongEnergyStored() >= res.job().fePerTick
                        ? UniversalProcessorState.Status.RUNNING
                        : UniversalProcessorState.Status.NO_ENERGY;
                context.markDirtyAndSync();
            } else {
                UniversalProcessorState.Status next = res.outputBlocked()
                        ? UniversalProcessorState.Status.OUTPUT_FULL
                        : UniversalProcessorState.Status.IDLE;
                if (state.status != next) {
                    state.status = next;
                    state.dirtySync = true;
                }
            }
        }

        flushSync(context, state);
    }

    private static void flushSync(IMultiblockContext<UniversalProcessorState> context, UniversalProcessorState state) {
        if (state.dirtySync && state.tickCounter % 6 == 0) {
            state.dirtySync = false;
            context.requestMasterBESync();
        }
    }

    @Override
    public void tickClient(IMultiblockContext<UniversalProcessorState> context) {
        UniversalProcessorState state = context.getState();
        if (!state.clientModelRefreshed
                && MultiblockInventoryUtils.refreshFormedModels(context, UniversalProcessorStructure.INSTANCE)) {
            state.clientModelRefreshed = true;
        }
        state.prevAnimPhase = state.animPhase;
        state.prevImpellerAngle = state.impellerAngle;

        float targetSpeed = state.clientActive ? 14.0F : 0.0F;
        state.impellerSpeed = Mth.lerp(state.clientActive ? 0.08F : 0.03F, state.impellerSpeed, targetSpeed);
        state.impellerAngle = (state.impellerAngle + state.impellerSpeed) % 360.0F;

        if (state.clientActive) {
            state.animPhase = (state.animPhase + 0.06F) % 1.0F;
            Level level = context.getLevel().getRawLevel();
            RandomSource rng = level.random;
            if (state.clientMode == ProcessorMode.FERMENTER && context.getLevel().shouldTickModulo(7)) {
                Vec3 p = context.getLevel().toAbsolute(new Vec3(2.2 + rng.nextDouble() * 0.6, 1.45, 2.2 + rng.nextDouble() * 0.6));
                level.addParticle(ParticleTypes.BUBBLE_POP, p.x, p.y, p.z, 0, 0.04, 0);
            } else if (state.clientMode == ProcessorMode.REFINERY && context.getLevel().shouldTickModulo(10)) {
                Vec3 p = context.getLevel().toAbsolute(new Vec3(2.5, 5.05, 1.5));
                level.addParticle(ParticleTypes.CLOUD, p.x, p.y, p.z, 0, 0.05, 0);
            }
        } else {
            state.animPhase = Mth.lerp(0.1F, state.animPhase, 0.0F);
        }
    }

    @Override
    public ItemInteractionResult click(
            IMultiblockContext<UniversalProcessorState> context,
            BlockPos posInMultiblock,
            Player player,
            InteractionHand hand,
            BlockHitResult absoluteHit,
            boolean isClient
    ) {
        if (posInMultiblock.equals(UniversalProcessorStructure.REDSTONE_POS)
                && player.getItemInHand(hand).is(net.minecraft.world.item.Items.LEVER)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (posInMultiblock.equals(UniversalProcessorStructure.REDSTONE_POS)
                && MultiblockInventoryUtils.isHammer(player.getItemInHand(hand))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (isClient) {
            return ItemInteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos masterWorld = context.getLevel().toAbsolute(UniversalProcessorStructure.MASTER_POS);
            serverPlayer.openMenu(new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.crust_to_cosmos.universal_processor");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                    return new UniversalProcessorMenu(containerId, inv, context, masterWorld);
                }
            }, buf -> buf.writeBlockPos(masterWorld));
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void dropExtraItems(UniversalProcessorState state, Consumer<ItemStack> drop) {
        MBInventoryUtils.dropItems(state.inventory, drop);
    }
}
