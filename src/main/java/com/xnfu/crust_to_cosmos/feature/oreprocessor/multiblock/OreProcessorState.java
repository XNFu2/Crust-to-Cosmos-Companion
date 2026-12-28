package com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.ExtractOnlyTankView;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.RangeItemView;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.SmartMultiInputFluidHandler;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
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
 * Full runtime & persisted state of one formed 15x8x9 Integrated Ore Processing Plant.
 * Features shared {@link LongEnergyBuffer}, 6+2 independent 64 B fluid tanks,
 * partitioned 19-slot inventory, active job snapshot, and smooth client animation state.
 */
public class OreProcessorState implements IMultiblockState {
    public static final int SLOT_PRIMARY_IN_START = 0;   // 0..3
    public static final int SLOT_PRIMARY_IN_END = 4;
    public static final int SLOT_ADDITIVE_START = 4;     // 4..7
    public static final int SLOT_ADDITIVE_END = 8;
    public static final int SLOT_MOLD = 8;               // 8 (non-consumed catalyst/mold)
    public static final int SLOT_PRIMARY_OUT_START = 9;  // 9..12
    public static final int SLOT_PRIMARY_OUT_END = 13;
    public static final int SLOT_BYPRODUCT_START = 13;   // 13..18
    public static final int SLOT_BYPRODUCT_END = 19;
    public static final int TOTAL_SLOTS = 19;

    public static final int INPUT_TANK_COUNT = 6;
    public static final int OUTPUT_TANK_COUNT = 2;
    public static final int TANK_CAPACITY_MB = 64_000;

    public enum Status {
        IDLE("idle"),
        RUNNING("running"),
        NO_ENERGY("no_energy"),
        NO_INPUT("no_input"),
        OUTPUT_FULL("output_full"),
        REDSTONE_DISABLED("redstone_disabled"),
        MOLD_FALLBACK("mold_fallback");

        private final String key;

        Status(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }

        public static Status byOrdinal(int ord) {
            Status[] vals = values();
            return (ord < 0 || ord >= vals.length) ? IDLE : vals[ord];
        }
    }

    public static final class ActiveJob {
        public ResourceLocation routeId;
        public int parallelCount;
        public int progress;
        public int totalTicks;
        public long fePerTick;
        public List<ItemStack> primaryOutputs = new ArrayList<>();
        public List<ItemStack> byproducts = new ArrayList<>();
        public List<FluidStack> fluidOutputs = new ArrayList<>();
        public boolean moldFallback;

        public CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            if (routeId != null) {
                tag.putString("routeId", routeId.toString());
            }
            tag.putInt("parallel", parallelCount);
            tag.putInt("progress", progress);
            tag.putInt("totalTicks", totalTicks);
            tag.putLong("fePerTick", fePerTick);
            tag.putBoolean("moldFallback", moldFallback);

            ListTag pList = new ListTag();
            for (ItemStack s : primaryOutputs) {
                if (!s.isEmpty()) {
                    pList.add(s.save(registries));
                }
            }
            tag.put("primaryOut", pList);

            ListTag bList = new ListTag();
            for (ItemStack s : byproducts) {
                if (!s.isEmpty()) {
                    bList.add(s.save(registries));
                }
            }
            tag.put("byproductOut", bList);

            ListTag fList = new ListTag();
            for (FluidStack f : fluidOutputs) {
                if (!f.isEmpty()) {
                    fList.add(f.save(registries));
                }
            }
            tag.put("fluidOut", fList);
            return tag;
        }

