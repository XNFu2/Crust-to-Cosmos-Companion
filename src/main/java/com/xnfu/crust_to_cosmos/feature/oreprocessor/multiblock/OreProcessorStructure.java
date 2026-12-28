package com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.blocks.util.RelativeBlockFace;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.Faces;
import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.BlockPos;

import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

public final class OreProcessorStructure extends MachineLayout {
    public static final OreProcessorStructure INSTANCE = new OreProcessorStructure();
    public static final BlockPos MASTER_POS = INSTANCE.masterPos();
    public static final BlockPos TRIGGER_POS = INSTANCE.triggerPos();
    public static final BlockPos REDSTONE_POS = INSTANCE.redstonePos();
    public static final BlockPos COMPARATOR_POS = INSTANCE.comparatorPos();

    public static final RelativeBlockFace FACE_BACK = Faces.BACK;
    public static final RelativeBlockFace FACE_WEST = Faces.WEST_X0;
    public static final RelativeBlockFace FACE_EAST = Faces.EAST_XMAX;
    public static final RelativeBlockFace FACE_UP = Faces.UP;

    public static final List<BlockPos> ENERGY_INPUTS = INSTANCE.ports(PORT_ENERGY_HV);
    public static final List<BlockPos> FLUID_INPUTS = INSTANCE.ports(PORT_INPUT_FLUID);
    public static final BlockPos PRIMARY_ITEM_IN = INSTANCE.ports(PORT_INPUT_ITEM).getFirst();
    public static final BlockPos ADDITIVE_ITEM_IN = INSTANCE.ports(PORT_INPUT_ITEM).getLast();
    public static final BlockPos PRIMARY_ITEM_OUT = INSTANCE.ports(PORT_OUTPUT_ITEM).getLast();
    public static final BlockPos BYPRODUCT_ITEM_OUT = INSTANCE.ports(PORT_OUTPUT_ITEM).getFirst();
    public static final BlockPos FLUID_OUT_BYPRODUCT = INSTANCE.single(PORT_OUTPUT_FLUID);
    public static final BlockPos FLUID_OUT_GAS = INSTANCE.single(PORT_OUTPUT_GAS);

    private OreProcessorStructure() {
        super("ore_processor", new BlockPos(7, 1, 8));
    }
}
