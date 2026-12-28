package com.xnfu.crust_to_cosmos.compat.xaero;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client-side cache of discovered IG ore veins, IE virtual mineral veins, and IP fluid reservoirs
 * indexed by dimension and dynamic chunk footprint, plus multi-select category & filter state.
 */
public final class ClientVeinCache {
    private static final Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> BY_DIMENSION = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Map<Long, List<DiscoveredVein>>> CHUNK_FOOTPRINT_INDEX = new ConcurrentHashMap<>();
    private static final AtomicInteger VERSION = new AtomicInteger(1);

    private static volatile boolean initializedFromConfig = false;
    private static volatile boolean showOverlay = true;
    private static volatile boolean showIgOre = true;
    private static volatile boolean showIeMineral = true;
    private static volatile boolean showIpReservoir = true;
    private static volatile boolean showFootprint = true;
    private static volatile boolean hideDepleted = false;
    private static volatile String searchText = "";
    private static volatile String pinnedMineral = "";

    private static final Comparator<DiscoveredVein> STABLE_VEIN_ORDER = Comparator
            .comparingInt((DiscoveredVein v) -> v.key().category().ordinal())
            .thenComparing(v -> v.key().mineralId())
            .thenComparingInt(v -> v.key().centerChunkX())
            .thenComparingInt(v -> v.key().centerChunkZ());

    private ClientVeinCache() {
    }

    public static void ensureConfigDefaultsLoaded() {
        if (!initializedFromConfig) {
            synchronized (ClientVeinCache.class) {
                if (!initializedFromConfig) {
                    try {
                        showOverlay = CtcClientConfig.SHOW_ON_WORLD_MAP.get();
                        showIgOre = CtcClientConfig.SHOW_IG_ORE_VEINS.get();
                        showIeMineral = CtcClientConfig.SHOW_IE_VIRTUAL_VEINS.get();
                        showIpReservoir = CtcClientConfig.SHOW_IP_FLUID_RESERVOIRS.get();
                        showFootprint = CtcClientConfig.SHOW_CHUNK_FOOTPRINT.get();
                        hideDepleted = CtcClientConfig.HIDE_DEPLETED.get();
                    } catch (IllegalStateException ignored) {
                        return;
                    }
                    initializedFromConfig = true;
                }
            }
        }
    }

    public static int getVersion() {
        return VERSION.get();
    }

    public static synchronized void applyFullSync(List<DiscoveredVein> veins) {
        BY_DIMENSION.clear();
        CHUNK_FOOTPRINT_INDEX.clear();
        if (veins != null) {
            for (DiscoveredVein vein : veins) {
                if (vein == null || vein.key() == null) {
                    continue;
                }
                BY_DIMENSION
                        .computeIfAbsent(vein.key().dimension(), d -> new ConcurrentHashMap<>())
                        .put(vein.key(), vein);
            }
        }
        rebuildAllFootprintIndexes();
        bumpVersionAndRefresh(null);
    }

    public static synchronized void applyUpsert(List<DiscoveredVein> veins) {
        if (veins == null || veins.isEmpty()) {
            return;
        }
        ResourceLocation singleDim = null;
        boolean multiDim = false;
        for (DiscoveredVein vein : veins) {
            if (vein == null || vein.key() == null) {
                continue;
            }
            ResourceLocation dim = vein.key().dimension();
            if (singleDim == null) {
                singleDim = dim;
            } else if (!singleDim.equals(dim)) {
                multiDim = true;
            }
            BY_DIMENSION
                    .computeIfAbsent(dim, d -> new ConcurrentHashMap<>())
                    .put(vein.key(), vein);
        }
        if (multiDim) {
            rebuildAllFootprintIndexes();
            bumpVersionAndRefresh(null);
        } else if (singleDim != null) {
            rebuildFootprintIndex(singleDim);
            bumpVersionAndRefresh(singleDim);
        }
    }

