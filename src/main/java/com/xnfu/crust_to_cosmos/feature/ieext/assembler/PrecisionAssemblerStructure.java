package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.BlockPos;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

public final class PrecisionAssemblerStructure extends MachineLayout {
    public static final PrecisionAssemblerStructure INSTANCE = new PrecisionAssemblerStructure();
    public static final BlockPos MASTER_POS = INSTANCE.masterPos();
    public static final BlockPos TRIGGER_POS = INSTANCE.triggerPos();
    public static final BlockPos REDSTONE_POS = INSTANCE.redstonePos();
    public static final BlockPos COMPARATOR_POS = INSTANCE.comparatorPos();

    public static final BlockPos ITEM_IN = INSTANCE.single(PORT_INPUT_ITEM);
    public static final BlockPos ITEM_OUT = INSTANCE.single(PORT_OUTPUT_ITEM);
    public static final BlockPos ENERGY_IN = INSTANCE.single(PORT_ENERGY_HV);
    public static final BlockPos FLUID_IN = INSTANCE.single(PORT_INPUT_FLUID);

    private PrecisionAssemblerStructure() {
        super("precision_assembler", new BlockPos(2, 1, 2));
    }
}
