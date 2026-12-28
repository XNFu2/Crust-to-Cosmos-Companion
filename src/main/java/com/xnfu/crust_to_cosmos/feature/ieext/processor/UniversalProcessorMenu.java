package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.IeExtSyncPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtActionHandler;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockMenu;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * Container menu for the 5x5x3 Universal High-Pressure Processor.
 * Enforces anti-contamination empty checks when switching modes.
 */
public class UniversalProcessorMenu extends CtcMultiblockMenu implements IeExtActionHandler {
    public static final int ACTION_SET_MODE = 1;
    public static final int ACTION_CLEAR_IN_TANK = 2;
    public static final int ACTION_CLEAR_OUT_TANK = 3;
    public static final int ACTION_TOGGLE_AUTO_EXPORT = 4;

    private final UniversalProcessorState state;
    private final Player player;
    private int syncTick = 0;
    private CompoundTag lastSentSyncTag = null;

    // Client-synced mirror
    public ProcessorMode mode = ProcessorMode.SQUEEZER;
    public long energy = 0L;
    public long energyCapacity = 4_000_000L;
    public int progress = 0;
    public int totalTicks = 0;
    public int parallel = 0;
    public UniversalProcessorState.Status status = UniversalProcessorState.Status.IDLE;
    public boolean autoExport = true;
    public boolean isEmptyForSwitch = true;
    public FluidStack inFluid0 = FluidStack.EMPTY;
    public FluidStack inFluid1 = FluidStack.EMPTY;
    public FluidStack outFluid = FluidStack.EMPTY;

    public UniversalProcessorMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos());
    }

    public UniversalProcessorMenu(int id, Inventory inv, IMultiblockContext<UniversalProcessorState> context, BlockPos masterPos) {
        super(IeExtRegistration.UNIVERSAL_PROCESSOR_MENU.get(), id, masterPos, context);
        this.state = context != null ? context.getState() : null;
        this.player = inv.player;

        ItemStackHandler handler = state != null ? state.inventory : new ItemStackHandler(UniversalProcessorState.TOTAL_SLOTS);
        // 3x2 input item slots
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 3; c++) {
                addSlot(new SlotItemHandler(handler, UniversalProcessorState.SLOT_IN_START + r * 3 + c, 11 + c * 18, 55 + r * 18));
            }
        }
        // 2x2 output item slots
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                addSlot(new SlotItemHandler(handler, UniversalProcessorState.SLOT_OUT_START + r * 2 + c, 147 + c * 18, 55 + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }
                });
            }
        }

        // Player inventory (230x210)
        int invX = 35;
        int invY = 128;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                addSlot(new Slot(inv, c + r * 9 + 9, invX + c * 18, invY + r * 18));
            }
        }
        for (int c = 0; c < 9; c++) {
            addSlot(new Slot(inv, c, invX + c * 18, invY + 58));
        }
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (state != null && player instanceof ServerPlayer sp && syncTick++ % 4 == 0) {
            CompoundTag tag = state.buildGuiSyncTag(sp.level().registryAccess());
            if (!tag.equals(lastSentSyncTag)) {
                lastSentSyncTag = tag;
                ModNetwork.sendIeExtSync(sp, new IeExtSyncPayload(
                        IeExtActionPayload.KIND_PROCESSOR,
                        masterPos,
                        tag
                ));
            }
        }
    }

    @Override
    public void applyIeExtSync(CompoundTag tag) {
        var reg = player.level().registryAccess();
        this.mode = ProcessorMode.byOrdinal(tag.getInt("mode"));
        this.energy = tag.getLong("energy");
        this.energyCapacity = Math.max(1L, tag.getLong("cap"));
        this.progress = tag.getInt("prog");
        this.totalTicks = tag.getInt("tot");
        this.parallel = tag.getInt("par");
        this.status = UniversalProcessorState.Status.byOrdinal(tag.getInt("status"));
        this.autoExport = !tag.contains("autoExport") || tag.getBoolean("autoExport");
        this.isEmptyForSwitch = tag.getBoolean("empty");
        this.inFluid0 = tag.contains("in0")
                ? MultiblockInventoryUtils.readFluidTankFromNbt(reg, tag.getCompound("in0"), UniversalProcessorState.TANK_CAPACITY)
                : FluidStack.EMPTY;
        this.inFluid1 = tag.contains("in1")
                ? MultiblockInventoryUtils.readFluidTankFromNbt(reg, tag.getCompound("in1"), UniversalProcessorState.TANK_CAPACITY)
                : FluidStack.EMPTY;
        this.outFluid = tag.contains("outF")
                ? MultiblockInventoryUtils.readFluidTankFromNbt(reg, tag.getCompound("outF"), UniversalProcessorState.TANK_CAPACITY)
                : FluidStack.EMPTY;
    }

    @Override
    public int getMachineKind() {
        return IeExtActionPayload.KIND_PROCESSOR;
    }

    @Override
    public BlockPos getMasterPos() {
        return masterPos;
    }

    @Override
    public void handleIeExtAction(ServerPlayer sp, int actionId, int index, String extra) {
        if (state == null) {
            return;
        }
        switch (actionId) {
            case ACTION_SET_MODE -> {
                ProcessorMode target = ProcessorMode.byOrdinal(index);
                if (!target.isEnabled()) {
                    return;
                }
                if (target != state.mode) {
                    if (!state.isCompletelyEmpty()) {
                        sp.displayClientMessage(Component.translatable("msg.crust_to_cosmos.processor_must_be_empty"), true);
                        return;
                    }
                    state.mode = target;
                    state.notifyChanged();
                }
            }
            case ACTION_CLEAR_IN_TANK -> {
                if (index >= 0 && index < UniversalProcessorState.INPUT_TANKS) {
                    state.inputTanks[index].setFluid(FluidStack.EMPTY);
                    state.notifyChanged();
                }
            }
            case ACTION_CLEAR_OUT_TANK -> {
                state.outputTank.setFluid(FluidStack.EMPTY);
                state.notifyChanged();
            }
            case ACTION_TOGGLE_AUTO_EXPORT -> {
                state.autoExport = !state.autoExport;
                state.notifyChanged();
            }
            default -> {
            }
        }
        CompoundTag tag = state.buildGuiSyncTag(sp.level().registryAccess());
        lastSentSyncTag = tag;
        ModNetwork.sendIeExtSync(sp, new IeExtSyncPayload(
                IeExtActionPayload.KIND_PROCESSOR,
                masterPos,
                tag
        ));
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int machineSlots = UniversalProcessorState.TOTAL_SLOTS;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, this.slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (!moveItemStackTo(stack, UniversalProcessorState.SLOT_IN_START, UniversalProcessorState.SLOT_IN_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }
}
