package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.RelativeBlockFace;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils.Faces;
import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class HvCapacitorStructure extends MachineLayout {
    public static final HvCapacitorStructure INSTANCE = new HvCapacitorStructure();
    public static final BlockPos MASTER_POS = INSTANCE.masterPos();
    public static final BlockPos TRIGGER_POS = INSTANCE.triggerPos();
    public static final BlockPos REDSTONE_POS = INSTANCE.redstonePos();
    public static final BlockPos COMPARATOR_POS = INSTANCE.comparatorPos();

    public record CapPortDef(int index, BlockPos pos, RelativeBlockFace face, IOSideConfig defaultMode, String key) {}

    // The saved port indices and GUI ordering remain stable even as the casing changes.
    public static final List<CapPortDef> PORTS = List.of(
            new CapPortDef(0, new BlockPos(1, 2, 1), Faces.UP, IOSideConfig.INPUT, "top_0"),
            new CapPortDef(1, new BlockPos(3, 2, 1), Faces.UP, IOSideConfig.INPUT, "top_1"),
            new CapPortDef(2, new BlockPos(5, 2, 1), Faces.UP, IOSideConfig.INPUT, "top_2"),
            new CapPortDef(3, new BlockPos(0, 1, 1), Faces.WEST_X0, IOSideConfig.INPUT, "west_0"),
            new CapPortDef(4, new BlockPos(0, 1, 0), Faces.WEST_X0, IOSideConfig.INPUT, "west_1"),
            new CapPortDef(5, new BlockPos(6, 1, 1), Faces.EAST_XMAX, IOSideConfig.OUTPUT, "east_0"),
            new CapPortDef(6, new BlockPos(6, 1, 0), Faces.EAST_XMAX, IOSideConfig.OUTPUT, "east_1"),
            new CapPortDef(7, new BlockPos(1, 1, 0), Faces.BACK, IOSideConfig.OUTPUT, "back_0"),
            new CapPortDef(8, new BlockPos(5, 1, 0), Faces.BACK, IOSideConfig.OUTPUT, "back_1")
    );

    private static final Map<BlockPos, CapPortDef> PORT_BY_POS = PORTS.stream()
            .collect(Collectors.toUnmodifiableMap(CapPortDef::pos, Function.identity()));

    public static CapPortDef findPort(BlockPos pos) {
        return PORT_BY_POS.get(pos);
    }

    private HvCapacitorStructure() {
        super("hv_capacitor_bank", new BlockPos(3, 1, 1));
    }
}
