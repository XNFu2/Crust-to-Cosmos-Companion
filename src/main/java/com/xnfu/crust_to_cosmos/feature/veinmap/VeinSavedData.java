package com.xnfu.crust_to_cosmos.feature.veinmap;

import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent server-side storage for discovered Immersive Geology veins,
 * attached to Overworld's DimensionDataStorage.
 * Hierarchy: Owner UUID (FTB Team UUID or Player UUID) -> Dimension -> Map<VeinKey, DiscoveredVein>.
 */
public final class VeinSavedData extends SavedData {
    private static final String DATA_NAME = "ctc_ig_veins";

    private final Map<UUID, Map<ResourceLocation, Map<VeinKey, DiscoveredVein>>> storage = new HashMap<>();

    public static VeinSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(VeinSavedData::new, VeinSavedData::load),
                DATA_NAME
        );
    }

    public synchronized List<DiscoveredVein> getAllForOwner(UUID ownerId) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null || byDim.isEmpty()) {
            return List.of();
        }
        List<DiscoveredVein> result = new ArrayList<>();
        for (Map<VeinKey, DiscoveredVein> dimMap : byDim.values()) {
            result.addAll(dimMap.values());
        }
        return result;
    }

    public synchronized List<DiscoveredVein> getForOwnerAndDimension(UUID ownerId, ResourceLocation dimension) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return List.of();
        }
        Map<VeinKey, DiscoveredVein> dimMap = byDim.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(dimMap.values());
    }

    public synchronized Optional<DiscoveredVein> getVein(UUID ownerId, VeinKey key) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return Optional.empty();
        }
        Map<VeinKey, DiscoveredVein> dimMap = byDim.get(key.dimension());
        if (dimMap == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(dimMap.get(key));
    }

    /**
     * Finds an existing vein of the same category & mineral within Chebyshev chunk distance <= maxChunkDelta.
     */
    public synchronized Optional<DiscoveredVein> findNearbySameMineral(
            UUID ownerId,
            ResourceLocation dimension,
            int chunkX,
            int chunkZ,
            VeinCategory category,
            String mineralId,
            int maxChunkDelta
    ) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return Optional.empty();
        }
        Map<VeinKey, DiscoveredVein> dimMap = byDim.get(dimension);
        if (dimMap == null || dimMap.isEmpty()) {
            return Optional.empty();
        }
        VeinCategory targetCategory = category == null ? VeinCategory.IG_ORE : category;
        String normalized = VeinKey.normalizeMineralId(mineralId);
        if (maxChunkDelta < 0) {
            return Optional.empty();
        }
        // Repeated probes of a known center need no scan. Preserve insertion-order
        // tie breaking for all non-exact matches.
        DiscoveredVein exact = dimMap.get(new VeinKey(dimension, chunkX, chunkZ, targetCategory, normalized));
        if (exact != null || maxChunkDelta == 0) {
            return Optional.ofNullable(exact);
        }
        DiscoveredVein closest = null;
        int bestDistSq = Integer.MAX_VALUE;
        for (DiscoveredVein vein : dimMap.values()) {
            if (vein.key().category() != targetCategory || !vein.key().mineralId().equals(normalized)) {
                continue;
            }
            int dx = vein.key().centerChunkX() - chunkX;
            int dz = vein.key().centerChunkZ() - chunkZ;
            if (Math.abs(dx) <= maxChunkDelta && Math.abs(dz) <= maxChunkDelta) {
                int distSq = dx * dx + dz * dz;
                if (distSq < bestDistSq) {
                    bestDistSq = distSq;
                    closest = vein;
                }
            }
        }
        return Optional.ofNullable(closest);
    }

    public record UpsertResult(Optional<DiscoveredVein> stored, Optional<VeinKey> evictedKey) {
    }

    /**
     * Inserts or updates a vein, enforcing the configured per-dimension cap.
     * Returns the stored vein and any evicted depleted VeinKey so callers can broadcast removal.
     */
    public synchronized UpsertResult upsert(UUID ownerId, DiscoveredVein vein) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim =
                storage.computeIfAbsent(ownerId, id -> new HashMap<>());
        Map<VeinKey, DiscoveredVein> dimMap =
                byDim.computeIfAbsent(vein.key().dimension(), dim -> new LinkedHashMap<>());

        Optional<VeinKey> evicted = Optional.empty();
        int maxPerDim = CtcServerConfig.MAX_VEINS_PER_DIMENSION.get();
        if (!dimMap.containsKey(vein.key()) && dimMap.size() >= maxPerDim) {
            // Try to evict the oldest depleted vein first
            Optional<VeinKey> evictKey = dimMap.values().stream()
                    .filter(DiscoveredVein::depleted)
                    .min(Comparator.comparingLong(DiscoveredVein::lastUpdatedTick))
                    .map(DiscoveredVein::key);
            if (evictKey.isPresent()) {
                dimMap.remove(evictKey.get());
                evicted = evictKey;
            } else {
                return new UpsertResult(Optional.empty(), Optional.empty());
            }
        }

        dimMap.put(vein.key(), vein);
        setDirty();
        return new UpsertResult(Optional.of(vein), evicted);
    }

    public synchronized Optional<DiscoveredVein> setDepleted(UUID ownerId, VeinKey key, boolean depleted, long gameTick) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return Optional.empty();
        }
        Map<VeinKey, DiscoveredVein> dimMap = byDim.get(key.dimension());
        if (dimMap == null) {
            return Optional.empty();
        }
        DiscoveredVein existing = dimMap.get(key);
        if (existing == null) {
            return Optional.empty();
        }
        DiscoveredVein updated = existing.withDepleted(depleted, gameTick);
        dimMap.put(key, updated);
        setDirty();
        return Optional.of(updated);
    }

    public synchronized boolean remove(UUID ownerId, VeinKey key) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return false;
        }
        Map<VeinKey, DiscoveredVein> dimMap = byDim.get(key.dimension());
        if (dimMap == null) {
            return false;
        }
        DiscoveredVein removed = dimMap.remove(key);
        if (removed != null) {
            if (dimMap.isEmpty()) {
                byDim.remove(key.dimension());
            }
            if (byDim.isEmpty()) {
                storage.remove(ownerId);
            }
            setDirty();
            return true;
        }
        return false;
    }

    public synchronized int clearDimension(UUID ownerId, ResourceLocation dimension) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return 0;
        }
        Map<VeinKey, DiscoveredVein> removed = byDim.remove(dimension);
        if (removed == null || removed.isEmpty()) {
            return 0;
        }
        if (byDim.isEmpty()) {
            storage.remove(ownerId);
        }
        setDirty();
        return removed.size();
    }

    public synchronized Collection<ResourceLocation> getDimensionsForOwner(UUID ownerId) {
        Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim = storage.get(ownerId);
        if (byDim == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(byDim.keySet());
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag ownersTag = new ListTag();
        for (Map.Entry<UUID, Map<ResourceLocation, Map<VeinKey, DiscoveredVein>>> ownerEntry : storage.entrySet()) {
            CompoundTag ownerTag = new CompoundTag();
            ownerTag.putUUID("owner", ownerEntry.getKey());
            ListTag veinsTag = new ListTag();
            for (Map<VeinKey, DiscoveredVein> dimMap : ownerEntry.getValue().values()) {
                for (DiscoveredVein vein : dimMap.values()) {
                    veinsTag.add(vein.toTag());
                }
            }
            ownerTag.put("veins", veinsTag);
            ownersTag.add(ownerTag);
        }
        tag.put("owners", ownersTag);
        return tag;
    }

    public static VeinSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        VeinSavedData data = new VeinSavedData();
        ListTag ownersTag = tag.getList("owners", Tag.TAG_COMPOUND);
        for (int i = 0; i < ownersTag.size(); i++) {
            CompoundTag ownerTag = ownersTag.getCompound(i);
            if (!ownerTag.hasUUID("owner")) {
                continue;
            }
            UUID ownerId = ownerTag.getUUID("owner");
            ListTag veinsTag = ownerTag.getList("veins", Tag.TAG_COMPOUND);
            Map<ResourceLocation, Map<VeinKey, DiscoveredVein>> byDim =
                    data.storage.computeIfAbsent(ownerId, id -> new HashMap<>());
            for (int j = 0; j < veinsTag.size(); j++) {
                DiscoveredVein vein = DiscoveredVein.fromTag(veinsTag.getCompound(j));
                if (vein != null) {
                    byDim.computeIfAbsent(vein.key().dimension(), d -> new LinkedHashMap<>())
                            .put(vein.key(), vein);
                }
            }
        }
        return data;
    }
}
