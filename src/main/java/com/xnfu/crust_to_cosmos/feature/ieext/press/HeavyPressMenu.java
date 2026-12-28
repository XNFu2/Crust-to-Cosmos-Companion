package com.xnfu.crust_to_cosmos.feature.ieext.press;

import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.IeExtSyncPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtActionHandler;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.Arrays;

/**
 * Container menu for the Heavy Multi-Station Metal Press (10 stations plus shared 3x3 I/O).
 */
public class HeavyPressMenu extends CtcMultiblockMenu implements IeExtActionHandler {
    public static final int ACTION_TOGGLE_MOLD = 1;
    public static final int ACTION_LOCK_MOLD = 2;
    public static final int ACTION_SET_FILTER = 3;
    public static final int ACTION_CLEAR_FILTER = 4;
    public static final int ACTION_TOGGLE_AUTO_EXPORT = 5;

    static final int PANEL_HEIGHT = 150;
    static final int FEED_Y = 24, MOLD_Y = 42, GRID_Y = 91;

    static int stationX(int station) {
        return 16 + station * 20;
    }

    private final HeavyPressState state;
    private final Player player;
    private int syncTick = 0;
    private int lastSettings = -1;
    private HeavyPressState.Status lastStatus;
    private HeavyPressState.ActiveJob lastJob;
    private int lastProgress;
    private long lastEnergy, lastCapacity;

    // Client-synced mirror
    public long energy = 0L;
    public long energyCapacity = 2_000_000L;
    public int progress = 0;
    public int totalTicks = 0;
    public int parallel = 0;
    public int stationMask;
    public HeavyPressState.Status status = HeavyPressState.Status.IDLE;
    public int lockedMoldSlot = -1;
    public boolean autoExport = true;
    public final boolean[] moldEnabled = new boolean[HeavyPressState.MOLD_COUNT];
    public final ItemStack[] moldFilter = new ItemStack[HeavyPressState.MOLD_COUNT];

