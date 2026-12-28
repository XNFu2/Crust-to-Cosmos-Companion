package com.xnfu.crust_to_cosmos.feature.ieext.press;

import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.BlockPos;

import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

public final class HeavyPressStructure extends MachineLayout {
    public static final HeavyPressStructure INSTANCE = new HeavyPressStructure();
    public static final BlockPos MASTER_POS = INSTANCE.masterPos();
    public static final BlockPos TRIGGER_POS = INSTANCE.triggerPos();
    public static final BlockPos REDSTONE_POS = INSTANCE.redstonePos();
    public static final BlockPos COMPARATOR_POS = INSTANCE.comparatorPos();

    public static final List<BlockPos> DEDICATED_INPUTS = INSTANCE.ports(PORT_INPUT_ITEM).stream()
            .filter(pos -> INSTANCE.getVisualFacing(pos) == net.minecraft.core.Direction.NORTH)
            .sorted(java.util.Comparator.comparingInt(BlockPos::getX)).toList();
    public static final BlockPos ITEM_IN = INSTANCE.ports(PORT_INPUT_ITEM).stream()
            .filter(pos -> INSTANCE.getVisualFacing(pos) == net.minecraft.core.Direction.WEST)
            .findFirst().orElseThrow();
    public static final BlockPos ITEM_OUT = INSTANCE.single(PORT_OUTPUT_ITEM);
    public static final BlockPos ENERGY_IN = INSTANCE.single(PORT_ENERGY_HV);

    private HeavyPressStructure() {
        super("heavy_metal_press", new BlockPos(5, 1, 2));
    }
}
