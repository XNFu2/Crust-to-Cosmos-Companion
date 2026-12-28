package com.xnfu.crust_to_cosmos.feature.ieext.press;

import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.RangeItemView;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * State for the Heavy Multi-Station Metal Press.
 * Slots 0..9: 10 non-consumed molds (each with enable toggle + ghost item filter).
 * Slots 10..18: 9 input slots.
 * Slots 19..27: 9 output slots. Slots 28..37: one dedicated input per mold.
 */
public class HeavyPressState implements IMultiblockState {
    public static final int MOLD_COUNT = 10;
    public static final int SLOT_MOLD_START = 0;
    public static final int SLOT_MOLD_END = 10;
    public static final int SLOT_IN_START = 10;
    public static final int SLOT_IN_END = 19;
    public static final int SLOT_OUT_START = 19;
    public static final int SLOT_OUT_END = 28;
    public static final int SLOT_DEDICATED_START = SLOT_OUT_END;
    public static final int SLOT_DEDICATED_END = SLOT_DEDICATED_START + MOLD_COUNT;
    public static final int TOTAL_SLOTS = SLOT_DEDICATED_END;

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
        public int totalTicks = 15;
        public int parallel = 1;
        public long fePerTick = 0L;
        public int moldSlot = 0;
        public int stationMask;
        public ItemStack inputPreview = ItemStack.EMPTY;
        public ItemStack moldPreview = ItemStack.EMPTY;
        public List<ItemStack> outputs = new ArrayList<>();

        public CompoundTag save(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putInt("prog", progress);
            t.putInt("tot", totalTicks);
            t.putInt("par", parallel);
            t.putLong("fe", fePerTick);
            t.putInt("moldSlot", moldSlot);
            t.putInt("stationMask", stationMask);
            if (!inputPreview.isEmpty()) t.put("inPrev", inputPreview.save(reg));
            if (!moldPreview.isEmpty()) t.put("moldPrev", moldPreview.save(reg));
            ListTag outsTag = new ListTag();
            for (ItemStack s : outputs) {
                if (!s.isEmpty()) outsTag.add(s.save(reg));
            }
            t.put("outs", outsTag);
            return t;
        }

