package com.xnfu.crust_to_cosmos.feature.flint;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class FlintRepair extends CustomRecipe {
    FlintRepair(CraftingBookCategory category) {
        super(category);
    }

    private static RepairPlan plan(CraftingInput input) {
        return RepairPlan.find(input.size(), i -> {
            var stack = input.getItem(i);
            if (stack.isEmpty()) return RepairPlan.EMPTY;
            if (FlintTools.isShard(stack)) return RepairPlan.SHARD;
            if (FlintTools.isTool(stack) && stack.isDamaged()) return stack.getDamageValue();
            return RepairPlan.INVALID;
        });
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return plan(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        var repair = plan(input);
        if (repair == null) return ItemStack.EMPTY;
        var output = input.getItem(repair.toolSlot()).copyWithCount(1);
        output.setDamageValue(repair.damage());
        return output;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return FlintTools.REPAIR.get();
    }
}
