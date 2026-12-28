package com.xnfu.crust_to_cosmos.compat.ie;

import blusunrize.immersiveengineering.common.crafting.GeneratedListRecipe;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Eagerly warms up Immersive Engineering {@link GeneratedListRecipe#getSubRecipes()} caches
 * on the server main thread before Netty encodes {@code clientbound/minecraft:update_recipes},
 * eliminating the lazy-initialization race condition during world join and /reload.
 */
public final class IeRecipeSyncFix {
    private IeRecipeSyncFix() {
    }

    public static void register(IEventBus forgeBus) {
        forgeBus.addListener(EventPriority.HIGHEST, IeRecipeSyncFix::onServerStarted);
        forgeBus.addListener(EventPriority.HIGHEST, IeRecipeSyncFix::onDatapackSync);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        warmUpGeneratedRecipes(event.getServer().getRecipeManager());
    }

    private static void onDatapackSync(OnDatapackSyncEvent event) {
        warmUpGeneratedRecipes(event.getPlayerList().getServer().getRecipeManager());
    }

    private static void warmUpGeneratedRecipes(RecipeManager recipeManager) {
        if (recipeManager == null) {
            return;
        }
        int warmed = 0;
        for (RecipeHolder<?> holder : recipeManager.getRecipes()) {
            if (holder.value() instanceof GeneratedListRecipe<?, ?> generated) {
                // IE populates arc_recycling_list asynchronously on a background thread; calling
                // getSubRecipes() synchronously at world join throws Objects.requireNonNull(null).
                if ("arc_recycling_list".equals(generated.getGeneratorID().getPath())) {
                    continue;
                }
                try {
                    generated.getSubRecipes();
                    warmed++;
                } catch (Throwable t) {
                    CrustToCosmosCompanion.LOGGER.warn(
                            "[CTC IE Fix] Failed to warm up GeneratedListRecipe {}: {} ({})",
                            holder.id(),
                            t.getClass().getSimpleName(),
                            t.getMessage()
                    );
                }
            }
        }
        if (warmed > 0) {
            CrustToCosmosCompanion.LOGGER.debug("[CTC IE Fix] Warmed up {} IE GeneratedListRecipe entries", warmed);
        }
    }
}
