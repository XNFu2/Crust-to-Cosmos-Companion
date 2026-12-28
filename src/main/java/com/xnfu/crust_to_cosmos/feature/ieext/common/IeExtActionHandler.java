package com.xnfu.crust_to_cosmos.feature.ieext.common;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Common interface implemented by all four IE Extended {@code AbstractContainerMenu} classes
 * so {@code ModNetwork} can dispatch C2S actions and S2C sync packets without coupling.
 */
public interface IeExtActionHandler {
    int getMachineKind();

    BlockPos getMasterPos();

    void handleIeExtAction(ServerPlayer player, int actionId, int index, String extra);

    default void applyIeExtSync(CompoundTag data) {
    }
}
