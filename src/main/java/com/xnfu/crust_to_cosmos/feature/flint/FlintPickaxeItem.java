package com.xnfu.crust_to_cosmos.feature.flint;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbility;

final class FlintPickaxeItem extends PickaxeItem {
    FlintPickaxeItem(Tier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        return FlintDurability.isBroken(stack) ? 0.0F : super.getDestroySpeed(stack, state);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return !FlintDurability.isBroken(stack) && super.canPerformAction(stack, ability);
    }
}
