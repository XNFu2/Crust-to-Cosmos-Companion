package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.common.items.EngineersBlueprintItem;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.InputOnlyTankView;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.RangeItemView;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * State for the 5x3x4 Precision Blueprint Assembly Line.
 * Slots 0..7: 8 non-consumed Engineers Blueprints.
 * Slots 8..19: 12 input slots.
 * Slots 20..23: 4 output slots.
 * Fluid tank: 32,000 mB input tank for liquid-solid precision assembly recipes.
 */
public class PrecisionAssemblerState implements IMultiblockState {
    public static final int SLOT_BP_START = 0;
    public static final int SLOT_BP_END = 8;
    public static final int SLOT_IN_START = 8;
    public static final int SLOT_IN_END = 20;
    public static final int SLOT_OUT_START = 20;
    public static final int SLOT_OUT_END = 24;
    public static final int TOTAL_SLOTS = 24;
    public static final int TANK_CAPACITY = 32_000;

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
        public ResourceLocation recipeId;
        public int progress = 0;
        public int totalTicks = 20;
        public int parallel = 1;
        public long fePerTick = 0L;
        public List<ItemStack> outputs = new ArrayList<>();
        public ItemStack previewIn = ItemStack.EMPTY;
        public ItemStack previewOut = ItemStack.EMPTY;