    public HeavyPressMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos());
    }

    public HeavyPressMenu(int id, Inventory inv, IMultiblockContext<HeavyPressState> context, BlockPos masterPos) {
        super(IeExtRegistration.HEAVY_PRESS_MENU.get(), id, masterPos, context);
        this.state = context != null ? context.getState() : null;
        this.player = inv.player;
        Arrays.fill(moldEnabled, true);
        Arrays.fill(moldFilter, ItemStack.EMPTY);

        if (state != null) {
            state.setLevelHint(inv.player.level());
        }
        ItemStackHandler handler = state != null ? state.inventory : new ItemStackHandler(HeavyPressState.TOTAL_SLOTS);

        // Keep legacy menu and handler indices 0..27 identical.
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            addSlot(new SlotItemHandler(handler, i, stationX(i), MOLD_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return MetalPressRecipe.isValidMold(player.level(), stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }

        // 3x3 input slots (left)
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                addSlot(new SlotItemHandler(handler, HeavyPressState.SLOT_IN_START + r * 3 + c, 16 + c * 18, GRID_Y + r * 18));
            }
        }
        // 3x3 output slots (right)
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                addSlot(new SlotItemHandler(handler, HeavyPressState.SLOT_OUT_START + r * 3 + c, 144 + c * 18, GRID_Y + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }
                });
            }
        }

        // Manual placement and the corresponding rear port select a station.
        // Shift-click from a player continues to use the shared feed.
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            addSlot(new SlotItemHandler(handler, HeavyPressState.SLOT_DEDICATED_START + i, stationX(i), FEED_Y));
        }

        int invX = 35;
        int invY = PANEL_HEIGHT + 8;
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
    protected double maxValidDistanceSqr() {
        // Includes interacting with either end cabinet from creative reach.
        return 13 * 13;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (state != null && player instanceof ServerPlayer sp && syncTick++ % 4 == 0) syncIfChanged(sp);
    }

    private void syncIfChanged(ServerPlayer sp) {
        // A stationary GUI should not serialize ten ghost stacks. Progress changes
        // alone also need no block-render previews or repeated setting snapshots.
        boolean settings = lastSettings != state.settingsRevision;
        var job = state.activeJob;
        int progress = job == null ? 0 : job.progress;
        long stored = state.energy.getLongEnergyStored(), capacity = state.energy.getLongMaxEnergyStored();
        if (!settings && lastStatus == state.status && lastJob == job && lastProgress == progress
                && lastEnergy == stored && lastCapacity == capacity) return;
        lastSettings = state.settingsRevision;
        lastStatus = state.status;
        lastJob = job;
        lastProgress = progress;
        lastEnergy = stored;
        lastCapacity = capacity;
        ModNetwork.sendIeExtSync(sp, new IeExtSyncPayload(IeExtActionPayload.KIND_PRESS, masterPos,
                state.buildGuiSyncTag(sp.level().registryAccess(), settings)));
    }

    @Override
    public void applyIeExtSync(CompoundTag tag) {
        this.energy = tag.getLong("energy");
        this.energyCapacity = Math.max(1L, tag.getLong("cap"));
        this.progress = tag.getInt("prog");
        this.totalTicks = tag.getInt("tot");
        this.parallel = tag.getInt("par");
        this.stationMask = tag.getInt("stationMask");
        this.status = HeavyPressState.Status.byOrdinal(tag.getInt("status"));
        if (!tag.contains("moldEn")) return;
        this.lockedMoldSlot = tag.contains("lockedMold") ? tag.getInt("lockedMold") : -1;
        this.autoExport = !tag.contains("autoExport") || tag.getBoolean("autoExport");
        byte[] en = tag.getByteArray("moldEn");
        if (en.length == HeavyPressState.MOLD_COUNT) {
            for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) moldEnabled[i] = en[i] != 0;
        }
        ListTag filters = tag.getList("moldFilters", Tag.TAG_COMPOUND);
        var reg = player.level().registryAccess();
        for (int i = 0; i < Math.min(HeavyPressState.MOLD_COUNT, filters.size()); i++) {
            CompoundTag ft = filters.getCompound(i);
            moldFilter[i] = ft.contains("item")
                    ? ItemStack.parse(reg, ft.getCompound("item")).orElse(ItemStack.EMPTY)
                    : ItemStack.EMPTY;
        }
    }

    @Override
    public int getMachineKind() {
        return IeExtActionPayload.KIND_PRESS;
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
            case ACTION_TOGGLE_MOLD -> {
                if (index >= 0 && index < HeavyPressState.MOLD_COUNT) {
                    state.moldEnabled[index] = !state.moldEnabled[index];
                    state.notifyChanged();
                }
            }
            case ACTION_LOCK_MOLD -> {
                if (index >= 0 && index < HeavyPressState.MOLD_COUNT) {
                    state.lockedMoldSlot = (state.lockedMoldSlot == index) ? -1 : index;
                    state.notifyChanged();
                }
            }
            case ACTION_SET_FILTER -> {
                if (index >= 0 && index < HeavyPressState.MOLD_COUNT) {
                    ItemStack carried = getCarried();
                    state.moldFilter[index] = carried.isEmpty() ? ItemStack.EMPTY : carried.copyWithCount(1);
                    state.notifyChanged();
                }
            }
            case ACTION_CLEAR_FILTER -> {
                if (index >= 0 && index < HeavyPressState.MOLD_COUNT) {
                    state.moldFilter[index] = ItemStack.EMPTY;
                    state.notifyChanged();
                }
            }
            case ACTION_TOGGLE_AUTO_EXPORT -> {
                state.autoExport = !state.autoExport;
                state.notifyChanged();
            }
            default -> {
            }
        }
        syncIfChanged(sp);
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int machineSlots = HeavyPressState.TOTAL_SLOTS;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, this.slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (MetalPressRecipe.isValidMold(p.level(), stack)) {
                if (!moveItemStackTo(stack, 0, HeavyPressState.SLOT_MOLD_END, false)) {
                    if (!moveItemStackTo(stack, HeavyPressState.SLOT_IN_START, HeavyPressState.SLOT_IN_END, false)) {
                        return ItemStack.EMPTY;
                    }
                }
            } else if (!moveItemStackTo(stack, HeavyPressState.SLOT_IN_START, HeavyPressState.SLOT_IN_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        // Shift-click may grow an existing stack in place without invoking the handler.
        if (state != null) state.notifyChanged();
        return copy;
    }
}
