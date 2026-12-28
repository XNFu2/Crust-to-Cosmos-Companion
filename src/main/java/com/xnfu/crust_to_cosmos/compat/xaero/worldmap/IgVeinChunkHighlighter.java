package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import xaero.map.highlight.ChunkHighlighter;

import java.util.List;

/**
 * World Map ChunkHighlighter rendering translucent chunk footprints for IG ore veins,
 * IE virtual mineral veins, and IP fluid reservoirs. Uses ThreadLocal color buffers
 * and deterministic vein-key-set edge borders.
 */
public final class IgVeinChunkHighlighter extends ChunkHighlighter {
    private static final ThreadLocal<int[]> COLOR_BUFFER = ThreadLocal.withInitial(() -> new int[5]);

    public IgVeinChunkHighlighter() {
        super(true);
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dimension, int regionX, int regionZ) {
        if (dimension == null || !isActive()) {
            return 0;
        }
        if (!ClientVeinCache.regionHasAnyFootprint(dimension.location(), regionX, regionZ)) {
            return 0;
        }
        int alphaBits = (int) Math.round(CtcClientConfig.FOOTPRINT_ALPHA.get() * 100.0D);
        int hash = 17;
        hash = 31 * hash + ClientVeinCache.getVersion();
        hash = 31 * hash + alphaBits;
        hash = 31 * hash + regionX;
        hash = 31 * hash + regionZ;
        return hash == 0 ? 1 : hash;
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dimension, int regionX, int regionZ) {
        return dimension != null
                && isActive()
                && ClientVeinCache.regionHasAnyFootprint(dimension.location(), regionX, regionZ);
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return dimension != null
                && isActive()
                && !ClientVeinCache.getVisibleFootprintVeins(dimension.location(), chunkX, chunkZ).isEmpty();
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        if (dimension == null || !isActive()) {
            return null;
        }
        ResourceLocation dimLoc = dimension.location();
        List<DiscoveredVein> centerVeins = ClientVeinCache.getVisibleFootprintVeins(dimLoc, chunkX, chunkZ);
        if (centerVeins.isEmpty()) {
            return null;
        }

        double sumR = 0.0D;
        double sumG = 0.0D;
        double sumB = 0.0D;
        double sumWeight = 0.0D;
        boolean anyActive = false;
        for (DiscoveredVein vein : centerVeins) {
            int lifted = liftDarkColor(VeinDisplayHelper.getCachedThemeColor(vein));
            double weight;
            if (vein.depleted()) {
                lifted = blendRgb(lifted, 0x9A9A9A, 0.50D);
                weight = 0.45D;
            } else {
                anyActive = true;
                weight = 1.0D;
            }
            sumR += ((lifted >> 16) & 0xFF) * weight;
            sumG += ((lifted >> 8) & 0xFF) * weight;
            sumB += (lifted & 0xFF) * weight;
            sumWeight += weight;
        }
        int rgb = packRgb(
                (int) Math.round(sumR / sumWeight),
                (int) Math.round(sumG / sumWeight),
                (int) Math.round(sumB / sumWeight)
        );

        double alphaCfg = CtcClientConfig.FOOTPRINT_ALPHA.get();
        double effectiveAlpha = anyActive ? alphaCfg : alphaCfg * 0.55D;
        int fillAlpha = clampAlpha((int) Math.round(effectiveAlpha * 255.0D));
        int edgeAlpha = clampAlpha((int) Math.round(Math.min(0.92D, effectiveAlpha + 0.34D) * 255.0D));

        int fillColor = packRgba(rgb, fillAlpha);
        int edgeColor = packRgba(rgb, edgeAlpha);

        List<DiscoveredVein> north = ClientVeinCache.getVisibleFootprintVeins(dimLoc, chunkX, chunkZ - 1);
        List<DiscoveredVein> east = ClientVeinCache.getVisibleFootprintVeins(dimLoc, chunkX + 1, chunkZ);
        List<DiscoveredVein> south = ClientVeinCache.getVisibleFootprintVeins(dimLoc, chunkX, chunkZ + 1);
        List<DiscoveredVein> west = ClientVeinCache.getVisibleFootprintVeins(dimLoc, chunkX - 1, chunkZ);

        int[] buf = COLOR_BUFFER.get();
        buf[0] = fillColor;
        buf[1] = sameVeinKeySet(centerVeins, north) ? fillColor : edgeColor;
        buf[2] = sameVeinKeySet(centerVeins, east) ? fillColor : edgeColor;
        buf[3] = sameVeinKeySet(centerVeins, south) ? fillColor : edgeColor;
        buf[4] = sameVeinKeySet(centerVeins, west) ? fillColor : edgeColor;
        return buf;
    }

