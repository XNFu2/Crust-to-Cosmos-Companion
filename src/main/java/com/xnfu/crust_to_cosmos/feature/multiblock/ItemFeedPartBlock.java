package com.xnfu.crust_to_cosmos.feature.multiblock;

import blusunrize.immersiveengineering.api.IEProperties;
import blusunrize.immersiveengineering.api.multiblocks.blocks.MultiblockRegistration;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockPartBlock;
import blusunrize.immersiveengineering.api.utils.DirectionUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * Let a conveyor's dropped item cross the inlet plane just enough to trigger IE's
 * entityInside callback. No area polling, and no change to player or support shapes.
 */
public final class ItemFeedPartBlock<S extends IMultiblockState> extends MultiblockPartBlock<S> {
    private static final Map<Direction, VoxelShape> FEED_SHAPES = Map.of(
            Direction.NORTH, box(0, 0, 0.25, 16, 16, 16),
            Direction.SOUTH, box(0, 0, 0, 16, 16, 15.75),
            Direction.WEST, box(0.25, 0, 0, 16, 16, 16),
            Direction.EAST, box(0, 0, 0, 15.75, 16, 16)
    );
    private final CtcMultiblockStructure layout;

    public ItemFeedPartBlock(Properties properties, MultiblockRegistration<S> registration, CtcMultiblockStructure layout) {
        super(properties, registration);
        this.layout = layout;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext collision && collision.getEntity() instanceof ItemEntity
                && level.getBlockEntity(pos) instanceof IMultiblockBE<?> part) {
            var local = part.getHelper().getPositionInMB();
            if (layout.getVisualRole(local) == CtcPartVisualRole.PORT_INPUT_ITEM) {
                var rotation = DirectionUtils.getRotationBetweenFacings(Direction.NORTH, state.getValue(IEProperties.FACING_HORIZONTAL));
                if (rotation != null) return FEED_SHAPES.get(rotation.rotate(layout.getVisualFacing(local)));
            }
        }
        return super.getCollisionShape(state, level, pos, context);
    }
}
