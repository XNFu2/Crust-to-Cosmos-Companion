package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** Every cached capability is bound to both its local part and its original controller. */
final class AdvancedPorts {
    private AdvancedPorts() {}

    static IItemHandler items(AdvancedBlockEntity part, Direction side) {
        var layout = part.layout();
        boolean input = part.hasPort(layout.input);
        var state = part.port(side, input ? layout.input : layout.output);
        if (state == null) return null;
        var target = input ? state.input : state.output;
        return new IItemHandler() {
            private boolean active() { return attached(part, state); }
            @Override public int getSlots() { return target.getSlots(); }
            @Override public int getSlotLimit(int index) { return target.getSlotLimit(index); }
            @Override public ItemStack getStackInSlot(int index) {
                return active() ? target.getStackInSlot(index) : ItemStack.EMPTY;
            }
            @Override public boolean isItemValid(int index, ItemStack stack) {
                return active() && target.isItemValid(index, stack);
            }
            @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
                return active() ? target.insertItem(index, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int index, int amount, boolean simulate) {
                return active() ? target.extractItem(index, amount, simulate) : ItemStack.EMPTY;
            }
        };
    }

    static IEnergyStorage energy(AdvancedBlockEntity part, Direction side) {
        var state = part.port(side, part.layout().power);
        if (state == null) return null;
        return new IEnergyStorage() {
            @Override public int receiveEnergy(int n, boolean simulate) {
                return canReceive() ? state.energy.receiveEnergy(n, simulate) : 0;
            }
            @Override public int extractEnergy(int n, boolean simulate) { return 0; }
            @Override public int getEnergyStored() { return canReceive() ? state.energy.getEnergyStored() : 0; }
            @Override public int getMaxEnergyStored() { return state.energy.getMaxEnergyStored(); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return attached(part, state); }
        };
    }

    static IFluidHandler fluid(AdvancedBlockEntity part, Direction side) {
        var state = part.port(side, part.layout().fluid);
        if (state == null) return null;
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public int getTankCapacity(int i) { return state.fluid.getTankCapacity(i); }
            @Override public FluidStack getFluidInTank(int i) {
                return attached(part, state) ? state.fluid.getFluidInTank(i) : FluidStack.EMPTY;
            }
            @Override public boolean isFluidValid(int i, FluidStack stack) {
                return attached(part, state) && state.fluid.isFluidValid(i, stack);
            }
            @Override public int fill(FluidStack resource, FluidAction action) {
                return attached(part, state) ? state.fluid.fill(resource, action) : 0;
            }
            @Override public FluidStack drain(FluidStack resource, FluidAction action) { return FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
        };
    }

    private static boolean attached(AdvancedBlockEntity part, AdvancedState state) {
        var owner = part.master();
        return owner != null && owner.state() == state;
    }
}
