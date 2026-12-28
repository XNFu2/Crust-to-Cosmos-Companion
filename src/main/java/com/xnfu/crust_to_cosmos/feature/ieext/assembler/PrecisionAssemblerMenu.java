package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.common.items.EngineersBlueprintItem;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.List;

/**
 * Container menu for the Precision Blueprint Assembly Line (8 blueprints + 12 in + 4 out + 1 tank).
 */
public class PrecisionAssemblerMenu extends CtcMultiblockMenu implements IeExtActionHandler {
    public static final int ACTION_TOGGLE_LOCK = 1;
    public static final int ACTION_CYCLE_PREV = 2;
    public static final int ACTION_CYCLE_NEXT = 3;
    public static final int ACTION_CLEAR_TANK = 4;
    public static final int ACTION_TOGGLE_AUTO_EXPORT = 5;

    private final PrecisionAssemblerState state;
    private final Player player;
    private int syncTick = 0;
    private CompoundTag lastSentSyncTag = null;

    // Client-synced mirror
    public long energy = 0L;
    public long energyCapacity = 2_000_000L;
    public int progress = 0;
    public int totalTicks = 0;
    public int parallel = 0;
    public PrecisionAssemblerState.Status status = PrecisionAssemblerState.Status.IDLE;
    public boolean recipeLocked = false;
    public boolean autoExport = true;
    public ResourceLocation activeRecipeId = null;
    public ResourceLocation lockedRecipeId = null;
    public FluidStack inputFluid = FluidStack.EMPTY;

    public PrecisionAssemblerMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos());
    }

    public PrecisionAssemblerMenu(int id, Inventory inv, IMultiblockContext<PrecisionAssemblerState> context, BlockPos masterPos) {
        super(IeExtRegistration.PRECISION_ASSEMBLER_MENU.get(), id, masterPos, context);
        this.state = context != null ? context.getState() : null;
        this.player = inv.player;

        ItemStackHandler handler = state != null ? state.inventory : new ItemStackHandler(PrecisionAssemblerState.TOTAL_SLOTS);
        // 8 blueprint slots in top row
        for (int i = 0; i < 8; i++) {
            addSlot(new SlotItemHandler(handler, PrecisionAssemblerState.SLOT_BP_START + i, 11 + i * 18, 27) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.getItem() instanceof EngineersBlueprintItem;
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
        // 4x3 input slots
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 4; c++) {
                addSlot(new SlotItemHandler(handler, PrecisionAssemblerState.SLOT_IN_START + r * 4 + c, 11 + c * 18, 53 + r * 18));
            }
        }
        // 2x2 output slots
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                addSlot(new SlotItemHandler(handler, PrecisionAssemblerState.SLOT_OUT_START + r * 2 + c, 162 + c * 18, 58 + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }
                });
            }
        }

        // Player inventory (230x220)
        int invX = 35;
        int invY = 138;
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
                        IeExtActionPayload.KIND_ASSEMBLER,
                        masterPos,
                        tag
                ));
            }
        }
    }

    @Override
    public void applyIeExtSync(CompoundTag tag) {
        this.energy = tag.getLong("energy");
        this.energyCapacity = Math.max(1L, tag.getLong("cap"));
        this.progress = tag.getInt("prog");
        this.totalTicks = tag.getInt("tot");
        this.parallel = tag.getInt("par");
        this.status = PrecisionAssemblerState.Status.byOrdinal(tag.getInt("status"));
        this.recipeLocked = tag.getBoolean("locked");
        this.autoExport = !tag.contains("autoExport") || tag.getBoolean("autoExport");
        this.activeRecipeId = tag.contains("actRid") ? ResourceLocation.tryParse(tag.getString("actRid")) : null;
        this.lockedRecipeId = tag.contains("lockRid") ? ResourceLocation.tryParse(tag.getString("lockRid")) : null;
        this.inputFluid = tag.contains("tank")
                ? MultiblockInventoryUtils.readFluidTankFromNbt(player.level().registryAccess(), tag.getCompound("tank"), PrecisionAssemblerState.TANK_CAPACITY)
                : FluidStack.EMPTY;
    }

    @Override
    public int getMachineKind() {
        return IeExtActionPayload.KIND_ASSEMBLER;
    }

    @Override
    public BlockPos getMasterPos() {
        return masterPos;
    }

    @Override
    public void handleIeExtAction(ServerPlayer sp, int actionId, int index, String extra) {
        if (state == null) return;
        switch (actionId) {
            case ACTION_TOGGLE_LOCK -> {
                if (!state.recipeLocked) {
                    ResourceLocation cur = state.lastMatchedRecipeId != null ? state.lastMatchedRecipeId : state.lockedRecipeId;
                    if (cur != null) {
                        state.lockedRecipeId = cur;
                        state.recipeLocked = true;
                    }
                } else {
                    state.recipeLocked = false;
                }
                state.notifyChanged();
            }
            case ACTION_CYCLE_PREV, ACTION_CYCLE_NEXT -> {
                List<ResourceLocation> avail = PrecisionAssemblerLogic.collectAvailableRecipeIds(state, sp.level());
                if (!avail.isEmpty()) {
                    int idx = state.lockedRecipeId != null ? avail.indexOf(state.lockedRecipeId) : -1;
                    int delta = (actionId == ACTION_CYCLE_NEXT) ? 1 : -1;
                    int nextIdx = (idx < 0) ? 0 : Math.floorMod(idx + delta, avail.size());
                    state.lockedRecipeId = avail.get(nextIdx);
                    state.recipeLocked = true;
                    state.notifyChanged();
                }
            }
            case ACTION_CLEAR_TANK -> {
                state.fluidTank.setFluid(FluidStack.EMPTY);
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
                IeExtActionPayload.KIND_ASSEMBLER,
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
        int machineSlots = PrecisionAssemblerState.TOTAL_SLOTS;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, this.slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (stack.getItem() instanceof EngineersBlueprintItem) {
                if (!moveItemStackTo(stack, PrecisionAssemblerState.SLOT_BP_START, PrecisionAssemblerState.SLOT_BP_END, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, PrecisionAssemblerState.SLOT_IN_START, PrecisionAssemblerState.SLOT_IN_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }
}