        public static ActiveJob load(CompoundTag t, HolderLookup.Provider reg) {
            ActiveJob j = new ActiveJob();
            j.progress = Math.max(0, t.getInt("prog"));
            j.totalTicks = Math.max(1, t.getInt("tot"));
            j.parallel = Math.max(1, t.getInt("par"));
            j.fePerTick = Math.max(0L, t.getLong("fe"));
            j.moldSlot = Math.clamp(t.getInt("moldSlot"), 0, MOLD_COUNT - 1);
            j.stationMask = t.getInt("stationMask") & ((1 << MOLD_COUNT) - 1);
            if (j.stationMask == 0) j.stationMask = 1 << j.moldSlot;
            if (t.contains("inPrev")) j.inputPreview = ItemStack.parse(reg, t.getCompound("inPrev")).orElse(ItemStack.EMPTY);
            if (t.contains("moldPrev")) j.moldPreview = ItemStack.parse(reg, t.getCompound("moldPrev")).orElse(ItemStack.EMPTY);
            if (t.contains("outs", Tag.TAG_LIST)) {
                ListTag list = t.getList("outs", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    ItemStack.parse(reg, list.getCompound(i)).ifPresent(j.outputs::add);
                }
            } else if (t.contains("out")) {
                // Backward compatibility with pre-refactor saves
                ItemStack.parse(reg, t.getCompound("out")).ifPresent(j.outputs::add);
            }
            return j;
        }
    }

    private final Runnable markDirty;
    private final Runnable syncCallback;
    private Level levelHint;

    public final RedstoneControl.RSState rsState = RedstoneControl.RSState.enabledByDefault();
    public final LongEnergyBuffer energy;
    public final IEnergyStorage energyInputView;
    public final ItemStackHandler inventory;
    public final IItemHandler inputView;
    public final IItemHandler outputView;
    public final IItemHandler[] dedicatedViews = new IItemHandler[MOLD_COUNT];
    int nextStation;
    int recipeRevision = -1;
    int settingsRevision;

    public final boolean[] moldEnabled = new boolean[MOLD_COUNT];
    public final ItemStack[] moldFilter = new ItemStack[MOLD_COUNT];
    public int lockedMoldSlot = -1;
    public boolean autoExport = true;
    public ActiveJob activeJob = null;
    public Status status = Status.IDLE;
    public boolean dirtySync = true;
    public boolean inputsDirty = true;
    public int tickCounter = 0;

    // Client animation & GUI display fields
    public boolean clientActive = false;
    public int clientStationMask;
    public int clientPreviewStation;
    public int clientComparator = 0;
    public boolean clientRsInverted = false;
    public boolean clientModelRefreshed = false;
    public float clientAnimPhase = 0.0F;
    public float prevClientAnimPhase = 0.0F;
    public ItemStack clientMoldPreview = ItemStack.EMPTY;
    public ItemStack clientInputPreview = ItemStack.EMPTY;
    public ItemStack clientOutputPreview = ItemStack.EMPTY;
    public long clientEnergy = 0L;
    public long clientCapacity = 2_000_000L;
    public int clientProgress = 0;
    public int clientTotalTicks = 0;
    public int clientParallel = 0;
    public Status clientStatus = Status.IDLE;

    public HeavyPressState(Runnable markDirty, Runnable syncCallback) {
        this.markDirty = markDirty;
        this.syncCallback = syncCallback;
        Arrays.fill(moldEnabled, true);
        Arrays.fill(moldFilter, ItemStack.EMPTY);

        this.energy = new LongEnergyBuffer(
                () -> CtcServerConfig.HP_ENERGY_CAPACITY.get(),
                () -> {
                    markDirty.run();
                    dirtySync = true;
                }
        );
        this.energyInputView = energy.receiverView(() -> CtcServerConfig.HP_MAX_ENERGY_INPUT.get());

        this.inventory = new ItemStackHandler(TOTAL_SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty.run();
                inputsDirty = true;
            }

            @Override
            public int getSlotLimit(int slot) {
                return (slot < SLOT_MOLD_END) ? 1 : 64;
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (slot < SLOT_MOLD_END) {
                    return levelHint == null || MetalPressRecipe.isValidMold(levelHint, stack);
                }
                return true;
            }
        };

        this.inputView = new RangeItemView(inventory, SLOT_IN_START, SLOT_IN_END, true, false);
        this.outputView = new RangeItemView(inventory, SLOT_OUT_START, SLOT_OUT_END, false, true);
        for (int i = 0; i < MOLD_COUNT; i++) {
            int slot = SLOT_DEDICATED_START + i;
            dedicatedViews[i] = new RangeItemView(inventory, slot, slot + 1, true, false);
        }
    }

    public void setLevelHint(Level level) {
        this.levelHint = level;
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
        settingsRevision++;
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
        nbt.putInt("nextStation", nextStation);
        writeSettings(nbt, reg);
        nbt.putInt("status", status.ordinal());
        if (activeJob != null) {
            nbt.put("job", activeJob.save(reg));
        }
    }

    private void writeSettings(CompoundTag nbt, HolderLookup.Provider reg) {
        byte[] en = new byte[MOLD_COUNT];
        ListTag filters = new ListTag();
        for (int i = 0; i < MOLD_COUNT; i++) {
            en[i] = (byte) (moldEnabled[i] ? 1 : 0);
            CompoundTag ft = new CompoundTag();
            if (!moldFilter[i].isEmpty()) {
                ft.put("item", moldFilter[i].save(reg));
            }
            filters.add(ft);
        }
        nbt.putByteArray("moldEn", en);
        nbt.put("moldFilters", filters);
        nbt.putInt("lockedMold", lockedMoldSlot);
        nbt.putBoolean("autoExport", autoExport);
    }

    @Override
    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider reg) {
        energy.readNBT(nbt, "energy");
        if (nbt.contains("inv")) {
            // ItemStackHandler restores the serialized length before loading its slots.
            CompoundTag inv = nbt.getCompound("inv");
            if (inv.getInt("Size") != TOTAL_SLOTS) {
                inv = inv.copy();
                inv.putInt("Size", TOTAL_SLOTS);
            }
            inventory.deserializeNBT(reg, inv);
        }
        settingsRevision++;
        nextStation = Math.floorMod(nbt.getInt("nextStation"), MOLD_COUNT);
        byte[] en = nbt.getByteArray("moldEn");
        if (en.length == MOLD_COUNT) {
            for (int i = 0; i < MOLD_COUNT; i++) moldEnabled[i] = en[i] != 0;
        }
        ListTag filters = nbt.getList("moldFilters", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(MOLD_COUNT, filters.size()); i++) {
            CompoundTag ft = filters.getCompound(i);
            moldFilter[i] = ft.contains("item")
                    ? ItemStack.parse(reg, ft.getCompound("item")).orElse(ItemStack.EMPTY)
                    : ItemStack.EMPTY;
        }
        lockedMoldSlot = nbt.contains("lockedMold") ? Math.max(-1, Math.min(MOLD_COUNT - 1, nbt.getInt("lockedMold"))) : -1;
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
        writeProgress(nbt);
        if (activeJob != null) {
            nbt.putInt("previewStation", activeJob.moldSlot);
            if (!activeJob.moldPreview.isEmpty()) nbt.put("mPrev", activeJob.moldPreview.save(reg));
            if (!activeJob.inputPreview.isEmpty()) nbt.put("iPrev", activeJob.inputPreview.save(reg));
            if (!activeJob.outputs.isEmpty()) nbt.put("oPrev", activeJob.outputs.get(0).copyWithCount(1).save(reg));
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
        clientStationMask = nbt.getInt("stationMask");
        clientPreviewStation = nbt.getInt("previewStation");
        clientProgress = nbt.getInt("prog");
        clientTotalTicks = nbt.getInt("tot");
        clientParallel = nbt.getInt("par");
        clientMoldPreview = nbt.contains("mPrev") ? ItemStack.parse(reg, nbt.getCompound("mPrev")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        clientInputPreview = nbt.contains("iPrev") ? ItemStack.parse(reg, nbt.getCompound("iPrev")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        clientOutputPreview = nbt.contains("oPrev") ? ItemStack.parse(reg, nbt.getCompound("oPrev")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
    }

    private void writeProgress(CompoundTag nbt) {
        nbt.putLong("energy", energy.getLongEnergyStored());
        nbt.putLong("cap", energy.getLongMaxEnergyStored());
        nbt.putInt("status", status.ordinal());
        nbt.putInt("stationMask", activeJob == null ? 0 : activeJob.stationMask);
        if (activeJob != null) {
            nbt.putInt("prog", activeJob.progress);
            nbt.putInt("tot", activeJob.totalTicks);
            nbt.putInt("par", activeJob.parallel);
        }
    }

    public CompoundTag buildGuiSyncTag(HolderLookup.Provider reg) {
        return buildGuiSyncTag(reg, true);
    }

    CompoundTag buildGuiSyncTag(HolderLookup.Provider reg, boolean includeSettings) {
        var tag = new CompoundTag();
        writeProgress(tag);
        if (includeSettings) writeSettings(tag, reg);
        return tag;
    }
}
