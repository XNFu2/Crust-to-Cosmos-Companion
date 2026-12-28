package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.ExtractOnlyTankView;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.RangeItemView;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.SmartMultiInputFluidHandler;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * Persisted & synced state for the 5x5x3 Universal High-Pressure Processor.
 * Strict anti-contamination guard: mode may only switch when completely empty.
 */
public class UniversalProcessorState implements IMultiblockState {
    public static final int SLOT_IN_START = 0;
    public static final int SLOT_IN_END = 6;
    public static final int SLOT_OUT_START = 6;
    public static final int SLOT_OUT_END = 10;
    public static final int TOTAL_SLOTS = 10;

    public static final int INPUT_TANKS = 2;
    public static final int TANK_CAPACITY = 64_000;

    public enum Status {
        IDLE("idle"),
        RUNNING("running"),
        NO_ENERGY("no_energy"),
        OUTPUT_FULL("output_full"),
        REDSTONE_DISABLED("redstone_disabled");

        private final String key;

        Status(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }

        public static Status byOrdinal(int o) {
            Status[] v = values();
            return (o < 0 || o >= v.length) ? IDLE : v[o];
        }
    }

    public static final class ActiveJob {
        public int progress = 0;
        public int totalTicks = 10;
        public int parallel = 1;
        public long fePerTick = 0L;
        public List<ItemStack> itemOutputs = new ArrayList<>();
        public FluidStack fluidOutput = FluidStack.EMPTY;
        public ItemStack previewItemIn = ItemStack.EMPTY;
        public ItemStack previewItemOut = ItemStack.EMPTY;
        public FluidStack previewFluid = FluidStack.EMPTY;

        public CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putInt("prog", progress);
            t.putInt("tot", totalTicks);
            t.putInt("par", parallel);
            t.putLong("fe", fePerTick);
            ListTag list = new ListTag();
            for (ItemStack s : itemOutputs) {
                if (!s.isEmpty()) list.add(s.save(reg));
            }
            t.put("items", list);
            if (!fluidOutput.isEmpty()) t.put("fluid", fluidOutput.save(reg));
            if (!previewItemIn.isEmpty()) t.put("pIn", previewItemIn.save(reg));
            if (!previewItemOut.isEmpty()) t.put("pOut", previewItemOut.save(reg));
            if (!previewFluid.isEmpty()) t.put("pFluid", previewFluid.save(reg));
            return t;
        }

