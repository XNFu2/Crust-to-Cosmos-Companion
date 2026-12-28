package com.xnfu.crust_to_cosmos.feature.multiblock;

/**
 * Exposes true 64-bit {@code long} energy storage metrics without {@code int} saturation.
 * Implemented by {@link LongEnergyBuffer} for all Crust to Cosmos IE multiblocks, GUIs, and Jade.
 */
public interface ILongEnergyStorage {
    long getLongEnergyStored();

    long getLongMaxEnergyStored();

    long receiveLongEnergy(long maxReceive, boolean simulate);

    long extractLongEnergy(long maxExtract, boolean simulate);

    default boolean canReceiveLong() {
        return true;
    }

    default boolean canExtractLong() {
        return true;
    }
}
