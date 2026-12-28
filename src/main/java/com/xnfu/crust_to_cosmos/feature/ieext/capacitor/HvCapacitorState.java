package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.Arrays;

/**
 * Persisted & synced state of the 7x3x3 Large Industrial HV Capacitor Bank.
 * True 64-bit {@code long} energy storage (default 100 GFE) with 9 independently
 * configurable ports, each capped at {@link Integer#MAX_VALUE} FE/t.
 */
public class HvCapacitorState implements IMultiblockState {
    public static final int PORT_COUNT = 9;
    public static final int MAX_PORT_TRANSFER = Integer.MAX_VALUE;

    public static final int SLOT_CHARGE_0 = 0;
    public static final int SLOT_CHARGE_1 = 1;
    public static final int SLOT_DISCHARGE_0 = 2;
    public static final int SLOT_DISCHARGE_1 = 3;
    public static final int TOTAL_SLOTS = 4;

    public enum RedstoneMode {
        GATE_OUTPUT("gate_output"),
        GATE_ALL("gate_all"),
        GATE_INPUT("gate_input");

        private final String key;

        RedstoneMode(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }

        public RedstoneMode next() {
            RedstoneMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        public static RedstoneMode byOrdinal(int o) {
            RedstoneMode[] v = values();
            return (o < 0 || o >= v.length) ? GATE_OUTPUT : v[o];
        }
    }

    private final Runnable markDirty;
    private final Runnable syncCallback;

    public final RedstoneControl.RSState rsState = RedstoneControl.RSState.enabledByDefault();
    public final LongEnergyBuffer energy;
    public final IOSideConfig[] portConfigs = new IOSideConfig[PORT_COUNT];
    public final IEnergyStorage[] portViews = new IEnergyStorage[PORT_COUNT];
    public final ItemStackHandler inventory;

    public RedstoneMode redstoneMode = RedstoneMode.GATE_OUTPUT;
    public boolean lastRsAllowed = true;
    public boolean dirtySync = true;
    public int tickCounter = 0;
    public int portConfigVersion = 0;
    public int lastRenderedPortVersion = -1;

    // Client-side animation & display state
    public long clientEnergy = 0L;
    public long clientCapacity = 100_000_000_000L;
    public long clientNetFePerTick = 0L;
    public int clientComparator = 0;
    public boolean clientRsInverted = false;
    public boolean clientModelRefreshed = false;
    public RedstoneMode clientRedstoneMode = RedstoneMode.GATE_OUTPUT;
    public final IOSideConfig[] clientPortConfigs = new IOSideConfig[PORT_COUNT];
    public int clientPortConfigVersion = -1;
    public float smoothFillRatio = 0.0F;

    public HvCapacitorState(Runnable markDirty, Runnable syncCallback) {
        this.markDirty = markDirty;
        this.syncCallback = syncCallback;
        this.energy = new LongEnergyBuffer(
                () -> CtcServerConfig.CAP_ENERGY_CAPACITY.get(),
                () -> {
                    markDirty.run();
                    dirtySync = true;
                }
        );

        for (int i = 0; i < PORT_COUNT; i++) {
            final int idx = i;
            IOSideConfig def = HvCapacitorStructure.PORTS.get(i).defaultMode();
            portConfigs[i] = def;
            clientPortConfigs[i] = def;
            portViews[i] = energy.configurablePortView(
                    () -> portConfigs[idx],
                    this::allowsInput,
                    this::allowsOutput,
                    MAX_PORT_TRANSFER
            );
        }

        this.inventory = new ItemStackHandler(TOTAL_SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty.run();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.getCapability(Capabilities.EnergyStorage.ITEM) != null;
            }
        };
    }

    public RedstoneControl.RSState rsState() {
        return rsState;
    }

    public boolean allowsInput() {
        return switch (redstoneMode) {
            case GATE_OUTPUT -> true;
            case GATE_ALL, GATE_INPUT -> lastRsAllowed;
        };
    }

    public boolean allowsOutput() {
        return switch (redstoneMode) {
            case GATE_INPUT -> true;
            case GATE_ALL, GATE_OUTPUT -> lastRsAllowed;
        };
    }

