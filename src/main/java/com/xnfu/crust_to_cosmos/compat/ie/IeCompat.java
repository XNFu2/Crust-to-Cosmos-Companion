package com.xnfu.crust_to_cosmos.compat.ie;

import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.feature.veinmap.InspectedDeposit;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;

import java.util.List;

/**
 * Mod-loading guard and entry facade for Immersive Engineering virtual mineral vein inspection.
 * Safe to reference from both server and client even when IE is not installed.
 */
public final class IeCompat {
    public static final String MOD_ID = "immersiveengineering";

    private IeCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static List<InspectedDeposit> scanVirtualVeins(ServerLevel level, ChunkPos centerChunk, int chunkRadius) {
        if (!isLoaded() || level == null || centerChunk == null) {
            return List.of();
        }
        return IeVeinInspector.scanVirtualVeins(level, centerChunk, chunkRadius);
    }

    public static boolean isCoreSampleItem(ItemStack stack) {
        if (!isLoaded() || stack == null || stack.isEmpty()) {
            return false;
        }
        return IeVeinInspector.isCoreSampleItem(stack);
    }

    public static List<InspectedDeposit> extractCoreSampleVeins(ServerLevel level, ItemStack stack) {
        if (!isLoaded() || level == null || stack == null || stack.isEmpty()) {
            return List.of();
        }
        return IeVeinInspector.extractCoreSampleVeins(level, stack);
    }

    public static List<InspectedDeposit> extractSampleDrillVeins(ServerLevel level, BlockPos pos) {
        if (!isLoaded() || level == null || pos == null) {
            return List.of();
        }
        return IeVeinInspector.extractSampleDrillVeins(level, pos);
    }

    public static Component getDisplayName(String mineralId) {
        if (!isLoaded()) {
            return Component.literal(IgCompat.formatFallbackName(stripNamespace(mineralId)));
        }
        return IeVeinInspector.getDisplayName(mineralId);
    }

    public static ItemStack getCachedIcon(String mineralId, String primaryProduct) {
        if (!isLoaded()) {
            return new ItemStack(Items.IRON_PICKAXE);
        }
        return IeVeinInspector.getCachedIcon(mineralId, primaryProduct);
    }

    public static int getCachedThemeColor(String mineralId) {
        return IeVeinInspector.getCachedThemeColor(mineralId);
    }

    private static String stripNamespace(String id) {
        if (id == null) {
            return "";
        }
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
