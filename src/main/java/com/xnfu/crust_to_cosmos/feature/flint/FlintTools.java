package com.xnfu.crust_to_cosmos.feature.flint;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Supplier;

public final class FlintTools {
    private static final Supplier<Item> SHARD = ModRegistry.ITEMS.register(
            "flint_shard", () -> new FlintShardItem(new Item.Properties()));
    private static final Tier FLINT = new SimpleTier(BlockTags.INCORRECT_FOR_STONE_TOOL,
            FlintDurability.MAX_DURABILITY, 3.5f, 1, 5, () -> Ingredient.of(SHARD.get()));
    private static final List<Supplier<? extends Item>> TOOLS = List.of(
            ModRegistry.ITEMS.register("flint_sword", () -> new FlintSwordItem(FLINT,
                    new Item.Properties().attributes(SwordItem.createAttributes(FLINT, 3, -2.4f)))),
            ModRegistry.ITEMS.register("flint_axe", () -> new FlintAxeItem(FLINT, properties(7, -3.2f))),
            ModRegistry.ITEMS.register("flint_pickaxe", () -> new FlintPickaxeItem(FLINT, properties(1, -2.8f))),
            ModRegistry.ITEMS.register("flint_shovel", () -> new FlintShovelItem(FLINT, properties(1.5f, -3))),
            ModRegistry.ITEMS.register("flint_hoe", () -> new FlintHoeItem(FLINT, properties(-1, -2))));
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, CrustToCosmosCompanion.MODID);
    static final Supplier<SimpleCraftingRecipeSerializer<FlintRepair>> REPAIR =
            SERIALIZERS.register("flint_repair", () -> new SimpleCraftingRecipeSerializer<>(FlintRepair::new));

    private FlintTools() {}

    private static Item.Properties properties(float damage, float speed) {
        return new Item.Properties().attributes(DiggerItem.createAttributes(FLINT, damage, speed));
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        SERIALIZERS.register(modBus);
        gameBus.addListener(FlintTools::onDrops);
        FlintToolEvents.register(gameBus);
    }

    public static void addToTab(CreativeModeTab.Output output) {
        output.accept(SHARD.get());
        TOOLS.forEach(tool -> output.accept(tool.get()));
    }

    public static boolean isTool(ItemStack stack) {
        return TOOLS.stream().anyMatch(tool -> stack.is(tool.get()));
    }

    static boolean isShard(ItemStack stack) {
        return stack.is(SHARD.get());
    }

    private static void onDrops(BlockDropsEvent event) {
        if (!event.getState().is(Blocks.GRAVEL)
                || !(event.getBreaker() instanceof ServerPlayer player)
                || player instanceof FakePlayer
                || player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || !event.getLevel().getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) return;

        // One roll per harvest after vanilla loot, independent of loot stack count and enchantments.
        if (event.getLevel().getRandom().nextInt(4) == 0) {
            var pos = event.getPos().getCenter();
            event.getDrops().add(new ItemEntity(event.getLevel(), pos.x, pos.y, pos.z, new ItemStack(SHARD.get(), 2)));
        }
    }
}
