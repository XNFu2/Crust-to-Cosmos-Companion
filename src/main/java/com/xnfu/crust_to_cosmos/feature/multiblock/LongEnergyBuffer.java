package com.xnfu.crust_to_cosmos.feature.multiblock;

import blusunrize.immersiveengineering.api.IEEnums;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Reusable 64-bit {@code long} precision energy buffer with overflow-safe comparator
 * scaling, rolling 20-tick net throughput tracking, and safe per-port {@code IEnergyStorage} views.
 */
public final class LongEnergyBuffer implements ILongEnergyStorage {
    private static final int FLOW_WINDOW = 20;

    private final LongSupplier capacitySupplier;
    private final Runnable onChanged;
    private long stored = 0L;

    private final long[] flowHistory = new long[FLOW_WINDOW];
    private int flowCursor = 0;
    private long runningFlowSum = 0L;
    private long currentTickDelta = 0L;
    private long avgNetFePerTick = 0L;

    public LongEnergyBuffer(LongSupplier capacitySupplier, Runnable onChanged) {
        this.capacitySupplier = capacitySupplier;
        this.onChanged = onChanged != null ? onChanged : () -> {};
    }

    @Override
    public long getLongEnergyStored() {
        return Math.min(stored, getLongMaxEnergyStored());
    }

    @Override
    public long getLongMaxEnergyStored() {
        return Math.max(1L, capacitySupplier.getAsLong());
    }

    public void setStored(long value) {
        long clamped = Math.max(0L, Math.min(getLongMaxEnergyStored(), value));
        if (clamped != this.stored) {
            this.stored = clamped;
            onChanged.run();
        }
    }

    @Override
    public long receiveLongEnergy(long maxReceive, boolean simulate) {
        if (maxReceive <= 0L) {
            return 0L;
        }
        long cap = getLongMaxEnergyStored();
        long cur = Math.min(stored, cap);
        long space = Math.max(0L, cap - cur);
        long accepted = Math.min(maxReceive, space);
        if (!simulate && accepted > 0L) {
            stored = cur + accepted;
            currentTickDelta += accepted;
            onChanged.run();
        }
        return accepted;
    }

    @Override
    public long extractLongEnergy(long maxExtract, boolean simulate) {
        if (maxExtract <= 0L) {
            return 0L;
        }
        long cur = Math.min(stored, getLongMaxEnergyStored());
        long extracted = Math.min(maxExtract, cur);
        if (!simulate && extracted > 0L) {
            stored = cur - extracted;
            currentTickDelta -= extracted;
            onChanged.run();
        }
        return extracted;
    }

    /**
     * Call once per server tick to update the rolling 20-tick average net FE/t in O(1).
     *
     * @return {@code true} if the average throughput changed since the previous tick.
     */
    public boolean tickFlowWindow() {
        runningFlowSum -= flowHistory[flowCursor];
        flowHistory[flowCursor] = currentTickDelta;
        runningFlowSum += currentTickDelta;
        currentTickDelta = 0L;
        flowCursor = (flowCursor + 1) % FLOW_WINDOW;
        long nextAvg = runningFlowSum / FLOW_WINDOW;
        boolean changed = nextAvg != avgNetFePerTick;
        avgNetFePerTick = nextAvg;
        return changed;
    }

    public long getAvgNetFePerTick() {
        return avgNetFePerTick;
    }

    /**
     * Overflow-safe 0..15 comparator signal calculation for arbitrary {@code long} capacities.
     */
    public int scaleToComparator() {
        long cap = getLongMaxEnergyStored();
        long cur = getLongEnergyStored();
        if (cur <= 0L) {
            return 0;
        }
        if (cur >= cap) {
            return 15;
        }
        int val = (int) Math.floor(15.0 * ((double) cur / (double) cap));
        return Math.max(1, Math.min(15, val));
    }

    public void writeNBT(CompoundTag tag, String key) {
        tag.putLong(key, getLongEnergyStored());
    }

    public void readNBT(CompoundTag tag, String key) {
        stored = Math.max(0L, Math.min(getLongMaxEnergyStored(), tag.getLong(key)));
    }

    /**
     * Input-only IEnergyStorage view capped at {@code maxReceivePerPort} per call.
     */
    public IEnergyStorage receiverView(Supplier<Integer> maxReceivePerPort) {
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int maxReceive, boolean simulate) {
                if (maxReceive <= 0) {
                    return 0;
                }
                int limit = Math.max(0, maxReceivePerPort.get());
                long accepted = receiveLongEnergy(Math.min(maxReceive, limit), simulate);
                return (int) Math.min(Integer.MAX_VALUE, accepted);
            }

