package com.xnfu.crust_to_cosmos.compat.veinmap;

import com.xnfu.crust_to_cosmos.compat.ie.IeCompat;
import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.compat.ip.IpCompat;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Unified display facade dispatching IG physical ore veins, IE virtual mineral veins,
 * and IP underground fluid reservoirs to their respective mod-compat helpers.
 */
public final class VeinDisplayHelper {
    private VeinDisplayHelper() {
    }

    public static Component getDisplayName(DiscoveredVein vein) {
        if (vein == null || vein.key() == null) {
            return Component.literal("Unknown");
        }
        return getDisplayName(vein.key().category(), vein.key().mineralId(), vein.primaryMineral());
    }

    public static Component getDisplayName(VeinCategory category, String mineralId, String primaryProduct) {
        return switch (category) {
            case IE_MINERAL -> IeCompat.getDisplayName(mineralId);
            case IP_RESERVOIR -> IpCompat.getDisplayName(mineralId, primaryProduct);
            case IG_ORE -> IgCompat.getMineralDisplayName(mineralId);
        };
    }

    public static ItemStack getCachedIcon(DiscoveredVein vein) {
        if (vein == null || vein.key() == null) {
            return new ItemStack(Items.RAW_IRON);
        }
        return getCachedIcon(vein.key().category(), vein.key().mineralId(), vein.primaryMineral());
    }

    public static ItemStack getCachedIcon(VeinCategory category, String mineralId, String primaryProduct) {
        return switch (category) {
            case IE_MINERAL -> IeCompat.getCachedIcon(mineralId, primaryProduct);
            case IP_RESERVOIR -> IpCompat.getCachedIcon(primaryProduct);
            case IG_ORE -> IgCompat.getCachedIcon(mineralId);
        };
    }

    public static int getCachedThemeColor(DiscoveredVein vein) {
        if (vein == null || vein.key() == null) {
            return 0x9E9E9E;
        }
        return getCachedThemeColor(vein.key().category(), vein.key().mineralId(), vein.primaryMineral());
    }

    public static int getCachedThemeColor(VeinCategory category, String mineralId, String primaryProduct) {
        return switch (category) {
            case IE_MINERAL -> IeCompat.getCachedThemeColor(mineralId);
            case IP_RESERVOIR -> IpCompat.getCachedThemeColor(primaryProduct);
            case IG_ORE -> IgCompat.getCachedThemeColor(mineralId);
        };
    }

    public static Component getPrimaryName(DiscoveredVein vein) {
        if (vein == null || vein.primaryMineral().isEmpty()) {
            return Component.empty();
        }
        return switch (vein.key().category()) {
            case IE_MINERAL -> getItemOrFallbackName(vein.primaryMineral());
            case IP_RESERVOIR -> IpCompat.getFluidDisplayName(vein.primaryMineral());
            case IG_ORE -> IgCompat.getMineralDisplayName(vein.primaryMineral());
        };
    }

    public static Component getAssociateName(VeinCategory category, String id) {
        if (id == null || id.isEmpty()) {
            return Component.empty();
        }
        return switch (category) {
            case IE_MINERAL -> getItemOrFallbackName(id);
            case IP_RESERVOIR -> IpCompat.getFluidDisplayName(id);
            case IG_ORE -> IgCompat.getMineralDisplayName(id);
        };
    }

    public static String formatAmountCompact(long amount) {
        if (amount >= 1_000_000L) {
            return String.format("%.2fM", amount / 1_000_000.0D);
        }
        if (amount >= 1_000L) {
            return String.format("%.1fK", amount / 1_000.0D);
        }
        return Long.toString(amount);
    }

    public static int getCategoryAccentColor(VeinCategory category) {
        return switch (category) {
            case IE_MINERAL -> 0xFFFFB300;
            case IP_RESERVOIR -> 0xFF29B6F6;
            case IG_ORE -> 0xFF66BB6A;
        };
    }

    private static Component getItemOrFallbackName(String itemId) {
        ResourceLocation rl = ResourceLocation.tryParse(itemId);
        if (rl != null && BuiltInRegistries.ITEM.containsKey(rl)) {
            Item item = BuiltInRegistries.ITEM.get(rl);
            if (item != Items.AIR) {
                return item.getDescription();
            }
        }
        return Component.literal(IgCompat.formatFallbackName(rl != null ? rl.getPath() : itemId));
    }
}