    @Override
    public Component getChunkHighlightSubtleTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        if (dimension == null || !isActive()) {
            return null;
        }
        List<DiscoveredVein> veins = ClientVeinCache.getVisibleFootprintVeins(dimension.location(), chunkX, chunkZ);
        if (veins.isEmpty()) {
            return null;
        }
        boolean anyActive = false;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < veins.size(); i++) {
            DiscoveredVein vein = veins.get(i);
            if (!vein.depleted()) {
                anyActive = true;
            }
            if (i > 0) {
                sb.append(" / ");
            }
            if (vein.key().category() != VeinCategory.IG_ORE) {
                sb.append('[').append(Component.translatable(vein.key().category().getShortTranslationKey()).getString()).append("] ");
            }
            String name = VeinDisplayHelper.getDisplayName(vein).getString();
            String grade = Component.translatable(vein.grade().getTranslationKey()).getString();
            sb.append(name).append(" (").append(grade).append(')');
        }
        return Component.translatable("veinmap.crust_to_cosmos.footprint.tooltip_list", sb.toString())
                .withStyle(anyActive ? ChatFormatting.GOLD : ChatFormatting.GRAY);
    }

    @Override
    public Component getChunkHighlightBluntTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return getChunkHighlightSubtleTooltip(dimension, chunkX, chunkZ);
    }

    @Override
    public void addMinimapBlockHighlightTooltips(
            List<Component> list,
            ResourceKey<Level> dimension,
            int blockX,
            int blockZ,
            int width
    ) {
        Component tip = getChunkHighlightSubtleTooltip(dimension, blockX >> 4, blockZ >> 4);
        if (tip != null) {
            list.add(tip);
        }
    }

    private static boolean isActive() {
        return CtcClientConfig.SHOW_ON_WORLD_MAP.get()
                && ClientVeinCache.isShowOverlay()
                && ClientVeinCache.isShowFootprint();
    }

    private static boolean sameVeinKeySet(List<DiscoveredVein> a, List<DiscoveredVein> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).key().equals(b.get(i).key())) {
                return false;
            }
        }
        return true;
    }

    private static int liftDarkColor(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        if (max < 110) {
            if (max == 0) {
                return 0x6E7887;
            }
            double scale = 110.0D / max;
            r = Math.min(255, (int) Math.round(r * scale));
            g = Math.min(255, (int) Math.round(g * scale));
            b = Math.min(255, (int) Math.round(b * scale));
        }
        return packRgb(r, g, b);
    }

    private static int blendRgb(int rgbA, int rgbB, double t) {
        int ra = (rgbA >> 16) & 0xFF, ga = (rgbA >> 8) & 0xFF, ba = rgbA & 0xFF;
        int rb = (rgbB >> 16) & 0xFF, gb = (rgbB >> 8) & 0xFF, bb = rgbB & 0xFF;
        return packRgb(
                (int) Math.round(ra + (rb - ra) * t),
                (int) Math.round(ga + (gb - ga) * t),
                (int) Math.round(ba + (bb - ba) * t)
        );
    }

    private static int packRgb(int r, int g, int b) {
        return ((Math.max(0, Math.min(255, r))) << 16)
                | ((Math.max(0, Math.min(255, g))) << 8)
                | Math.max(0, Math.min(255, b));
    }

    private static int clampAlpha(int alpha) {
        return Math.max(8, Math.min(240, alpha));
    }

    private static int packRgba(int rgb, int alpha) {
        return ((rgb & 0xFFFFFF) << 8) | (alpha & 0xFF);
    }
}
