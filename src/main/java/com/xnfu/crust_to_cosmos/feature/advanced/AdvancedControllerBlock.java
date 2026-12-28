package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The clicked horizontal side of the faceplate is the front of the machine. */
final class AdvancedControllerBlock extends Block {
    private final AdvancedMachine machine;

    AdvancedControllerBlock(AdvancedMachine machine) {
        super(AdvancedMachine.metal());
        this.machine = machine;
    }

    InteractionResult interact(Level level, BlockPos pos, Player player, Direction face, boolean build) {
        Direction front = face.getAxis().isHorizontal() ? face : player.getDirection().getOpposite();
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) machine.togglePreview(pos, front);
        } else if (!level.isClientSide && player.mayBuild() && !player.isSpectator()) {
            if (build) AssemblyToolItem.build(level, machine, pos, front, player);
            else AdvancedAssembly.form(level, machine, pos, front, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hit) {
        // Vanilla also invokes this fallback for regular held items, before attempting placement.
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        return interact(level, pos, player, hit.getDirection(), false);
    }
}
