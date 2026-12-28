package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IClientTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.IServerTickableComponent;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IInitialMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockLogic;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.CapabilityPosition;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.MBInventoryUtils;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.ShapeType;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Core server & client logic for the 7x3x3 Large Industrial HV Capacitor Bank.
 * Continues IE's capacitor philosophy: hammer-configurable BLUE/ORANGE/GRAY sides,
 * active auto-push up to {@link Integer#MAX_VALUE} FE/t per port, redstone gating,
 * overflow-safe comparator output, and item charge/discharge slots.
 */
public class HvCapacitorLogic implements
        IMultiblockLogic<HvCapacitorState>,
        IServerTickableComponent<HvCapacitorState>,
        IClientTickableComponent<HvCapacitorState> {

    @Override
    public HvCapacitorState createInitialState(IInitialMultiblockContext<HvCapacitorState> context) {
        return new HvCapacitorState(context.getMarkDirtyRunnable(), context.getSyncRunnable());
    }

    @Override
    public Function<BlockPos, VoxelShape> shapeGetter(ShapeType forType) {
        return HvCapacitorStructure.INSTANCE::getShape;
    }

    @Override
    public void registerCapabilities(CapabilityRegistrar<HvCapacitorState> registrar) {
        for (HvCapacitorStructure.CapPortDef port : HvCapacitorStructure.PORTS) {
            final int idx = port.index();
            registrar.registerAtOrNull(
                    Capabilities.EnergyStorage.BLOCK,
                    new CapabilityPosition(port.pos(), port.face()),
                    state -> state.portConfigs[idx] == IOSideConfig.NONE ? null : state.portViews[idx]
            );
        }
    }

    @Override
    public void tickServer(IMultiblockContext<HvCapacitorState> context) {
        HvCapacitorState state = context.getState();
        state.tickCounter++;
        state.lastRsAllowed = state.rsState.isEnabled(context);

        Level level = context.getLevel().getRawLevel();

        // 1. Charge & discharge items in dedicated slots
        chargeItems(state);
        dischargeItems(state);

        // 2. Actively push energy from all OUTPUT ports (each capped at Integer.MAX_VALUE)
        if (state.allowsOutput() && state.energy.getLongEnergyStored() > 0L) {
            for (HvCapacitorStructure.CapPortDef port : HvCapacitorStructure.PORTS) {
                if (state.portConfigs[port.index()] != IOSideConfig.OUTPUT) {
                    continue;
                }
                long stored = state.energy.getLongEnergyStored();
                if (stored <= 0L) {
                    break;
                }
                Direction worldOutDir = context.getLevel().toAbsolute(port.face());
                BlockPos targetPos = context.getLevel().toAbsolute(port.pos()).relative(worldOutDir);
                IEnergyStorage neighbor = level.getCapability(
                        Capabilities.EnergyStorage.BLOCK, targetPos, worldOutDir.getOpposite());
                if (neighbor == null || !neighbor.canReceive()) {
                    continue;
                }
                int offer = (int) Math.min(Integer.MAX_VALUE, stored);
                int accepted = neighbor.receiveEnergy(offer, false);
                if (accepted > 0) {
                    state.energy.extractLongEnergy(accepted, false);
                }
            }
        }

        // 3. Update rolling 20-tick net FE/t window & sync throttled every 10 ticks
        if (state.energy.tickFlowWindow()) {
            state.dirtySync = true;
        }
        if (state.dirtySync && state.tickCounter % 10 == 0) {
            state.dirtySync = false;
            context.requestMasterBESync();
        }
    }

    private static void chargeItems(HvCapacitorState state) {
        for (int slot = HvCapacitorState.SLOT_CHARGE_0; slot <= HvCapacitorState.SLOT_CHARGE_1; slot++) {
            long stored = state.energy.getLongEnergyStored();
            if (stored <= 0L) {
                return;
            }
            ItemStack stack = state.inventory.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            IEnergyStorage itemCap = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (itemCap == null || !itemCap.canReceive()) {
                continue;
            }
            int offer = (int) Math.min(Integer.MAX_VALUE, stored);
            int accepted = itemCap.receiveEnergy(offer, false);
            if (accepted > 0) {
                state.energy.extractLongEnergy(accepted, false);
            }
        }
    }

    private static void dischargeItems(HvCapacitorState state) {
        for (int slot = HvCapacitorState.SLOT_DISCHARGE_0; slot <= HvCapacitorState.SLOT_DISCHARGE_1; slot++) {
            long space = state.energy.getLongMaxEnergyStored() - state.energy.getLongEnergyStored();
            if (space <= 0L) {
                return;
            }
            ItemStack stack = state.inventory.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            IEnergyStorage itemCap = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (itemCap == null || !itemCap.canExtract()) {
                continue;
            }
            int want = (int) Math.min(Integer.MAX_VALUE, space);
            int extracted = itemCap.extractEnergy(want, false);
            if (extracted > 0) {
                state.energy.receiveLongEnergy(extracted, false);
            }
        }
    }

    @Override
    public void tickClient(IMultiblockContext<HvCapacitorState> context) {
        HvCapacitorState state = context.getState();
        if (!state.clientModelRefreshed
                && MultiblockInventoryUtils.refreshFormedModels(context, HvCapacitorStructure.INSTANCE)) {
            state.clientModelRefreshed = true;
            state.lastRenderedPortVersion = state.clientPortConfigVersion;
        }

        float targetFill = Mth.clamp((float) ((double) state.clientEnergy / Math.max(1L, state.clientCapacity)), 0.0F, 1.0F);
        state.smoothFillRatio = Mth.lerp(0.12F, state.smoothFillRatio, targetFill);

        // Refresh port model data immediately in world whenever portConfigVersion changes!
        if (state.lastRenderedPortVersion != state.clientPortConfigVersion) {
            state.lastRenderedPortVersion = state.clientPortConfigVersion;
            Level rawLevel = context.getLevel().getRawLevel();
            for (HvCapacitorStructure.CapPortDef port : HvCapacitorStructure.PORTS) {
                BlockPos worldPos = context.getLevel().toAbsolute(port.pos());
                var be = rawLevel.getBlockEntity(worldPos);
                if (be != null) {
                    be.requestModelDataUpdate();
                }
                BlockState bs = rawLevel.getBlockState(worldPos);
                rawLevel.sendBlockUpdated(worldPos, bs, bs, 8);
            }
        }

        // Throttled HV electric spark when charging/discharging heavily
        if (Math.abs(state.clientNetFePerTick) > 50_000L && context.getLevel().shouldTickModulo(16)) {
            Level level = context.getLevel().getRawLevel();
            RandomSource rng = level.random;
            HvCapacitorStructure.CapPortDef top = HvCapacitorStructure.PORTS.get(rng.nextInt(3));
            Vec3 p = context.getLevel().toAbsolute(new Vec3(top.pos().getX() + 0.5, top.pos().getY() + 1.02, top.pos().getZ() + 0.5));
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z,
                    (rng.nextDouble() - 0.5) * 0.08, 0.04, (rng.nextDouble() - 0.5) * 0.08);
        }
    }

    @Override
    public ItemInteractionResult click(
            IMultiblockContext<HvCapacitorState> context,
            BlockPos posInMultiblock,
            Player player,
            InteractionHand hand,
            BlockHitResult absoluteHit,
            boolean isClient
    ) {
        ItemStack held = player.getItemInHand(hand);
        if (posInMultiblock.equals(HvCapacitorStructure.REDSTONE_POS) && held.is(net.minecraft.world.item.Items.LEVER)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean hammer = MultiblockInventoryUtils.isHammer(held);

        if (hammer && posInMultiblock.equals(HvCapacitorStructure.REDSTONE_POS)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        HvCapacitorStructure.CapPortDef port = HvCapacitorStructure.findPort(posInMultiblock);
        if (hammer && port != null) {
            if (!isClient) {
                HvCapacitorState state = context.getState();
                IOSideConfig next = state.cyclePort(port.index());
                refreshPortNeighbors(context, port);
                Level rawLevel = context.getLevel().getRawLevel();
                BlockPos worldPos = context.getLevel().toAbsolute(port.pos());
                rawLevel.playSound(null, worldPos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.7F, 1.15F);
                player.displayClientMessage(Component.translatable(
                        "msg.crust_to_cosmos.cap_port_changed",
                        Component.translatable("gui.crust_to_cosmos.cap.port." + port.key()),
                        Component.translatable("gui.crust_to_cosmos.cap.mode." + next.getSerializedName())
                ), true);
            }
            return ItemInteractionResult.sidedSuccess(isClient);
        }

        if (isClient) {
            return ItemInteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos masterWorld = context.getLevel().toAbsolute(HvCapacitorStructure.MASTER_POS);
            serverPlayer.openMenu(new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.crust_to_cosmos.hv_capacitor_bank");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                    return new HvCapacitorMenu(containerId, inv, context, masterWorld);
                }
            }, buf -> buf.writeBlockPos(masterWorld));
        }
        return ItemInteractionResult.CONSUME;
    }

    public static void refreshPortNeighbors(IMultiblockContext<HvCapacitorState> context, HvCapacitorStructure.CapPortDef port) {
        Level rawLevel = context.getLevel().getRawLevel();
        BlockPos worldPos = context.getLevel().toAbsolute(port.pos());
        rawLevel.invalidateCapabilities(worldPos);
        BlockState bs = rawLevel.getBlockState(worldPos);
        rawLevel.updateNeighborsAt(worldPos, bs.getBlock());
        rawLevel.sendBlockUpdated(worldPos, bs, bs, 3);
    }

    @Override
    public void dropExtraItems(HvCapacitorState state, Consumer<ItemStack> drop) {
        MBInventoryUtils.dropItems(state.inventory, drop);
    }
}