        public CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            if (recipeId != null) t.putString("rid", recipeId.toString());
            t.putInt("prog", progress);
            t.putInt("tot", totalTicks);
            t.putInt("par", parallel);
            t.putLong("fe", fePerTick);
            ListTag list = new ListTag();
            for (ItemStack s : outputs) {
                if (!s.isEmpty()) list.add(s.save(reg));
            }
            t.put("outs", list);
            if (!previewIn.isEmpty()) t.put("pIn", previewIn.save(reg));
            if (!previewOut.isEmpty()) t.put("pOut", previewOut.save(reg));
            return t;
        }

        public static ActiveJob load(CompoundTag t, HolderLookup.Provider reg) {
            ActiveJob j = new ActiveJob();
            if (t.contains("rid")) j.recipeId = ResourceLocation.tryParse(t.getString("rid"));
            j.progress = Math.max(0, t.getInt("prog"));
            j.totalTicks = Math.max(1, t.getInt("tot"));
            j.parallel = Math.max(1, t.getInt("par"));
            j.fePerTick = Math.max(0L, t.getLong("fe"));
            ListTag list = t.getList("outs", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                ItemStack.parse(reg, list.getCompound(i)).ifPresent(j.outputs::add);
            }
            if (t.contains("pIn")) j.previewIn = ItemStack.parse(reg, t.getCompound("pIn")).orElse(ItemStack.EMPTY);
            if (t.contains("pOut")) j.previewOut = ItemStack.parse(reg, t.getCompound("pOut")).orElse(ItemStack.EMPTY);
            return j;
        }
    }

    private final Runnable markDirty;
    private final Runnable syncCallback;

    public final RedstoneControl.RSState rsState = RedstoneControl.RSState.enabledByDefault();
    public final LongEnergyBuffer energy;
    public final IEnergyStorage energyInputView;
    public final ItemStackHandler inventory;
    public final FluidTank fluidTank;
    public final IItemHandler inputView;
    public final IItemHandler outputView;
    public final IFluidHandler fluidInputView;

    public ResourceLocation lockedRecipeId = null;
    public boolean recipeLocked = false;
    public boolean autoExport = true;
    public ActiveJob activeJob = null;
    public Status status = Status.IDLE;
    public ResourceLocation lastMatchedRecipeId = null;
    public boolean dirtySync = true;
    public boolean inputsDirty = true;
    public int tickCounter = 0;

    // Client animation & display fields
    public boolean clientActive = false;
    public int clientComparator = 0;
    public boolean clientRsInverted = false;
    public boolean clientModelRefreshed = false;
    public long clientEnergy = 0L;
    public long clientCapacity = 2_000_000L;
    public int clientProgress = 0;
    public int clientTotalTicks = 0;
    public int clientParallel = 0;
    public Status clientStatus = Status.IDLE;
    public ResourceLocation clientActiveRecipeId = null;
    public ResourceLocation clientLockedRecipeId = null;
    public float animPhase = 0.0F;
    public float prevAnimPhase = 0.0F;
    public ItemStack clientPreviewIn = ItemStack.EMPTY;
    public ItemStack clientPreviewOut = ItemStack.EMPTY;

    public PrecisionAssemblerState(Runnable markDirty, Runnable syncCallback) {
        this.markDirty = markDirty;
        this.syncCallback = syncCallback;

        this.energy = new LongEnergyBuffer(
                () -> CtcServerConfig.PA_ENERGY_CAPACITY.get(),
                () -> {
                    markDirty.run();
                    dirtySync = true;
                }
        );
        this.energyInputView = energy.receiverView(() -> CtcServerConfig.PA_MAX_ENERGY_INPUT.get());

        this.inventory = new ItemStackHandler(TOTAL_SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty.run();
                dirtySync = true;
                inputsDirty = true;
            }

            @Override
            public int getSlotLimit(int slot) {
                return (slot < SLOT_BP_END) ? 1 : 64;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (slot < SLOT_BP_END) {
                    return stack.getItem() instanceof EngineersBlueprintItem;
                }
                return true;
            }
        };

        this.fluidTank = new FluidTank(TANK_CAPACITY) {
            @Override
            protected void onContentsChanged() {
                markDirty.run();
                dirtySync = true;
                inputsDirty = true;
            }
        };

        this.inputView = new RangeItemView(inventory, SLOT_IN_START, SLOT_IN_END, true, false);
        this.outputView = new RangeItemView(inventory, SLOT_OUT_START, SLOT_OUT_END, false, true);
        this.fluidInputView = new InputOnlyTankView(fluidTank);
    }

    public RedstoneControl.RSState rsState() {
        return rsState;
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
        nbt.put("inv", inventory.serializeNBT(reg));
        nbt.put("tank", fluidTank.writeToNBT(reg, new CompoundTag()));
        if (lockedRecipeId != null) nbt.putString("lockRid", lockedRecipeId.toString());
        nbt.putBoolean("locked", recipeLocked);
        nbt.putBoolean("autoExport", autoExport);
        nbt.putInt("status", status.ordinal());
        if (activeJob != null) nbt.put("job", activeJob.save(reg));
    }

    @Override
    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        energy.readNBT(nbt, "energy");
        if (nbt.contains("inv")) inventory.deserializeNBT(reg, nbt.getCompound("inv"));
        if (nbt.contains("tank")) fluidTank.readFromNBT(reg, nbt.getCompound("tank"));
        lockedRecipeId = nbt.contains("lockRid") ? ResourceLocation.tryParse(nbt.getString("lockRid")) : null;
        recipeLocked = nbt.getBoolean("locked");
        autoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        status = Status.byOrdinal(nbt.getInt("status"));
        activeJob = nbt.contains("job") ? ActiveJob.load(nbt.getCompound("job"), reg) : null;
        inputsDirty = true;
    }

    @Override
    public void writeSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        nbt.putBoolean("cActive", activeJob != null && status == Status.RUNNING);
        nbt.putInt("cComp", getComparatorOutput());
        nbt.putBoolean("cRsInv", isRedstoneInverted(reg));
        nbt.putLong("energy", energy.getLongEnergyStored());
        nbt.putLong("cap", energy.getLongMaxEnergyStored());
        nbt.putInt("status", status.ordinal());
        nbt.putBoolean("locked", recipeLocked);
        nbt.putBoolean("autoExport", autoExport);
        if (lockedRecipeId != null) nbt.putString("lockRid", lockedRecipeId.toString());
        if (lastMatchedRecipeId != null) nbt.putString("actRid", lastMatchedRecipeId.toString());
        nbt.put("tank", fluidTank.writeToNBT(reg, new CompoundTag()));
        if (activeJob != null) {
            nbt.putInt("prog", activeJob.progress);
            nbt.putInt("tot", activeJob.totalTicks);
            nbt.putInt("par", activeJob.parallel);
            if (!activeJob.previewIn.isEmpty()) nbt.put("pIn", activeJob.previewIn.save(reg));
            if (!activeJob.previewOut.isEmpty()) nbt.put("pOut", activeJob.previewOut.save(reg));
            if (activeJob.recipeId != null) nbt.putString("actRid", activeJob.recipeId.toString());
        }
    }

    @Override
    public void readSyncNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        clientActive = nbt.getBoolean("cActive");
        clientComparator = nbt.getInt("cComp");
        clientRsInverted = nbt.getBoolean("cRsInv");
        clientEnergy = nbt.getLong("energy");
        clientCapacity = Math.max(1L, nbt.getLong("cap"));
        clientStatus = Status.byOrdinal(nbt.getInt("status"));
        recipeLocked = nbt.getBoolean("locked");
        autoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        clientLockedRecipeId = nbt.contains("lockRid") ? ResourceLocation.tryParse(nbt.getString("lockRid")) : null;
        clientActiveRecipeId = nbt.contains("actRid") ? ResourceLocation.tryParse(nbt.getString("actRid")) : null;
        if (nbt.contains("tank")) fluidTank.readFromNBT(reg, nbt.getCompound("tank"));
        clientProgress = nbt.getInt("prog");
        clientTotalTicks = nbt.getInt("tot");
        clientParallel = nbt.getInt("par");
        clientPreviewIn = nbt.contains("pIn") ? ItemStack.parse(reg, nbt.getCompound("pIn")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        clientPreviewOut = nbt.contains("pOut") ? ItemStack.parse(reg, nbt.getCompound("pOut")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
    }

    public CompoundTag buildGuiSyncTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        writeSyncNBT(t, reg);
        return t;
    }
}