        public static ActiveJob load(CompoundTag t, HolderLookup.Provider reg) {
            ActiveJob j = new ActiveJob();
            j.progress = Math.max(0, t.getInt("prog"));
            j.totalTicks = Math.max(1, t.getInt("tot"));
            j.parallel = Math.max(1, t.getInt("par"));
            j.fePerTick = Math.max(0L, t.getLong("fe"));
            ListTag list = t.getList("items", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                ItemStack.parse(reg, list.getCompound(i)).ifPresent(j.itemOutputs::add);
            }
            if (t.contains("fluid")) j.fluidOutput = FluidStack.parse(reg, t.getCompound("fluid")).orElse(FluidStack.EMPTY);
            if (t.contains("pIn")) j.previewItemIn = ItemStack.parse(reg, t.getCompound("pIn")).orElse(ItemStack.EMPTY);
            if (t.contains("pOut")) j.previewItemOut = ItemStack.parse(reg, t.getCompound("pOut")).orElse(ItemStack.EMPTY);
            if (t.contains("pFluid")) j.previewFluid = FluidStack.parse(reg, t.getCompound("pFluid")).orElse(FluidStack.EMPTY);
            return j;
        }
    }

    private final Runnable markDirty;
    private final Runnable syncCallback;

    public final RedstoneControl.RSState rsState = RedstoneControl.RSState.enabledByDefault();
    public final LongEnergyBuffer energy;
    public final IEnergyStorage energyInputView;
    public final ItemStackHandler inventory;
    public final FluidTank[] inputTanks = new FluidTank[INPUT_TANKS];
    public final FluidTank outputTank;
    public final IItemHandler inputView;
    public final IItemHandler outputView;
    public final IFluidHandler smartFluidInput;
    public final IFluidHandler fluidOutputView;

    public ProcessorMode mode = ProcessorMode.SQUEEZER;
    public ActiveJob activeJob = null;
    public Status status = Status.IDLE;
    public boolean autoExport = true;
    public boolean dirtySync = true;
    public boolean inputsDirty = true;
    public int tickCounter = 0;

    // Client animation & display fields
    public ProcessorMode clientMode = ProcessorMode.SQUEEZER;
    public boolean clientActive = false;
    public int clientComparator = 0;
    public boolean clientRsInverted = false;
    public boolean clientModelRefreshed = false;
    public long clientEnergy = 0L;
    public long clientCapacity = 4_000_000L;
    public int clientProgress = 0;
    public int clientTotalTicks = 0;
    public int clientParallel = 0;
    public Status clientStatus = Status.IDLE;
    public float animPhase = 0.0F;
    public float prevAnimPhase = 0.0F;
    public float impellerAngle = 0.0F;
    public float prevImpellerAngle = 0.0F;
    public float impellerSpeed = 0.0F;
    public ItemStack clientPreviewItemIn = ItemStack.EMPTY;
    public ItemStack clientPreviewItemOut = ItemStack.EMPTY;
    public FluidStack clientPreviewFluid = FluidStack.EMPTY;

    public UniversalProcessorState(Runnable markDirty, Runnable syncCallback) {
        this.markDirty = markDirty;
        this.syncCallback = syncCallback;

        this.energy = new LongEnergyBuffer(
                () -> CtcServerConfig.UP_ENERGY_CAPACITY.get(),
                () -> {
                    markDirty.run();
                    dirtySync = true;
                }
        );
        this.energyInputView = energy.receiverView(() -> CtcServerConfig.UP_MAX_ENERGY_INPUT.get());

        this.inventory = new ItemStackHandler(TOTAL_SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty.run();
                dirtySync = true;
                inputsDirty = true;
            }
        };

        for (int i = 0; i < INPUT_TANKS; i++) {
            inputTanks[i] = new FluidTank(TANK_CAPACITY) {
                @Override
                protected void onContentsChanged() {
                    markDirty.run();
                    dirtySync = true;
                    inputsDirty = true;
                }
            };
        }
        this.outputTank = new FluidTank(TANK_CAPACITY) {
            @Override
            protected void onContentsChanged() {
                markDirty.run();
                dirtySync = true;
                inputsDirty = true;
            }
        };

        this.inputView = new RangeItemView(inventory, SLOT_IN_START, SLOT_IN_END, true, false);
        this.outputView = new RangeItemView(inventory, SLOT_OUT_START, SLOT_OUT_END, false, true);
        this.smartFluidInput = new SmartMultiInputFluidHandler(inputTanks);
        this.fluidOutputView = new ExtractOnlyTankView(outputTank);
    }

    public RedstoneControl.RSState rsState() {
        return rsState;
    }

    public boolean isCompletelyEmpty() {
        if (activeJob != null) {
            return false;
        }
        for (int i = 0; i < TOTAL_SLOTS; i++) {
            if (!inventory.getStackInSlot(i).isEmpty()) {
                return false;
            }
        }
        for (FluidTank t : inputTanks) {
            if (!t.isEmpty()) {
                return false;
            }
        }
        return outputTank.isEmpty();
    }

    public int getComparatorOutput() {
        if (activeJob == null || activeJob.totalTicks <= 0) {
            return 0;
        }
        return 1 + (int) Math.floor(14.0 * Math.min(1.0, (double) activeJob.progress / activeJob.totalTicks));
    }

    public void notifyChanged() {
        dirtySync = true;
        inputsDirty = true;
        markDirty.run();
        syncCallback.run();
    }

    public boolean isRedstoneInverted(HolderLookup.Provider reg) {
        return MultiblockInventoryUtils.isRedstoneInverted(rsState, reg);
    }

    @Override
    public void writeSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        energy.writeNBT(nbt, "energy");
        nbt.putInt("mode", mode.ordinal());
        nbt.put("inv", inventory.serializeNBT(reg));
        nbt.put("in0", inputTanks[0].writeToNBT(reg, new CompoundTag()));
        nbt.put("in1", inputTanks[1].writeToNBT(reg, new CompoundTag()));
        nbt.put("outF", outputTank.writeToNBT(reg, new CompoundTag()));
        nbt.putBoolean("autoExport", autoExport);
        nbt.putInt("status", status.ordinal());
        if (activeJob != null) {
            nbt.put("job", activeJob.save(reg));
        }
    }

    @Override
    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        energy.readNBT(nbt, "energy");
        mode = ProcessorMode.byOrdinal(nbt.getInt("mode"));
        if (nbt.contains("inv")) inventory.deserializeNBT(reg, nbt.getCompound("inv"));
        if (nbt.contains("in0")) inputTanks[0].readFromNBT(reg, nbt.getCompound("in0"));
        if (nbt.contains("in1")) inputTanks[1].readFromNBT(reg, nbt.getCompound("in1"));
        if (nbt.contains("outF")) outputTank.readFromNBT(reg, nbt.getCompound("outF"));
        autoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        status = Status.byOrdinal(nbt.getInt("status"));
        activeJob = nbt.contains("job") ? ActiveJob.load(nbt.getCompound("job"), reg) : null;
        inputsDirty = true;
    }

    @Override
    public void writeSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        nbt.putInt("mode", mode.ordinal());
        nbt.putBoolean("cActive", activeJob != null && status == Status.RUNNING);
        nbt.putInt("cComp", getComparatorOutput());
        nbt.putBoolean("cRsInv", isRedstoneInverted(reg));
        nbt.putLong("energy", energy.getLongEnergyStored());
        nbt.putLong("cap", energy.getLongMaxEnergyStored());
        nbt.putInt("status", status.ordinal());
        nbt.putBoolean("autoExport", autoExport);
        nbt.putBoolean("empty", isCompletelyEmpty());
        nbt.put("in0", inputTanks[0].writeToNBT(reg, new CompoundTag()));
        nbt.put("in1", inputTanks[1].writeToNBT(reg, new CompoundTag()));
        nbt.put("outF", outputTank.writeToNBT(reg, new CompoundTag()));
        if (activeJob != null) {
            nbt.putInt("prog", activeJob.progress);
            nbt.putInt("tot", activeJob.totalTicks);
            nbt.putInt("par", activeJob.parallel);
            if (!activeJob.previewItemIn.isEmpty()) nbt.put("pIn", activeJob.previewItemIn.save(reg));
            if (!activeJob.previewItemOut.isEmpty()) nbt.put("pOut", activeJob.previewItemOut.save(reg));
            if (!activeJob.previewFluid.isEmpty()) nbt.put("pFluid", activeJob.previewFluid.save(reg));
        }
    }

    @Override
    public void readSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        clientMode = ProcessorMode.byOrdinal(nbt.getInt("mode"));
        mode = clientMode;
        clientActive = nbt.getBoolean("cActive");
        clientComparator = nbt.getInt("cComp");
        clientRsInverted = nbt.getBoolean("cRsInv");
        clientEnergy = nbt.getLong("energy");
        clientCapacity = Math.max(1L, nbt.getLong("cap"));
        clientStatus = Status.byOrdinal(nbt.getInt("status"));
        autoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        if (nbt.contains("in0")) inputTanks[0].readFromNBT(reg, nbt.getCompound("in0"));
        if (nbt.contains("in1")) inputTanks[1].readFromNBT(reg, nbt.getCompound("in1"));
        if (nbt.contains("outF")) outputTank.readFromNBT(reg, nbt.getCompound("outF"));
        clientProgress = nbt.getInt("prog");
        clientTotalTicks = nbt.getInt("tot");
        clientParallel = nbt.getInt("par");
        clientPreviewItemIn = nbt.contains("pIn") ? ItemStack.parse(reg, nbt.getCompound("pIn")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        clientPreviewItemOut = nbt.contains("pOut") ? ItemStack.parse(reg, nbt.getCompound("pOut")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        clientPreviewFluid = nbt.contains("pFluid") ? FluidStack.parse(reg, nbt.getCompound("pFluid")).orElse(FluidStack.EMPTY) : FluidStack.EMPTY;
    }

    public CompoundTag buildGuiSyncTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        writeSyncNBT(t, reg);
        return t;
    }
}