    public int getComparatorOutput() {
        return energy.scaleToComparator();
    }

    public IOSideConfig cyclePort(int index) {
        if (index < 0 || index >= PORT_COUNT) {
            return IOSideConfig.NONE;
        }
        portConfigs[index] = IOSideConfig.next(portConfigs[index]);
        portConfigVersion++;
        notifyChanged();
        return portConfigs[index];
    }

    public void notifyChanged() {
        dirtySync = true;
        markDirty.run();
        syncCallback.run();
    }

    public boolean isRedstoneInverted(HolderLookup.Provider registries) {
        return MultiblockInventoryUtils.isRedstoneInverted(rsState, registries);
    }

    @Override
    public void writeSaveNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        energy.writeNBT(nbt, "energy");
        nbt.putInt("rsMode", redstoneMode.ordinal());
        nbt.put("inventory", inventory.serializeNBT(registries));
        int[] cfgs = new int[PORT_COUNT];
        for (int i = 0; i < PORT_COUNT; i++) {
            cfgs[i] = portConfigs[i].ordinal();
        }
        nbt.putIntArray("ports", cfgs);
    }

    @Override
    public void readSaveNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        energy.readNBT(nbt, "energy");
        redstoneMode = RedstoneMode.byOrdinal(nbt.getInt("rsMode"));
        if (nbt.contains("inventory")) {
            inventory.deserializeNBT(registries, nbt.getCompound("inventory"));
        }
        int[] cfgs = nbt.getIntArray("ports");
        if (cfgs.length == PORT_COUNT) {
            for (int i = 0; i < PORT_COUNT; i++) {
                int ord = cfgs[i];
                portConfigs[i] = (ord >= 0 && ord < IOSideConfig.VALUES.length)
                        ? IOSideConfig.VALUES[ord]
                        : HvCapacitorStructure.PORTS.get(i).defaultMode();
            }
        }
        portConfigVersion++;
    }

    @Override
    public void writeSyncNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        nbt.putLong("energy", energy.getLongEnergyStored());
        nbt.putLong("cap", energy.getLongMaxEnergyStored());
        nbt.putLong("net", energy.getAvgNetFePerTick());
        nbt.putInt("comp", getComparatorOutput());
        nbt.putInt("rsMode", redstoneMode.ordinal());
        nbt.putBoolean("rsInv", isRedstoneInverted(registries));
        nbt.putInt("pVer", portConfigVersion);
        int[] cfgs = new int[PORT_COUNT];
        for (int i = 0; i < PORT_COUNT; i++) {
            cfgs[i] = portConfigs[i].ordinal();
        }
        nbt.putIntArray("ports", cfgs);
    }

    @Override
    public void readSyncNBT(CompoundTag nbt, HolderLookup.Provider registries) {
        clientEnergy = nbt.getLong("energy");
        clientCapacity = Math.max(1L, nbt.getLong("cap"));
        clientNetFePerTick = nbt.getLong("net");
        clientComparator = nbt.getInt("comp");
        clientRedstoneMode = RedstoneMode.byOrdinal(nbt.getInt("rsMode"));
        clientRsInverted = nbt.getBoolean("rsInv");
        int newVer = nbt.getInt("pVer");
        int[] cfgs = nbt.getIntArray("ports");
        if (cfgs.length == PORT_COUNT) {
            for (int i = 0; i < PORT_COUNT; i++) {
                int ord = cfgs[i];
                IOSideConfig next = (ord >= 0 && ord < IOSideConfig.VALUES.length)
                        ? IOSideConfig.VALUES[ord] : IOSideConfig.NONE;
                clientPortConfigs[i] = next;
                portConfigs[i] = next;
            }
        }
        if (newVer != clientPortConfigVersion) {
            clientPortConfigVersion = newVer;
            portConfigVersion = newVer;
        }
    }

    public CompoundTag buildGuiSyncTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeSyncNBT(tag, registries);
        return tag;
    }

    public String portSummaryDebug() {
        return Arrays.toString(portConfigs);
    }
}
