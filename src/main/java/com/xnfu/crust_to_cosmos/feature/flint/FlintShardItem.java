package com.xnfu.crust_to_cosmos.feature.flint;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Flint shard item with a hint explaining how shards are obtained.
 */
public class FlintShardItem extends Item {
    public FlintShardItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        tooltipComponents.add(Component.translatable("tooltip.crust_to_cosmos.flint_shard.source")
                .withStyle(ChatFormatting.GRAY));
    }
}
