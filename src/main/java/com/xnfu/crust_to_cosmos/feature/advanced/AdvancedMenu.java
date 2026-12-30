package com.xnfu.crust_to_cosmos.feature.advanced;

import com.xnfu.crust_to_cosmos.core.network.AdvancedPanelPayload;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.*;

public final class AdvancedMenu extends AbstractContainerMenu {
    public static final int EXPORT = 1, MODE = 2, CLEAR_TANK = 3;
    public static final int BANK_SIZE = BANK, MACHINE_SLOTS = SLOTS;
    public final AdvancedMachine machine;
    public final BlockPos masterPos;
    private final BlockPos access;
    private final Player owner;
    private final AdvancedState state;
    private CompoundTag last;
    private int tick;

    public int parallelUpgrades, speedUpgrades, efficiencyUpgrades;
    public int energy, progress, time, parallel, power;
    public Status status = Status.IDLE;
    public boolean export, secondary;
    public FluidStack fluid = FluidStack.EMPTY;

    AdvancedMenu(AdvancedMachine machine, int id, Inventory inv, AdvancedState storageState,
                 BlockPos master, BlockPos access) {
        super(machine.menu(), id);
        this.masterPos = master;
        this.access = access;
        this.machine = machine;
        owner = inv.player;
        state = storageState;
        var storage = state != null ? state.inventory : new ItemStackHandler(SLOTS);
        for (int i = 0; i < SLOTS; i++) {
            int x = (i < BANK ? 11 : 167) + 18 * (i % 6);
            int y = 27 + 18 * ((i % BANK) / 6);
            addSlot(new SlotItemHandler(storage, i, x, y) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return index < BANK && super.mayPlace(stack);
                }
                @Override public void setChanged() {
                    super.setChanged();
                    // Shift-merges change a live stack in place, bypassing ItemStackHandler.insertItem.
                    if (state != null) {
                        if (index < BANK) state.changed = true;
                        else state.outputChanged = true;
                        state.markDirty.run();
                    }
                }
            });
        }
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, 71 + 18 * (i % 9), 136 + 18 * (i / 9)));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, 71 + 18 * i, 194));
    }

    @Override
    public boolean stillValid(Player player) {
        var level = player.level();
        return player == owner && player.canInteractWithBlock(access, 4.0)
                && level.hasChunkAt(masterPos) && level.hasChunkAt(access)
                && level.getBlockEntity(masterPos) instanceof AdvancedBlockEntity master
                && master.isMaster() && master.machine() == machine && !master.isLegacy()
                && (state == null || master.state() == state)
                && level.getBlockEntity(access) instanceof AdvancedBlockEntity part && part.master() == master;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack source = slot.getItem(), before = source.copy();
        boolean moved = index < SLOTS ? moveItemStackTo(source, SLOTS, slots.size(), true)
                : moveItemStackTo(source, 0, BANK, false);
        if (!moved) return ItemStack.EMPTY;
        if (source.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (state == null || !(owner instanceof ServerPlayer server) || tick++ % 4 != 0) return;
        CompoundTag tag = state.panel(server.level().registryAccess());
        if (!tag.equals(last)) {
            last = tag;
            PacketDistributor.sendToPlayer(server, new AdvancedPanelPayload(containerId, masterPos, tag));
        }
    }

    @Override
    public boolean clickMenuButton(Player server, int action) {
        if (state == null || server != owner || !stillValid(server)) return false;
        switch (action) {
            case EXPORT -> state.export = !state.export;
            case MODE -> {
                if (machine != AdvancedMachine.SEPARATOR || state.job != null) return false;
                state.secondary = !state.secondary;
                state.changed = true;
            }
            case CLEAR_TANK -> {
                if (state.tank.isEmpty()) return false;
                state.tank.setFluid(FluidStack.EMPTY);
                state.changed = true;
            }
            default -> { return false; }
        }
        state.markDirty.run();
        tick = 0;
        return true;
    }

    public void applyPanel(CompoundTag tag) {
        energy = tag.getInt("energy");
        progress = tag.getInt("progress");
        time = tag.getInt("time");
        parallel = tag.getInt("parallel");
        parallelUpgrades = tag.getInt("parallelUpgrades");
        speedUpgrades = tag.getInt("speedUpgrades");
        efficiencyUpgrades = tag.getInt("efficiencyUpgrades");
        power = tag.getInt("power");
        export = tag.getBoolean("export");
        secondary = tag.getBoolean("secondary");
        status = Status.values()[tag.getInt("status")];
        var tank = new FluidTank(TANK_CAPACITY);
        tank.readFromNBT(owner.level().registryAccess(), tag.getCompound("tank"));
        fluid = tank.getFluid();
    }
}
