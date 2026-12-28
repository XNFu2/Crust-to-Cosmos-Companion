package com.xnfu.crust_to_cosmos.compat.ip;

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
 * Mod-loading guard and entry facade for Immersive Petroleum underground fluid reservoir inspection.
 * Safe to reference from both server and client even when IP is not installed.
 */
public final class IpCompat {
    public static final String MOD_ID = "immersivepetroleum";

    private IpCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public static List<InspectedDeposit> scanReservoirs(ServerLevel level, ChunkPos centerChunk, int chunkRadius) {
        if (!isLoaded() || level == null || centerChunk == null) {
            return List.of();
        }
        return IpReservoirInspector.scanReservoirs(level, centerChunk, chunkRadius);
    }

    public static boolean isSurveyResultItem(ItemStack stack) {
        if (!isLoaded() || stack == null || stack.isEmpty()) {
            return false;
        }
        return IpReservoirInspector.isSurveyResultItem(stack);
    }

    public static List<InspectedDeposit> extractSurveyResultReservoirs(ServerLevel level, ItemStack stack) {
        if (!isLoaded() || level == null || stack == null || stack.isEmpty()) {
            return List.of();
        }
        return IpReservoirInspector.extractSurveyResultReservoirs(level, stack);
    }

    public static Component getDisplayName(String reservoirId, String fluidId) {
        if (!isLoaded()) {
            return Component.literal(IgCompat.formatFallbackName(stripNamespace(fluidId.isEmpty() ? reservoirId : fluidId)));
        }
        return IpReservoirInspector.getDisplayName(reservoirId, fluidId);
    }

    public static Component getFluidDisplayName(String fluidId) {
        return IpReservoirInspector.getFluidDisplayName(fluidId);
    }

    public static ItemStack getCachedIcon(String fluidId) {
        if (!isLoaded()) {
            return new ItemStack(Items.BUCKET);
        }
        return IpReservoirInspector.getCachedIcon(fluidId);
    }

    public static int getCachedThemeColor(String fluidId) {
        return IpReservoirInspector.getCachedThemeColor(fluidId);
    }

    private static String stripNamespace(String id) {
        if (id == null) {
            return "";
        }
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