    public static synchronized void applyRemove(VeinKey key) {
        if (key == null) {
            return;
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(key.dimension());
        if (dimMap != null && dimMap.remove(key) != null) {
            if (dimMap.isEmpty()) {
                BY_DIMENSION.remove(key.dimension());
            }
            rebuildFootprintIndex(key.dimension());
            bumpVersionAndRefresh(key.dimension());
        }
    }

    public static synchronized void applyClearDimension(ResourceLocation dimension) {
        if (dimension == null) {
            return;
        }
        BY_DIMENSION.remove(dimension);
        CHUNK_FOOTPRINT_INDEX.remove(dimension);
        bumpVersionAndRefresh(dimension);
    }

    public static synchronized void clearAll() {
        BY_DIMENSION.clear();
        CHUNK_FOOTPRINT_INDEX.clear();
        searchText = "";
        pinnedMineral = "";
        bumpVersionAndRefresh(null);
    }

    public static Collection<DiscoveredVein> getAllInDimension(ResourceLocation dimension) {
        if (dimension == null) {
            return Collections.emptyList();
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        return dimMap == null ? Collections.emptyList() : dimMap.values();
    }

    public static List<DiscoveredVein> getFilteredInDimension(ResourceLocation dimension) {
        ensureConfigDefaultsLoaded();
        if (dimension == null || !showOverlay) {
            return List.of();
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            return List.of();
        }
        List<DiscoveredVein> result = new ArrayList<>();
        for (DiscoveredVein vein : dimMap.values()) {
            if (matchesFilter(vein)) {
                result.add(vein);
            }
        }
        return result;
    }

    public static synchronized void reloadFromConfig() {
        try {
            showOverlay = CtcClientConfig.SHOW_ON_WORLD_MAP.get();
            showIgOre = CtcClientConfig.SHOW_IG_ORE_VEINS.get();
            showIeMineral = CtcClientConfig.SHOW_IE_VIRTUAL_VEINS.get();
            showIpReservoir = CtcClientConfig.SHOW_IP_FLUID_RESERVOIRS.get();
            showFootprint = CtcClientConfig.SHOW_CHUNK_FOOTPRINT.get();
            hideDepleted = CtcClientConfig.HIDE_DEPLETED.get();
            initializedFromConfig = true;
        } catch (IllegalStateException ignored) {
            return;
        }
        bumpVersionAndRefresh(null);
    }

    public static int getFilteredCountInDimension(ResourceLocation dimension) {
        ensureConfigDefaultsLoaded();
        if (dimension == null || !showOverlay) {
            return 0;
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (DiscoveredVein vein : dimMap.values()) {
            if (matchesFilter(vein)) {
                count++;
            }
        }
        return count;
    }

    public static int getTotalCountInDimension(ResourceLocation dimension) {
        if (dimension == null) {
            return 0;
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        return dimMap == null ? 0 : dimMap.size();
    }

    /**
     * Returns all visible (filter-matching) deposits whose footprint covers (chunkX, chunkZ),
     * sorted deterministically by (category, mineralId, centerChunkX, centerChunkZ).
     */
    public static List<DiscoveredVein> getVisibleFootprintVeins(ResourceLocation dimension, int chunkX, int chunkZ) {
        ensureConfigDefaultsLoaded();
        if (dimension == null || !showOverlay || !showFootprint) {
            return List.of();
        }
        Map<Long, List<DiscoveredVein>> index = CHUNK_FOOTPRINT_INDEX.get(dimension);
        if (index == null || index.isEmpty()) {
            return List.of();
        }
        List<DiscoveredVein> list = index.get(ChunkPos.asLong(chunkX, chunkZ));
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        if (!hasActiveFilters()) {
            return list;
        }
        List<DiscoveredVein> visible = null;
        for (DiscoveredVein vein : list) {
            if (!matchesFilter(vein)) {
                continue;
            }
            if (visible == null) {
                visible = new ArrayList<>(list.size());
            }
            visible.add(vein);
        }
        return visible == null ? List.of() : visible;
    }

    public static DiscoveredVein getPrimaryFootprintVein(ResourceLocation dimension, int chunkX, int chunkZ) {
        List<DiscoveredVein> visible = getVisibleFootprintVeins(dimension, chunkX, chunkZ);
        return visible.isEmpty() ? null : visible.get(0);
    }

    public static boolean regionHasAnyFootprint(ResourceLocation dimension, int regionX, int regionZ) {
        ensureConfigDefaultsLoaded();
        if (dimension == null || !showOverlay || !showFootprint) {
            return false;
        }
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            return false;
        }
        int minChunkX = (regionX << 5) - 4;
        int maxChunkX = (regionX << 5) + 35;
        int minChunkZ = (regionZ << 5) - 4;
        int maxChunkZ = (regionZ << 5) + 35;
        for (DiscoveredVein vein : dimMap.values()) {
            int cx = vein.key().centerChunkX();
            int cz = vein.key().centerChunkZ();
            if (cx >= minChunkX && cx <= maxChunkX && cz >= minChunkZ && cz <= maxChunkZ && matchesFilter(vein)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isCategoryEnabled(VeinCategory category) {
        ensureConfigDefaultsLoaded();
        if (category == null) {
            return showIgOre;
        }
        return switch (category) {
            case IG_ORE -> showIgOre;
            case IE_MINERAL -> showIeMineral;
            case IP_RESERVOIR -> showIpReservoir;
        };
    }

    public static void setCategoryEnabled(VeinCategory category, boolean enabled) {
        ensureConfigDefaultsLoaded();
        if (category == null) {
            return;
        }
        boolean changed = switch (category) {
            case IG_ORE -> {
                boolean c = showIgOre != enabled;
                showIgOre = enabled;
                yield c;
            }
            case IE_MINERAL -> {
                boolean c = showIeMineral != enabled;
                showIeMineral = enabled;
                yield c;
            }
            case IP_RESERVOIR -> {
                boolean c = showIpReservoir != enabled;
                showIpReservoir = enabled;
                yield c;
            }
        };
        if (enabled && !showOverlay) {
            showOverlay = true;
            changed = true;
        }
        if (changed) {
            bumpVersionAndRefresh(null);
        }
    }

    public static void toggleCategory(VeinCategory category) {
        ensureConfigDefaultsLoaded();
        if (!showOverlay) {
            setCategoryEnabled(category, true);
            return;
        }
        setCategoryEnabled(category, !isCategoryEnabled(category));
    }

    public static boolean isAllCategoriesEnabled() {
        ensureConfigDefaultsLoaded();
        return showOverlay && showIgOre && showIeMineral && showIpReservoir;
    }

    public static boolean isAnyCategoryEnabled() {
        ensureConfigDefaultsLoaded();
        return showOverlay && (showIgOre || showIeMineral || showIpReservoir);
    }

    public static void toggleAllCategories() {
        ensureConfigDefaultsLoaded();
        if (isAllCategoriesEnabled()) {
            showOverlay = false;
        } else {
            showOverlay = true;
            showIgOre = true;
            showIeMineral = true;
            showIpReservoir = true;
        }
        bumpVersionAndRefresh(null);
    }

    public static boolean matchesFilter(DiscoveredVein vein) {
        if (vein == null || vein.key() == null) {
            return false;
        }
        if (!isCategoryEnabled(vein.key().category())) {
            return false;
        }
        if (hideDepleted && vein.depleted()) {
            return false;
        }
        String pinned = pinnedMineral;
        if (pinned != null && !pinned.isEmpty() && !vein.key().mineralId().equals(pinned)) {
            return false;
        }
        String query = searchText;
        if (query != null && !query.isBlank()) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            if (vein.key().mineralId().toLowerCase(Locale.ROOT).contains(q)) {
                return true;
            }
            if (vein.primaryMineral().toLowerCase(Locale.ROOT).contains(q)) {
                return true;
            }
            if (matchesCategoryKeyword(vein.key().category(), q)) {
                return true;
            }
            String displayName = VeinDisplayHelper.getDisplayName(vein).getString().toLowerCase(Locale.ROOT);
            if (displayName.contains(q)) {
                return true;
            }
            String primaryName = VeinDisplayHelper.getPrimaryName(vein).getString().toLowerCase(Locale.ROOT);
            if (!primaryName.isEmpty() && primaryName.contains(q)) {
                return true;
            }
            for (String assoc : vein.associates()) {
                if (assoc.toLowerCase(Locale.ROOT).contains(q)) {
                    return true;
                }
                String assocName = VeinDisplayHelper.getAssociateName(vein.key().category(), assoc)
                        .getString().toLowerCase(Locale.ROOT);
                if (assocName.contains(q)) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    private static boolean matchesCategoryKeyword(VeinCategory category, String q) {
        return switch (category) {
            case IG_ORE -> q.equals("ig") || q.contains("实体");
            case IE_MINERAL -> q.equals("ie") || q.contains("虚拟");
            case IP_RESERVOIR -> q.equals("ip") || q.contains("流体") || q.contains("储层") || q.contains("油");
        };
    }

    public static boolean isShowOverlay() {
        ensureConfigDefaultsLoaded();
        return showOverlay;
    }

    public static void setShowOverlay(boolean value) {
        ensureConfigDefaultsLoaded();
        if (showOverlay != value) {
            showOverlay = value;
            bumpVersionAndRefresh(null);
        }
    }

    public static boolean toggleOverlay() {
        ensureConfigDefaultsLoaded();
        showOverlay = !showOverlay;
        bumpVersionAndRefresh(null);
        return showOverlay;
    }

    public static boolean isShowFootprint() {
        ensureConfigDefaultsLoaded();
        return showFootprint;
    }

    public static void setShowFootprint(boolean value) {
        ensureConfigDefaultsLoaded();
        if (showFootprint != value) {
            showFootprint = value;
            bumpVersionAndRefresh(null);
        }
    }

    public static boolean isHideDepleted() {
        ensureConfigDefaultsLoaded();
        return hideDepleted;
    }

    public static void setHideDepleted(boolean value) {
        ensureConfigDefaultsLoaded();
        if (hideDepleted != value) {
            hideDepleted = value;
            bumpVersionAndRefresh(null);
        }
    }

    public static String getSearchText() {
        return searchText;
    }

    public static void setSearchText(String text) {
        String normalized = text == null ? "" : text;
        if (!normalized.equals(searchText)) {
            searchText = normalized;
            bumpVersionAndRefresh(null);
        }
    }

    public static String getPinnedMineral() {
        return pinnedMineral;
    }

    public static void togglePinnedMineral(String mineralId) {
        String normalized = VeinKey.normalizeMineralId(mineralId);
        if (normalized.equals(pinnedMineral)) {
            pinnedMineral = "";
        } else {
            pinnedMineral = normalized;
        }
        bumpVersionAndRefresh(null);
    }

    public static boolean hasActiveFilters() {
        return (searchText != null && !searchText.isBlank())
                || (pinnedMineral != null && !pinnedMineral.isEmpty())
                || hideDepleted
                || !isAllCategoriesEnabled();
    }

    public static void clearFilters() {
        searchText = "";
        pinnedMineral = "";
        hideDepleted = false;
        showOverlay = true;
        showIgOre = true;
        showIeMineral = true;
        showIpReservoir = true;
        bumpVersionAndRefresh(null);
    }

    private static void rebuildAllFootprintIndexes() {
        CHUNK_FOOTPRINT_INDEX.clear();
        for (ResourceLocation dim : BY_DIMENSION.keySet()) {
            rebuildFootprintIndex(dim);
        }
    }

    private static void rebuildFootprintIndex(ResourceLocation dimension) {
        Map<VeinKey, DiscoveredVein> dimMap = BY_DIMENSION.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            CHUNK_FOOTPRINT_INDEX.remove(dimension);
            return;
        }
        Map<Long, List<DiscoveredVein>> index = new HashMap<>();
        for (DiscoveredVein vein : dimMap.values()) {
            int cx = vein.key().centerChunkX();
            int cz = vein.key().centerChunkZ();
            int r = Math.max(1, Math.min(4, vein.footprintRadius()));
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    long chunkKey = ChunkPos.asLong(cx + dx, cz + dz);
                    index.computeIfAbsent(chunkKey, k -> new ArrayList<>(2)).add(vein);
                }
            }
        }
        Map<Long, List<DiscoveredVein>> sorted = new HashMap<>(index.size() * 2);
        for (Map.Entry<Long, List<DiscoveredVein>> e : index.entrySet()) {
            List<DiscoveredVein> bucket = e.getValue();
            if (bucket.size() > 1) {
                bucket.sort(STABLE_VEIN_ORDER);
            }
            sorted.put(e.getKey(), List.copyOf(bucket));
        }
        CHUNK_FOOTPRINT_INDEX.put(dimension, sorted);
    }

    private static void bumpVersionAndRefresh(ResourceLocation dimension) {
        VERSION.incrementAndGet();
        XaeroCompat.refreshHighlights(dimension);
    }
}