            @Override
            public int extractEnergy(int maxExtract, boolean simulate) {
                return 0;
            }

            @Override
            public int getEnergyStored() {
                return (int) Math.min(Integer.MAX_VALUE, getLongEnergyStored());
            }

            @Override
            public int getMaxEnergyStored() {
                return (int) Math.min(Integer.MAX_VALUE, getLongMaxEnergyStored());
            }

            @Override
            public boolean canExtract() {
                return false;
            }

            @Override
            public boolean canReceive() {
                return true;
            }
        };
    }

    /**
     * Configurable IE-style side energy view whose per-call transfer limit can be
     * up to {@link Integer#MAX_VALUE}.
     */
    public IEnergyStorage configurablePortView(
            Supplier<IEEnums.IOSideConfig> modeGetter,
            BooleanSupplier allowInput,
            BooleanSupplier allowOutput,
            int maxPerPort
    ) {
        final int cap = Math.max(1, maxPerPort);
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int maxReceive, boolean simulate) {
                if (maxReceive <= 0 || modeGetter.get() != IEEnums.IOSideConfig.INPUT || !allowInput.getAsBoolean()) {
                    return 0;
                }
                long accepted = receiveLongEnergy(Math.min(maxReceive, cap), simulate);
                return (int) Math.min(Integer.MAX_VALUE, accepted);
            }

            @Override
            public int extractEnergy(int maxExtract, boolean simulate) {
                if (maxExtract <= 0 || modeGetter.get() != IEEnums.IOSideConfig.OUTPUT || !allowOutput.getAsBoolean()) {
                    return 0;
                }
                long extracted = extractLongEnergy(Math.min(maxExtract, cap), simulate);
                return (int) Math.min(Integer.MAX_VALUE, extracted);
            }

            @Override
            public int getEnergyStored() {
                return (int) Math.min(Integer.MAX_VALUE, getLongEnergyStored());
            }

            @Override
            public int getMaxEnergyStored() {
                return (int) Math.min(Integer.MAX_VALUE, getLongMaxEnergyStored());
            }

            @Override
            public boolean canExtract() {
                return modeGetter.get() == IEEnums.IOSideConfig.OUTPUT && allowOutput.getAsBoolean();
            }

            @Override
            public boolean canReceive() {
                return modeGetter.get() == IEEnums.IOSideConfig.INPUT && allowInput.getAsBoolean();
            }
        };
    }

    /**
     * Human-readable FE formatter handling full 64-bit {@code long} magnitudes.
     */
    public static String formatFe(long n) {
        boolean neg = n < 0L;
        double val = neg ? -(double) n : (double) n;
        String sign = neg ? "-" : "";
        if (val >= 1_000_000_000_000_000_000.0) {
            return String.format("%s%.2fE", sign, val / 1_000_000_000_000_000_000.0);
        }
        if (val >= 1_000_000_000_000_000.0) {
            return String.format("%s%.2fP", sign, val / 1_000_000_000_000_000.0);
        }
        if (val >= 1_000_000_000_000.0) {
            return String.format("%s%.2fT", sign, val / 1_000_000_000_000.0);
        }
        if (val >= 1_000_000_000.0) {
            return String.format("%s%.2fG", sign, val / 1_000_000_000.0);
        }
        if (val >= 1_000_000.0) {
            return String.format("%s%.2fM", sign, val / 1_000_000.0);
        }
        if (val >= 10_000.0) {
            return String.format("%s%.1fk", sign, val / 1_000.0);
        }
        return Long.toString(n);
    }

    /**
     * Compact ETA string based on current stored/capacity and net FE/t flow.
     */
    public static String formatEta(long stored, long capacity, long netPerTick) {
        if (netPerTick == 0L) {
            return "--";
        }
        long ticks;
        if (netPerTick > 0L) {
            long rem = Math.max(0L, capacity - stored);
            if (rem == 0L) {
                return "0s";
            }
            ticks = rem / netPerTick;
        } else {
            if (stored <= 0L) {
                return "0s";
            }
            ticks = stored / (-netPerTick);
        }
        long secs = Math.max(0L, ticks / 20L);
        if (secs < 60L) {
            return secs + "s";
        }
        long mins = secs / 60L;
        if (mins < 60L) {
            return mins + "m" + (secs % 60L) + "s";
        }
        long hours = mins / 60L;
        if (hours < 24L) {
            return hours + "h" + (mins % 60L) + "m";
        }
        long days = hours / 24L;
        return days + "d" + (hours % 24L) + "h";
    }
}
