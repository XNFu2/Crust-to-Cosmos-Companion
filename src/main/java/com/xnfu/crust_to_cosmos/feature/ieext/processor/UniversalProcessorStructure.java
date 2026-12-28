package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.BlockPos;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

public final class UniversalProcessorStructure extends MachineLayout {
    public static final UniversalProcessorStructure INSTANCE = new UniversalProcessorStructure();
    public static final BlockPos MASTER_POS = INSTANCE.masterPos();
    public static final BlockPos TRIGGER_POS = INSTANCE.triggerPos();
    public static final BlockPos REDSTONE_POS = INSTANCE.redstonePos();
    public static final BlockPos COMPARATOR_POS = INSTANCE.comparatorPos();

    public static final BlockPos ITEM_IN = INSTANCE.single(PORT_INPUT_ITEM);
    public static final BlockPos ITEM_OUT = INSTANCE.single(PORT_OUTPUT_ITEM);
    public static final BlockPos ENERGY_IN = INSTANCE.single(PORT_ENERGY_HV);
    // Preserve the order in which players wire the primary and secondary tanks.
    public static final BlockPos FLUID_IN_1 = INSTANCE.ports(PORT_INPUT_FLUID).getLast();
    public static final BlockPos FLUID_IN_2 = INSTANCE.ports(PORT_INPUT_FLUID).getFirst();
    public static final BlockPos FLUID_OUT = INSTANCE.single(PORT_OUTPUT_FLUID);

    private UniversalProcessorStructure() {
        super("universal_processor", new BlockPos(2, 1, 1));
    }
}
