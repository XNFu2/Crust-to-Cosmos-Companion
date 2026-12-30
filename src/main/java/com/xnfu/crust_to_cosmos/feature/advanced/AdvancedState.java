package com.xnfu.crust_to_cosmos.feature.advanced;

import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public final class AdvancedState {
    private static final int LEGACY_BANK = 16;
    static final int BANK = 24, SLOTS = 2 * BANK;
    public static final int PARALLEL_LIMIT = BatchSchedule.PARALLEL_LIMIT;
    public static final int TANK_CAPACITY = 96_000;
    public static final int POWER_LIMIT = BatchSchedule.POWER_LIMIT;
    public static final int CAPACITY = 64 * POWER_LIMIT;

    public enum Status { IDLE, RUNNING, NO_ENERGY, OUTPUT_FULL, REDSTONE_DISABLED }

    /** All in-flight item stacks are bounded by their normal stack sizes for disk serialization. */
    static final class Job {
        final BatchSchedule schedule;
        final List<ItemStack> reserved, results;
        int progress;

        Job(BatchSchedule schedule, List<ItemStack> reserved, List<ItemStack> results) {
            this.schedule = schedule;
            this.reserved = reserved;
            this.results = results;
        }

        private static ListTag save(List<ItemStack> items, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (ItemStack stack : items) list.add(stack.save(reg));
            return list;
        }

        private static List<ItemStack> read(ListTag list, HolderLookup.Provider reg) {
            List<ItemStack> result = new ArrayList<>(list.size());
            for (Tag tag : list) ItemStack.parse(reg, tag).ifPresent(result::add);
            return result;
        }

        CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putInt("parallel", schedule.parallel());
            t.putInt("ticks", schedule.ticks());
            t.putLong("energy", schedule.energy());
            t.putInt("progress", progress);
            t.put("reserved", save(reserved, reg));
            t.put("results", save(results, reg));
            return t;
        }

        static Job read(CompoundTag tag, HolderLookup.Provider reg) {
            BatchSchedule schedule = new BatchSchedule(tag.getInt("parallel"), tag.getInt("ticks"), tag.getLong("energy"));
            Job job = new Job(schedule, read(tag.getList("reserved", Tag.TAG_COMPOUND), reg),
                    read(tag.getList("results", Tag.TAG_COMPOUND), reg));
            job.progress = Math.clamp(tag.getInt("progress"), 0, schedule.ticks());
            return job;
        }
    }

    final class InputBuffer extends EnergyStorage {
        private int received;
        private long receivedAt = Long.MIN_VALUE;

        InputBuffer() { super(CAPACITY, POWER_LIMIT, 0); }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            // Feeders can run on either side of the master's tick. Share one allowance per game tick.
            if (amount <= 0 || !connected.getAsBoolean()) return 0;
            long now = gameTime.getAsLong();
            int used = now == receivedAt ? received : 0;
            int accepted = super.receiveEnergy(Math.min(amount, POWER_LIMIT - used), simulate);
            if (!simulate && accepted > 0) {
                receivedAt = now;
                received = used + accepted;
                markDirty.run();
            }
            return accepted;
        }

        boolean pay(int due) {
            if (energy < due) return false;
            energy -= due;
            return true;
        }

        void load(int stored) { energy = Math.clamp(stored, 0, CAPACITY); }
    }

    final Runnable markDirty;
    private final LongSupplier gameTime;
    private final BooleanSupplier connected;
    final InputBuffer energy = new InputBuffer();
    final ItemStackHandler inventory;
    final FluidTank tank;
    final IItemHandler input, output;
    final IFluidHandler fluid;
    int parallelUpgrades, speedUpgrades, efficiencyUpgrades;
    boolean secondary, export = true;
    boolean changed = true, outputChanged = true;
    AdvancedLogic.Wiring wiring; // Runtime positions only. Neither saved nor synced.
    int tick, lastSignal = -1;
    Status status = Status.IDLE, lastStatus;
    Job job;
    List<AdvancedRecipe> recipes;

    public boolean running, inverted;
    public int clientSignal;

    AdvancedState(Runnable markDirty, LongSupplier gameTime) {
        this(markDirty, gameTime, () -> true);
    }

    AdvancedState(Runnable markDirty, LongSupplier gameTime, BooleanSupplier connected) {
        this.connected = connected;
        this.markDirty = markDirty;
        this.gameTime = gameTime;
        inventory = new ItemStackHandler(SLOTS) {
            @Override protected void onContentsChanged(int slot) {
                if (slot < BANK) changed = true;
                else outputChanged = true;
                markDirty.run();
            }
        };
        tank = new FluidTank(TANK_CAPACITY) {
            @Override protected void onContentsChanged() {
                changed = true;
                markDirty.run();
            }
        };
        input = new BankView(0);
        output = new BankView(BANK);
        fluid = new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int index) {
                return connected.getAsBoolean() ? tank.getFluid().copy() : FluidStack.EMPTY;
            }
            @Override public int getTankCapacity(int index) { return TANK_CAPACITY; }
            @Override public boolean isFluidValid(int index, FluidStack stack) { return connected.getAsBoolean() && tank.isFluidValid(stack); }
            @Override public int fill(FluidStack stack, FluidAction action) { return connected.getAsBoolean() ? tank.fill(stack, action) : 0; }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
        };
    }

    private final class BankView implements IItemHandler {
        private final int offset;
        BankView(int offset) { this.offset = offset; }

        @Override public int getSlots() { return BANK; }
        @Override public ItemStack getStackInSlot(int slot) {
            return connected.getAsBoolean() ? inventory.getStackInSlot(index(slot)) : ItemStack.EMPTY;
        }
        @Override public int getSlotLimit(int slot) { return inventory.getSlotLimit(index(slot)); }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return offset == 0 && connected.getAsBoolean() && inventory.isItemValid(index(slot), stack);
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return offset == 0 && connected.getAsBoolean() ? inventory.insertItem(index(slot), stack, simulate) : stack;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return offset == BANK && connected.getAsBoolean() ? inventory.extractItem(index(slot), amount, simulate) : ItemStack.EMPTY;
        }
        private int index(int slot) { return offset + java.util.Objects.checkIndex(slot, BANK); }
    }

    public static int parallelLimit(int parallelUpgrades) {
        return BatchSchedule.parallelLimit(parallelUpgrades);
    }

    void setUpgrades(int parallel, int speed, int efficiency) {
        if (!BatchSchedule.validUpgrades(parallel, speed, efficiency))
            throw new IllegalArgumentException("Invalid upgrades");
        if (parallel == parallelUpgrades && speed == speedUpgrades && efficiency == efficiencyUpgrades) return;
        parallelUpgrades = parallel;
        speedUpgrades = speed;
        efficiencyUpgrades = efficiency;
        changed = true;
        markDirty.run();
    }

    private void writeUpgrades(CompoundTag tag) {
        tag.putInt("parallelUpgrades", parallelUpgrades);
        tag.putInt("speedUpgrades", speedUpgrades);
        tag.putInt("efficiencyUpgrades", efficiencyUpgrades);
    }

    // NeoForge restores the saved handler size. Move only the old output bank before deserializing.
    private static CompoundTag migrateInventory(CompoundTag saved) {
        if (saved.getInt("Size") == SLOTS) return saved;
        CompoundTag expanded = saved.copy();
        expanded.putInt("Size", SLOTS);
        if (saved.getInt("Size") == 2 * LEGACY_BANK) {
            ListTag items = expanded.getList("Items", Tag.TAG_COMPOUND);
            for (int i = 0; i < items.size(); i++) {
                CompoundTag item = items.getCompound(i);
                int slot = item.getInt("Slot");
                if (slot >= LEGACY_BANK && slot < 2 * LEGACY_BANK)
                    item.putInt("Slot", BANK + slot - LEGACY_BANK);
            }
        }
        return expanded;
    }

    int signal() {
        return job == null ? 0 : 1 + (int) (14L * job.progress / job.schedule.ticks());
    }

    public void writeSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        writeUpgrades(nbt);
        nbt.putInt("energy", energy.getEnergyStored());
        nbt.putLong("receivedAt", energy.receivedAt);
        nbt.putInt("received", energy.received);
        nbt.put("inventory", inventory.serializeNBT(reg));
        nbt.put("tank", tank.writeToNBT(reg, new CompoundTag()));
        nbt.putBoolean("inverted", inverted);
        nbt.putBoolean("secondary", secondary);
        nbt.putBoolean("export", export);
        if (job != null) nbt.put("job", job.save(reg));
    }

    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        parallelUpgrades = nbt.getInt("parallelUpgrades");
        speedUpgrades = nbt.getInt("speedUpgrades");
        efficiencyUpgrades = nbt.getInt("efficiencyUpgrades");
        if (!BatchSchedule.validUpgrades(parallelUpgrades, speedUpgrades, efficiencyUpgrades))
            parallelUpgrades = speedUpgrades = efficiencyUpgrades = 0;
        energy.load(nbt.getInt("energy"));
        energy.receivedAt = nbt.getLong("receivedAt");
        energy.received = Math.clamp(nbt.getInt("received"), 0, POWER_LIMIT);
        if (nbt.contains("inventory")) inventory.deserializeNBT(reg, migrateInventory(nbt.getCompound("inventory")));
        if (nbt.contains("tank")) tank.readFromNBT(reg, nbt.getCompound("tank"));
        inverted = nbt.getBoolean("inverted");
        secondary = nbt.getBoolean("secondary");
        export = !nbt.contains("export") || nbt.getBoolean("export");
        job = nbt.contains("job") ? Job.read(nbt.getCompound("job"), reg) : null;
        changed = outputChanged = true;
    }

    public void writeSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        nbt.putBoolean("running", status == Status.RUNNING);
        nbt.putBoolean("inverted", inverted);
        nbt.putInt("signal", signal());
    }

    public void readSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        running = nbt.getBoolean("running");
        inverted = nbt.getBoolean("inverted");
        clientSignal = nbt.getInt("signal");
    }

    CompoundTag panel(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        writeUpgrades(t);
        t.putInt("energy", energy.getEnergyStored());
        t.putInt("status", status.ordinal());
        t.putBoolean("secondary", secondary);
        t.putBoolean("export", export);
        t.put("tank", tank.writeToNBT(reg, new CompoundTag()));
        if (job != null) {
            t.putInt("parallel", job.schedule.parallel());
            t.putInt("progress", job.progress);
            t.putInt("time", job.schedule.ticks());
            t.putInt("power", job.schedule.charge(job.progress));
        }
        return t;
    }
}
