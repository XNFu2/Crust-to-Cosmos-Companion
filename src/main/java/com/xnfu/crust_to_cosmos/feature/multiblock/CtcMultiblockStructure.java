package com.xnfu.crust_to_cosmos.feature.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/** Template coordinates are viewed from +Z. A hammer on the south face is IE rotation NONE. */
public interface CtcMultiblockStructure {
    String machineKey();
    int sizeX();
    int sizeY();
    int sizeZ();
    BlockPos masterPos();
    BlockPos triggerPos();
    BlockPos redstonePos();
    BlockPos comparatorPos();
    Map<BlockPos, ResourceLocation> getBlueprint();
    BlockState getTemplateState(BlockPos pos);
    VoxelShape getShape(BlockPos pos);
    CtcPartVisualRole getVisualRole(BlockPos pos);
    Direction getVisualFacing(BlockPos pos);
}
