package com.xnfu.crust_to_cosmos.feature.ieext.press;

import blusunrize.immersiveengineering.api.crafting.cache.CachedRecipeList;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.function.Consumer;
import java.util.function.Function;

/** Ten individually fed press stations sharing a common input, output and energy budget. */
public class HeavyPressLogic implements
        IMultiblockLogic<HeavyPressState>,
        IServerTickableComponent<HeavyPressState>,
        IClientTickableComponent<HeavyPressState> {

    @Override
    public HeavyPressState createInitialState(IInitialMultiblockContext<HeavyPressState> context) {
        return new HeavyPressState(context.getMarkDirtyRunnable(), context.getSyncRunnable());
    }

    @Override
    public Function<BlockPos, VoxelShape> shapeGetter(ShapeType forType) {
        return HeavyPressStructure.INSTANCE::getShape;
    }

    @Override
    public void registerCapabilities(CapabilityRegistrar<HeavyPressState> registrar) {
        registrar.registerAtOrNull(
                Capabilities.EnergyStorage.BLOCK,
                new CapabilityPosition(HeavyPressStructure.ENERGY_IN, Faces.UP),
                state -> state.energyInputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(HeavyPressStructure.ITEM_IN, Faces.WEST_X0),
                state -> state.inputView
        );
        registrar.registerAtOrNull(
                Capabilities.ItemHandler.BLOCK,
                new CapabilityPosition(HeavyPressStructure.ITEM_OUT, Faces.EAST_XMAX),
                state -> state.outputView
        );
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            int station = i;
            registrar.registerAtOrNull(Capabilities.ItemHandler.BLOCK,
                    new CapabilityPosition(HeavyPressStructure.DEDICATED_INPUTS.get(i), Faces.BACK),
                    state -> state.dedicatedViews[station]);
        }
    }

    @Override
    public void onEntityCollision(
            IMultiblockContext<HeavyPressState> context,
            BlockPos posInMultiblock,
            Entity entity
    ) {
        if (context.getLevel().getRawLevel().isClientSide || !(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive()) {
            return;
        }
        boolean shared = posInMultiblock.equals(HeavyPressStructure.ITEM_IN);
        int station = shared ? -1 : HeavyPressStructure.DEDICATED_INPUTS.indexOf(posInMultiblock);
        if (!shared && station < 0) {
            return;
        }
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty()) {
            return;
        }
        HeavyPressState state = context.getState();
        var input = shared ? state.inputView : state.dedicatedViews[station];
        ItemStack rem = stack;
        for (int slot = 0; slot < input.getSlots() && !rem.isEmpty(); slot++) {
            rem = input.insertItem(slot, rem, false);
        }
        if (rem.getCount() != stack.getCount()) {
            if (rem.isEmpty()) {
                itemEntity.discard();
            } else {
                itemEntity.setItem(rem);
            }
        }
    }

    @Override
    public void tickServer(IMultiblockContext<HeavyPressState> context) {
        HeavyPressState state = context.getState();
        Level level = context.getLevel().getRawLevel();
        state.setLevelHint(level);
        state.tickCounter++;

        if (state.autoExport && state.tickCounter % 10 == 0) {
            Direction outDir = context.getLevel().toAbsolute(Faces.EAST_XMAX);
            BlockPos target = context.getLevel().toAbsolute(HeavyPressStructure.ITEM_OUT).relative(outDir);
            MultiblockInventoryUtils.pushRangeToNeighbor(
                    level, target, outDir.getOpposite(),
                    state.inventory, HeavyPressState.SLOT_OUT_START, HeavyPressState.SLOT_OUT_END
            );
        }

        if (!state.rsState.isEnabled(context)) {
            if (state.status != HeavyPressState.Status.REDSTONE_DISABLED) {
                state.status = HeavyPressState.Status.REDSTONE_DISABLED;
                state.dirtySync = true;
            }
            flushSync(context, state);
            return;
        }

        if (state.activeJob != null) {
            HeavyPressState.ActiveJob job = state.activeJob;
            if (job.progress < job.totalTicks) {
                if (state.energy.extractLongEnergy(job.fePerTick, true) >= job.fePerTick) {
                    state.energy.extractLongEnergy(job.fePerTick, false);
                    job.progress++;
                    state.status = HeavyPressState.Status.RUNNING;
                    if (job.progress == job.totalTicks / 2) {
                        BlockPos center = context.getLevel().toAbsolute(HeavyPressStructure.MASTER_POS);
                        level.playSound(null, center, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.25F, 0.85F);
                    }
                    state.dirtySync = true;
                } else if (state.status != HeavyPressState.Status.NO_ENERGY) {
                    state.status = HeavyPressState.Status.NO_ENERGY;
                    state.dirtySync = true;
                }
            }
            if (job.progress >= job.totalTicks && (state.inputsDirty || state.status != HeavyPressState.Status.OUTPUT_FULL)) {
                state.inputsDirty = false;
                if (MultiblockInventoryUtils.canInsertAll(state.inventory, job.outputs,
                        HeavyPressState.SLOT_OUT_START, HeavyPressState.SLOT_OUT_END)) {
                    for (ItemStack s : job.outputs) {
                        MultiblockInventoryUtils.insertRange(state.inventory, s.copy(),
                                HeavyPressState.SLOT_OUT_START, HeavyPressState.SLOT_OUT_END);
                    }
                    state.activeJob = null;
                    state.status = HeavyPressState.Status.IDLE;
                    state.inputsDirty = true;
                    state.dirtySync = false;
                    context.markDirtyAndSync();
                } else if (state.status != HeavyPressState.Status.OUTPUT_FULL) {
                    state.status = HeavyPressState.Status.OUTPUT_FULL;
                    state.dirtySync = true;
                }
            }
        } else if (state.tickCounter % 4 == 0) {
            int revision = CachedRecipeList.getReloadCount();
            if (state.inputsDirty || state.recipeRevision != revision || state.status == HeavyPressState.Status.REDSTONE_DISABLED) {
                state.recipeRevision = revision;
                var previous = state.status;
                HeavyPressScheduler.start(state, level);
                state.inputsDirty = false;
                if (state.activeJob != null || state.status != previous) {
                    state.dirtySync = false;
                    context.markDirtyAndSync();
                }
            }
        }

        flushSync(context, state);
    }

    private static void flushSync(IMultiblockContext<HeavyPressState> context, HeavyPressState state) {
        if (state.dirtySync && state.tickCounter % 5 == 0) {
            state.dirtySync = false;
            context.requestMasterBESync();
        }
    }

    @Override
    public void tickClient(IMultiblockContext<HeavyPressState> context) {
        HeavyPressState state = context.getState();
        state.setLevelHint(context.getLevel().getRawLevel());
        if (!state.clientModelRefreshed
                && MultiblockInventoryUtils.refreshFormedModels(context, HeavyPressStructure.INSTANCE)) {
            state.clientModelRefreshed = true;
        }
        state.prevClientAnimPhase = state.clientAnimPhase;

        if (state.clientActive) {
            state.clientAnimPhase = (state.clientAnimPhase + 0.095F) % 1.0F;
            if (state.clientStationMask != 0 && context.getLevel().shouldTickModulo(6)) {
                Level level = context.getLevel().getRawLevel();
                RandomSource rng = level.random;
                int mask = state.clientStationMask;
                for (int n = rng.nextInt(Integer.bitCount(mask)); n > 0; n--) mask &= mask - 1;
                double stationX = 1.5 + Integer.numberOfTrailingZeros(mask);
                Vec3 sparkPos = context.getLevel().toAbsolute(new Vec3(stationX, 1.35, 3.45));
                level.addParticle(ParticleTypes.CRIT, sparkPos.x, sparkPos.y, sparkPos.z,
                        (rng.nextDouble() - 0.5) * 0.12, 0.06, (rng.nextDouble() - 0.5) * 0.12);
            }
        } else {
            // Smoothly return rams to resting top position
            state.clientAnimPhase = Mth.lerp(0.15F, state.clientAnimPhase, 0.0F);
        }
    }

    @Override
    public ItemInteractionResult click(
            IMultiblockContext<HeavyPressState> context,
            BlockPos posInMultiblock,
            Player player,
            InteractionHand hand,
            BlockHitResult absoluteHit,
            boolean isClient
    ) {
        if (posInMultiblock.equals(HeavyPressStructure.REDSTONE_POS)
                && player.getItemInHand(hand).is(net.minecraft.world.item.Items.LEVER)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (posInMultiblock.equals(HeavyPressStructure.REDSTONE_POS)
                && MultiblockInventoryUtils.isHammer(player.getItemInHand(hand))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (isClient) {
            return ItemInteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos masterWorld = context.getLevel().toAbsolute(HeavyPressStructure.MASTER_POS);
            serverPlayer.openMenu(new MenuProvider() {
                @Override
                public Component getDisplayName() {
                    return Component.translatable("block.crust_to_cosmos.heavy_metal_press");
                }

                @Override
                public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                    return new HeavyPressMenu(containerId, inv, context, masterWorld);
                }
            }, buf -> buf.writeBlockPos(masterWorld));
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void dropExtraItems(HeavyPressState state, Consumer<ItemStack> drop) {
        MBInventoryUtils.dropItems(state.inventory, drop);
    }
}
