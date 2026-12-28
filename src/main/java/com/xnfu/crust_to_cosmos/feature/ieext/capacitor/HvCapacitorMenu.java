package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.IeExtSyncPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtActionHandler;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * Container menu for the Large Industrial HV Capacitor Bank.
 */
public class HvCapacitorMenu extends CtcMultiblockMenu implements IeExtActionHandler {
    public static final int ACTION_CYCLE_PORT = 1;
    public static final int ACTION_CYCLE_RS_MODE = 2;

    private final IMultiblockContext<HvCapacitorState> context;
    private final HvCapacitorState state;
    private final Player player;
    private int syncTick = 0;
    private CompoundTag lastSentSyncTag = null;

    // Client-synced values
    public long energy = 0L;
    public long energyCapacity = 100_000_000_000L;
    public long netFePerTick = 0L;
    public HvCapacitorState.RedstoneMode redstoneMode = HvCapacitorState.RedstoneMode.GATE_OUTPUT;
    public boolean rsInverted = false;
    public final IOSideConfig[] portConfigs = new IOSideConfig[HvCapacitorState.PORT_COUNT];

    public HvCapacitorMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos());
    }

    public HvCapacitorMenu(int id, Inventory inv, IMultiblockContext<HvCapacitorState> context, BlockPos masterPos) {
        super(IeExtRegistration.HV_CAPACITOR_MENU.get(), id, masterPos, context);
        this.context = context;
        this.state = context != null ? context.getState() : null;
        this.player = inv.player;

        for (int i = 0; i < HvCapacitorState.PORT_COUNT; i++) {
            portConfigs[i] = HvCapacitorStructure.PORTS.get(i).defaultMode();
        }

        ItemStackHandler handler = state != null ? state.inventory : new ItemStackHandler(HvCapacitorState.TOTAL_SLOTS);
        // 2 charge slots (left)
        addSlot(energySlot(handler, 0, 20, 51));
        addSlot(energySlot(handler, 1, 20, 69));
        // 2 discharge slots (right)
        addSlot(energySlot(handler, 2, 177, 51));
        addSlot(energySlot(handler, 3, 177, 69));

        // Player inventory (centered for 230x208 GUI)
        int invX = 35;
        int invY = 126;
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
        if (state != null && player instanceof ServerPlayer sp) {
            if (syncTick++ % 4 == 0) {
                CompoundTag tag = state.buildGuiSyncTag(sp.level().registryAccess());
                if (!tag.equals(lastSentSyncTag)) {
                    lastSentSyncTag = tag;
                    ModNetwork.sendIeExtSync(sp, new IeExtSyncPayload(
                            IeExtActionPayload.KIND_CAPACITOR,
                            masterPos,
                            tag
                    ));
                }
            }
        }
    }

    @Override
    public void applyIeExtSync(CompoundTag tag) {
        this.energy = tag.getLong("energy");
        this.energyCapacity = Math.max(1L, tag.getLong("cap"));
        this.netFePerTick = tag.getLong("net");
        this.redstoneMode = HvCapacitorState.RedstoneMode.byOrdinal(tag.getInt("rsMode"));
        this.rsInverted = tag.getBoolean("rsInv");
        int[] cfgs = tag.getIntArray("ports");
        if (cfgs.length == HvCapacitorState.PORT_COUNT) {
            for (int i = 0; i < HvCapacitorState.PORT_COUNT; i++) {
                int ord = cfgs[i];
                if (ord >= 0 && ord < IOSideConfig.VALUES.length) {
                    portConfigs[i] = IOSideConfig.VALUES[ord];
                }
            }
        }
    }

    @Override
    public int getMachineKind() {
        return IeExtActionPayload.KIND_CAPACITOR;
    }

    @Override
    public BlockPos getMasterPos() {
        return masterPos;
    }

    @Override
    public void handleIeExtAction(ServerPlayer sp, int actionId, int index, String extra) {
        if (state == null || context == null) {
            return;
        }
        if (actionId == ACTION_CYCLE_PORT && index >= 0 && index < HvCapacitorState.PORT_COUNT) {
            state.cyclePort(index);
            HvCapacitorLogic.refreshPortNeighbors(context, HvCapacitorStructure.PORTS.get(index));
        } else if (actionId == ACTION_CYCLE_RS_MODE) {
            state.redstoneMode = state.redstoneMode.next();
            state.notifyChanged();
        }
        CompoundTag tag = state.buildGuiSyncTag(sp.level().registryAccess());
        lastSentSyncTag = tag;
        ModNetwork.sendIeExtSync(sp, new IeExtSyncPayload(
                IeExtActionPayload.KIND_CAPACITOR,
                masterPos,
                tag
        ));
    }

    private static SlotItemHandler energySlot(ItemStackHandler handler, int index, int x, int y) {
        return new SlotItemHandler(handler, index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getCapability(Capabilities.EnergyStorage.ITEM) != null;
            }
        };
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int machineSlots = HvCapacitorState.TOTAL_SLOTS;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (stack.getCapability(Capabilities.EnergyStorage.ITEM) != null) {
                if (!moveItemStackTo(stack, 0, machineSlots, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
