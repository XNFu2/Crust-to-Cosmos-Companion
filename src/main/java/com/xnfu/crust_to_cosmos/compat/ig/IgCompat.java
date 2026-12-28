package com.xnfu.crust_to_cosmos.compat.ig;

import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Mod-loading guard and entry facade for Immersive Geology compatibility.
 * Safe to reference from both server and client even when Immersive Geology is not installed.
 */
public final class IgCompat {
    public static final String MOD_ID = "immersivegeology";

    private IgCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    public record InspectedVein(
            String mineralId,
            int centerChunkX,
            int centerChunkZ,
            BlockPos centerPos,
            String primaryProduct,
            List<String> associates,
            VeinGrade grade,
            int oreCount
    ) {
    }

    public static Optional<String> extractMineralId(BlockState state) {
        if (!isLoaded() || state == null) {
            return Optional.empty();
        }
        return IgVeinInspector.extractMineralId(state);
    }

    public static Optional<InspectedVein> inspectAround(ServerLevel level, BlockPos originPos, String mineralId) {
        return inspectAround(level, originPos, mineralId, false);
    }

    public static Optional<InspectedVein> inspectAround(
            ServerLevel level,
            BlockPos originPos,
            String mineralId,
            boolean allowZeroFallback
    ) {
        if (!isLoaded() || level == null || originPos == null || mineralId == null || mineralId.isEmpty()) {
            return Optional.empty();
        }
        return IgVeinInspector.inspectAround(level, originPos, mineralId, allowZeroFallback);
    }

    public static List<InspectedVein> inspectChunkForAllMinerals(ServerLevel level, ChunkPos chunkPos) {
        if (!isLoaded() || level == null || chunkPos == null) {
            return List.of();
        }
        return IgVeinInspector.inspectChunkForAllMinerals(level, chunkPos);
    }

    public static void scanDepositsAsync(
            ServerLevel level,
            ChunkPos center,
            int radius,
            Consumer<List<InspectedVein>> mainThreadCallback
    ) {
        if (!isLoaded() || level == null || center == null || mainThreadCallback == null) {
            if (mainThreadCallback != null) {
                mainThreadCallback.accept(List.of());
            }
            return;
        }
        IgVeinInspector.scanDepositsAsync(level, center, radius, mainThreadCallback);
    }

    public static boolean isMineralTestingItem(ItemStack stack) {
        if (!isLoaded() || stack == null || stack.isEmpty()) {
            return false;
        }
        return IgProspectorHooks.isMineralTestingItem(stack);
    }

    public static List<InspectedVein> extractMetalDetectorVeins(ServerLevel level, BlockPos detectorPos) {
        if (!isLoaded() || level == null || detectorPos == null) {
            return List.of();
        }
        return IgProspectorHooks.extractMetalDetectorVeins(level, detectorPos);
    }

    public static ItemStack getCachedIcon(String mineralId) {
        if (!isLoaded()) {
            return new ItemStack(Items.RAW_IRON);
        }
        return IgVeinInspector.getCachedIcon(mineralId);
    }

    public static int getCachedThemeColor(String mineralId) {
        if (!isLoaded()) {
            return fallbackColor(mineralId);
        }
        return IgVeinInspector.getCachedThemeColor(mineralId);
    }

    public static Component getMineralDisplayName(String mineralId) {
        if (!isLoaded()) {
            return Component.literal(formatFallbackName(mineralId));
        }
        return IgVeinInspector.getMineralDisplayName(mineralId);
    }

    public static String formatFallbackName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Unknown";
        }
        String[] parts = raw.toLowerCase(Locale.ROOT).split("[_\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.isEmpty() ? raw : sb.toString();
    }

    public static int fallbackColor(String mineralId) {
        int hash = mineralId == null ? 0 : mineralId.hashCode();
        int r = 100 + Math.abs((hash >> 16) & 0x7F);
        int g = 100 + Math.abs((hash >> 8) & 0x7F);
        int b = 100 + Math.abs(hash & 0x7F);
        return (r << 16) | (g << 8) | b;
    }
}