        public static ActiveJob load(CompoundTag tag, HolderLookup.Provider registries) {
            ActiveJob job = new ActiveJob();
            if (tag.contains("routeId")) {
                job.routeId = ResourceLocation.tryParse(tag.getString("routeId"));
            }
            job.parallelCount = Math.max(1, tag.getInt("parallel"));
            job.progress = Math.max(0, tag.getInt("progress"));
            job.totalTicks = Math.max(1, tag.getInt("totalTicks"));
            job.fePerTick = Math.max(0L, tag.getLong("fePerTick"));
            job.moldFallback = tag.getBoolean("moldFallback");

            ListTag pList = tag.getList("primaryOut", Tag.TAG_COMPOUND);
            for (int i = 0; i < pList.size(); i++) {
                ItemStack.parse(registries, pList.getCompound(i)).ifPresent(job.primaryOutputs::add);
            }
            ListTag bList = tag.getList("byproductOut", Tag.TAG_COMPOUND);
            for (int i = 0; i < bList.size(); i++) {
                ItemStack.parse(registries, bList.getCompound(i)).ifPresent(job.byproducts::add);
            }
            ListTag fList = tag.getList("fluidOut", Tag.TAG_COMPOUND);
            for (int i = 0; i < fList.size(); i++) {
                FluidStack.parse(registries, fList.getCompound(i)).ifPresent(job.fluidOutputs::add);
            }
            return job;
        }
    }

    private final Runnable markDirty;
    private final Runnable syncCallback;

    public final RedstoneControl.RSState rsState = RedstoneControl.RSState.enabledByDefault();
    public final LongEnergyBuffer energy;

    public final ItemStackHandler inventory;
    public final FluidTank[] inputTanks = new FluidTank[INPUT_TANK_COUNT];
    public final FluidTank[] outputTanks = new FluidTank[OUTPUT_TANK_COUNT];

    public final IItemHandler primaryInputView;
    public final IItemHandler additiveInputView;
    public final IItemHandler primaryOutputView;
    public final IItemHandler byproductOutputView;
    public final IFluidHandler smartInputFluidHandler;
    public final IFluidHandler byproductFluidOutHandler;
    public final IFluidHandler gasFluidOutHandler;
    public final IEnergyStorage hvEnergyInput;

    public ActiveJob activeJob = null;
    public ResourceLocation lockedRouteId = null;
    public boolean routeLocked = false;
    public boolean autoExport = true;
    public boolean voidWasteFluids;
    public boolean voidOverflowByproducts = false;
    public Status status = Status.IDLE;
    public boolean dirtySync = true;
    public boolean inputsDirty = true;
    public int stateVersion = 0;
    public int tickCounter = 0;
    public ResourceLocation lastMatchedRouteId = null;

    // Client-side smooth animation state (never touches server logic)
    public boolean clientActive = false;
    public int clientComparator = 0;
    public boolean clientRsInverted = false;
    public boolean clientModelRefreshed = false;
    public float drumAngle = 0f;
    public float prevDrumAngle = 0f;
    public float drumSpeed = 0f;
    public float centrifugeAngle = 0f;
    public float prevCentrifugeAngle = 0f;
    public float centrifugeSpeed = 0f;
    public float electrodeLift = 0f;
    public float prevElectrodeLift = 0f;
    public float heatGlow = 0f;
    public float prevHeatGlow = 0f;
    public long clientEnergy = 0L;
    public int clientProgress = 0;
    public int clientTotalTicks = 0;
    public int clientParallel = 0;
    public Status clientStatus = Status.IDLE;
    public ResourceLocation clientActiveRouteId = null;
    public ResourceLocation clientLockedRouteId = null;
    public boolean clientRouteLocked = false;
    public boolean clientAutoExport = true;
    public boolean clientVoidWasteFluids = true;
    public boolean clientVoidOverflowByproducts = false;

    public OreProcessorState(Runnable markDirty, Runnable syncCallback) {
        this.markDirty = markDirty;
        this.syncCallback = syncCallback;
        this.voidWasteFluids = CtcServerConfig.OP_DEFAULT_VOID_WASTE_FLUIDS.get();
        this.clientVoidWasteFluids = this.voidWasteFluids;

        this.energy = new LongEnergyBuffer(
                () -> CtcServerConfig.OP_ENERGY_CAPACITY.get(),
                () -> {
                    markDirty.run();
                    dirtySync = true;
                    stateVersion++;
                }
        );

        this.inventory = new ItemStackHandler(TOTAL_SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty.run();
                dirtySync = true;
                inputsDirty = true;
                stateVersion++;
            }

            @Override
            public int getSlotLimit(int slot) {
                return (slot == SLOT_MOLD) ? 1 : 64;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (slot == SLOT_MOLD) {
                    return OreProcessorRecipeCache.getMoldRegistry().isSupportedMold(stack);
                }
                return true;
            }
        };

        for (int i = 0; i < INPUT_TANK_COUNT; i++) {
            inputTanks[i] = new FluidTank(TANK_CAPACITY_MB) {
                @Override
                protected void onContentsChanged() {
                    markDirty.run();
                    dirtySync = true;
                    inputsDirty = true;
                    stateVersion++;
                }
            };
        }
        for (int i = 0; i < OUTPUT_TANK_COUNT; i++) {
            outputTanks[i] = new FluidTank(TANK_CAPACITY_MB) {
                @Override
                protected void onContentsChanged() {
                    markDirty.run();
                    dirtySync = true;
                    inputsDirty = true;
                    stateVersion++;
                }
            };
        }

        this.primaryInputView = new RangeItemView(inventory, SLOT_PRIMARY_IN_START, SLOT_PRIMARY_IN_END, true, false);
        this.additiveInputView = new RangeItemView(inventory, SLOT_ADDITIVE_START, SLOT_ADDITIVE_END, true, false);
        this.primaryOutputView = new RangeItemView(inventory, SLOT_PRIMARY_OUT_START, SLOT_PRIMARY_OUT_END, false, true);
        this.byproductOutputView = new RangeItemView(inventory, SLOT_BYPRODUCT_START, SLOT_BYPRODUCT_END, false, true);
        this.smartInputFluidHandler = new SmartMultiInputFluidHandler(inputTanks);
        this.byproductFluidOutHandler = new ExtractOnlyTankView(outputTanks[0]);
        this.gasFluidOutHandler = new ExtractOnlyTankView(outputTanks[1]);
        this.hvEnergyInput = energy.receiverView(() -> CtcServerConfig.OP_MAX_ENERGY_INPUT_PER_PORT.get());
    }

    public RedstoneControl.RSState rsState() {
        return rsState;
    }

    public long getEnergyCapacity() {
        return energy.getLongMaxEnergyStored();
    }

    public int getComparatorOutput() {
        if (activeJob == null || activeJob.totalTicks <= 0) {
            return 0;
        }
        double ratio = Math.max(0.0, Math.min(1.0, (double) activeJob.progress / activeJob.totalTicks));
        return 1 + (int) Math.floor(ratio * 14.0);
    }

    public boolean isRunning() {
        return activeJob != null && (status == Status.RUNNING || status == Status.MOLD_FALLBACK);
    }

    public void notifyChanged() {
        dirtySync = true;
        inputsDirty = true;
        stateVersion++;
        markDirty.run();
        syncCallback.run();
    }

    public boolean isRedstoneInverted(HolderLookup.Provider registries) {
        return MultiblockInventoryUtils.isRedstoneInverted(rsState, registries);
    }

    @Override
    public void writeSaveNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        energy.writeNBT(nbt, "energy");
        nbt.put("inventory", inventory.serializeNBT(registries));

        ListTag inList = new ListTag();
        for (int i = 0; i < INPUT_TANK_COUNT; i++) {
            inList.add(inputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        nbt.put("inputTanks", inList);

        ListTag outList = new ListTag();
        for (int i = 0; i < OUTPUT_TANK_COUNT; i++) {
            outList.add(outputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        nbt.put("outputTanks", outList);

        if (activeJob != null) {
            nbt.put("activeJob", activeJob.save(registries));
        }
        if (lockedRouteId != null) {
            nbt.putString("lockedRouteId", lockedRouteId.toString());
        }
        nbt.putBoolean("routeLocked", routeLocked);
        nbt.putBoolean("autoExport", autoExport);
        nbt.putBoolean("voidWasteFluids", voidWasteFluids);
        nbt.putBoolean("voidOverflowByproducts", voidOverflowByproducts);
        nbt.putInt("status", status.ordinal());
    }

    @Override
    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        energy.readNBT(nbt, "energy");
        if (nbt.contains("inventory")) {
            inventory.deserializeNBT(registries, nbt.getCompound("inventory"));
        }
        ListTag inList = nbt.getList("inputTanks", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(INPUT_TANK_COUNT, inList.size()); i++) {
            inputTanks[i].readFromNBT(registries, inList.getCompound(i));
        }
        ListTag outList = nbt.getList("outputTanks", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(OUTPUT_TANK_COUNT, outList.size()); i++) {
            outputTanks[i].readFromNBT(registries, outList.getCompound(i));
        }
        activeJob = nbt.contains("activeJob") ? ActiveJob.load(nbt.getCompound("activeJob"), registries) : null;
        lockedRouteId = nbt.contains("lockedRouteId") ? ResourceLocation.tryParse(nbt.getString("lockedRouteId")) : null;
        routeLocked = nbt.getBoolean("routeLocked");
        autoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        voidWasteFluids = nbt.contains("voidWasteFluids")
                ? nbt.getBoolean("voidWasteFluids")
                : CtcServerConfig.OP_DEFAULT_VOID_WASTE_FLUIDS.get();
        voidOverflowByproducts = nbt.getBoolean("voidOverflowByproducts");
        status = Status.byOrdinal(nbt.getInt("status"));
        inputsDirty = true;
        stateVersion++;
    }

    @Override
    public void writeSyncNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        nbt.putBoolean("cActive", isRunning());
        nbt.putInt("cComp", getComparatorOutput());
        nbt.putBoolean("cRsInv", isRedstoneInverted(registries));
        nbt.putLong("energy", energy.getLongEnergyStored());
        nbt.putInt("status", status.ordinal());
        if (activeJob != null) {
            nbt.putInt("prog", activeJob.progress);
            nbt.putInt("tot", activeJob.totalTicks);
            nbt.putInt("par", activeJob.parallelCount);
            if (activeJob.routeId != null) {
                nbt.putString("actRoute", activeJob.routeId.toString());
            }
        }
        if (lockedRouteId != null) {
            nbt.putString("lockRoute", lockedRouteId.toString());
        }
        nbt.putBoolean("routeLocked", routeLocked);
        nbt.putBoolean("autoExport", autoExport);
        nbt.putBoolean("voidWaste", voidWasteFluids);
        nbt.putBoolean("voidByp", voidOverflowByproducts);

        ListTag inList = new ListTag();
        for (int i = 0; i < INPUT_TANK_COUNT; i++) {
            inList.add(inputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        nbt.put("inTanks", inList);

        ListTag outList = new ListTag();
        for (int i = 0; i < OUTPUT_TANK_COUNT; i++) {
            outList.add(outputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        nbt.put("outTanks", outList);
    }

    @Override
    public void readSyncNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        clientActive = nbt.getBoolean("cActive");
        clientComparator = nbt.getInt("cComp");
        clientRsInverted = nbt.getBoolean("cRsInv");
        clientEnergy = nbt.getLong("energy");
        clientStatus = Status.byOrdinal(nbt.getInt("status"));
        clientProgress = nbt.getInt("prog");
        clientTotalTicks = nbt.getInt("tot");
        clientParallel = nbt.getInt("par");
        clientActiveRouteId = nbt.contains("actRoute") ? ResourceLocation.tryParse(nbt.getString("actRoute")) : null;
        clientLockedRouteId = nbt.contains("lockRoute") ? ResourceLocation.tryParse(nbt.getString("lockRoute")) : null;
        clientRouteLocked = nbt.getBoolean("routeLocked");
        clientAutoExport = !nbt.contains("autoExport") || nbt.getBoolean("autoExport");
        clientVoidWasteFluids = nbt.getBoolean("voidWaste");
        clientVoidOverflowByproducts = nbt.getBoolean("voidByp");

        ListTag inList = nbt.getList("inTanks", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(INPUT_TANK_COUNT, inList.size()); i++) {
            inputTanks[i].readFromNBT(registries, inList.getCompound(i));
        }
        ListTag outList = nbt.getList("outTanks", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(OUTPUT_TANK_COUNT, outList.size()); i++) {
            outputTanks[i].readFromNBT(registries, outList.getCompound(i));
        }
    }
}
