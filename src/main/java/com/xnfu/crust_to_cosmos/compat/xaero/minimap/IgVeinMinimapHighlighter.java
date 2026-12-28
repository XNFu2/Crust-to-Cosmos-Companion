package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import xaero.common.minimap.highlight.ChunkHighlighter;
import xaero.hud.minimap.info.render.compile.InfoDisplayCompiler;

import java.util.List;

/**
 * Minimap ChunkHighlighter displaying the optional 3x3 chunk footprint of discovered IG veins.
 * Uses ThreadLocal color buffers to prevent concurrent thread races and mixes overlapping vein footprints deterministically.
 */
public final class IgVeinMinimapHighlighter extends ChunkHighlighter {
    private static final ThreadLocal<int[]> COLOR_BUFFER = ThreadLocal.withInitial(() -> new int[5]);

    public IgVeinMinimapHighlighter() {
        super(true);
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
    public void addChunkHighlightTooltips(
            InfoDisplayCompiler compiler,
            ResourceKey<Level> dimension,
            int chunkX,
            int chunkZ,
            int width
    ) {
        // Keep minimap info HUD uncluttered; details are shown on the World Map tooltip
    }

    private static boolean isActive() {
        return XaeroMinimapOptions.isMinimapVeinFootprintEnabled()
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
