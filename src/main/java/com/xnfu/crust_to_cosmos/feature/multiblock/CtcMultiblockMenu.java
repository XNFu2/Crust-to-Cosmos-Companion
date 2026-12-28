package com.xnfu.crust_to_cosmos.feature.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockBlockEntityMaster;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

/**
 * Shared container menu base for all Crust to Cosmos IE multiblocks.
 * Provides consistent distance and formed-multiblock {@link #stillValid(Player)} checks.
 */
public abstract class CtcMultiblockMenu extends AbstractContainerMenu {
    public final BlockPos masterPos;
    private final IMultiblockState openedState;

    protected CtcMultiblockMenu(MenuType<?> menuType, int containerId, BlockPos masterPos,
                                IMultiblockContext<? extends IMultiblockState> context) {
        super(menuType, containerId);
        this.masterPos = masterPos;
        this.openedState = context == null ? null : context.getState();
    }

    protected double maxValidDistanceSqr() {
        return 128.0;
    }

    @Override
    public boolean stillValid(Player player) {
        if (masterPos == null) {
            return false;
        }
        if (player.distanceToSqr(masterPos.getX() + 0.5, masterPos.getY() + 0.5, masterPos.getZ() + 0.5) > maxValidDistanceSqr()) {
            return false;
        }
        // A machine rebuilt at the same coordinates has a new inventory.
        return player.level().hasChunkAt(masterPos)
                && player.level().getBlockEntity(masterPos) instanceof MultiblockBlockEntityMaster<?> master
                && (openedState == null || master.getHelper().getState() == openedState);
    }
}
