package com.xnfu.crust_to_cosmos.feature.flint;

import net.minecraft.world.item.ItemStack;

/** Pure durability arithmetic shared by the Mixin, tool gates, repair recipe and unit tests. */
public final class FlintDurability {
    /** Same as a vanilla stone tool; a flint tool is "broken" at damage == max. */
    public static final int MAX_DURABILITY = 131;
    public static final int REPAIR_PER_SHARD = 48;

    private FlintDurability() {}

    public static boolean isFlintTool(ItemStack stack) {
        return FlintTools.isTool(stack);
    }

    /** Damage equal to max durability means zero durability left: retained, but unusable until repaired. */
    public static boolean isBroken(ItemStack stack) {
        return isFlintTool(stack) && stack.getDamageValue() >= stack.getMaxDamage();
    }

    /**
     * Final damage value after applying {@code lossAfterEnchantment} (already reduced by Unbreaking,
     * or zero when Unbreaking negated the loss). Unlike vanilla, reaching max clamps at max instead
     * of breaking the stack, so the item survives with zero durability and can never go past it.
     */
    public static int damageAfterLoss(int currentDamage, int maxDamage, int lossAfterEnchantment) {
        if (maxDamage <= 0) return 0;
        long next = (long) currentDamage + lossAfterEnchantment;
        return (int) Math.max(0L, Math.min(maxDamage, next));
    }

    /** Each occupied shard slot pays one shard and restores 48; excess repair is clamped, never refunded. */
    public static int repairAfter(int currentDamage, int shardSlots) {
        if (currentDamage <= 0 || shardSlots <= 0) return Math.max(0, currentDamage);
        long remaining = (long) currentDamage - (long) shardSlots * REPAIR_PER_SHARD;
        return (int) Math.max(0L, remaining);
    }
}
