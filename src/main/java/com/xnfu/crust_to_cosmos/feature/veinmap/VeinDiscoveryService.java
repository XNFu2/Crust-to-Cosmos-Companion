package com.xnfu.crust_to_cosmos.feature.veinmap;

import com.xnfu.crust_to_cosmos.compat.ftbteams.FtbTeamsCompat;
import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core server-side service for discovering, clustering, throttling, persisting,
 * and syncing IG physical ore veins, IE virtual mineral veins, and IP fluid reservoirs.
 */
public final class VeinDiscoveryService {
    private static final long MINING_COOLDOWN_TICKS = 60L;
    private static final int IG_CLUSTER_CHUNK_RADIUS = 2;
    private static final int IE_CLUSTER_CHUNK_RADIUS = 1;
    private static final int IP_CLUSTER_CHUNK_RADIUS = 1;

    private record ThrottleKey(UUID ownerId, ResourceLocation dimension, int chunkX, int chunkZ, String mineralId) {
    }

    private static final Map<ThrottleKey, Long> MINING_THROTTLE = new ConcurrentHashMap<>();

    private VeinDiscoveryService() {
    }

    public static void clearRuntimeCaches() {
        MINING_THROTTLE.clear();
    }

    public static void syncAllToPlayer(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return;
        }
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(player);
        VeinSavedData data = VeinSavedData.get(player.getServer());
        List<DiscoveredVein> allVeins = data.getAllForOwner(ownerId);
        ModNetwork.sendFullSync(player, allVeins);
    }

    public static void onBlockMined(ServerPlayer player, ServerLevel level, BlockPos pos, String mineralId) {
        if (player == null || level == null || pos == null || mineralId == null || mineralId.isEmpty()) {
            return;
        }
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(player);
        ResourceLocation dim = level.dimension().location();
        ChunkPos chunkPos = new ChunkPos(pos);
        String normalizedMineral = VeinKey.normalizeMineralId(mineralId);
        long nowTick = level.getGameTime();

        VeinSavedData data = VeinSavedData.get(level.getServer());
        Optional<DiscoveredVein> existingNearby = data.findNearbySameMineral(
                ownerId, dim, chunkPos.x, chunkPos.z, VeinCategory.IG_ORE, normalizedMineral, IG_CLUSTER_CHUNK_RADIUS
        );

        ThrottleKey throttleKey = new ThrottleKey(ownerId, dim, chunkPos.x, chunkPos.z, normalizedMineral);
        if (existingNearby.isPresent()) {
            Long lastTick = MINING_THROTTLE.get(throttleKey);
            if (lastTick != null && (nowTick - lastTick) < MINING_COOLDOWN_TICKS) {
                return;
            }
        }
        MINING_THROTTLE.put(throttleKey, nowTick);
        pruneThrottleIfLarge(nowTick);

        Optional<IgCompat.InspectedVein> inspectedOpt = IgCompat.inspectAround(level, pos, normalizedMineral, true);
        if (inspectedOpt.isEmpty()) {
            return;
        }
        recordBatch(player, level, List.of(inspectedOpt.get()), DiscoverySource.MINING);
    }

    public static int onProspectorToolUsed(ServerPlayer player, ServerLevel level, BlockPos clickedPos) {
        if (player == null || level == null || clickedPos == null) {
            return 0;
        }
        ChunkPos chunkPos = new ChunkPos(clickedPos);
        List<IgCompat.InspectedVein> inspected = IgCompat.inspectChunkForAllMinerals(level, chunkPos);
        if (inspected.isEmpty()) {
            return 0;
        }
        return recordBatch(player, level, inspected, DiscoverySource.PROSPECTOR_TOOL);
    }

    public static int onMetalDetectorRead(ServerPlayer player, ServerLevel level, BlockPos detectorPos) {
        if (player == null || level == null || detectorPos == null) {
            return 0;
        }
        List<IgCompat.InspectedVein> inspected = IgCompat.extractMetalDetectorVeins(level, detectorPos);
        if (inspected.isEmpty()) {
            return 0;
        }
        return recordBatch(player, level, inspected, DiscoverySource.METAL_DETECTOR);
    }

    public static int recordBatch(
            ServerPlayer actor,
            ServerLevel level,
            List<IgCompat.InspectedVein> inspectedVeins,
            DiscoverySource source
    ) {
        if (inspectedVeins == null || inspectedVeins.isEmpty()) {
            return 0;
        }
        List<InspectedDeposit> deposits = new ArrayList<>(inspectedVeins.size());
        for (IgCompat.InspectedVein v : inspectedVeins) {
            if (v == null || v.mineralId() == null || v.mineralId().isBlank()) {
                continue;
            }
            deposits.add(new InspectedDeposit(
                    VeinCategory.IG_ORE,
                    v.mineralId(),
                    v.centerChunkX(),
                    v.centerChunkZ(),
                    v.centerPos(),
                    1,
                    v.primaryProduct(),
                    v.associates(),
                    v.grade(),
                    v.oreCount(),
                    v.oreCount(),
                    0L,
                    false
            ));
        }
        return recordDeposits(actor, level, deposits, source);
    }

    public static int recordDeposits(
            ServerPlayer actor,
            ServerLevel level,
            List<InspectedDeposit> inspectedDeposits,
            DiscoverySource source
    ) {
        if (actor == null || level == null || inspectedDeposits == null || inspectedDeposits.isEmpty()) {
            return 0;
        }
        MinecraftServer server = level.getServer();
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(actor);
        ResourceLocation dim = level.dimension().location();
        long gameTick = level.getGameTime();
        VeinSavedData data = VeinSavedData.get(server);

        List<DiscoveredVein> changed = new ArrayList<>();
        List<VeinKey> evictedKeys = new ArrayList<>();
        for (InspectedDeposit inspected : inspectedDeposits) {
            if (inspected == null || inspected.mineralId() == null || inspected.mineralId().isBlank()) {
                continue;
            }
            VeinCategory category = inspected.category();
            String mineralId = VeinKey.normalizeMineralId(inspected.mineralId());
            int clusterRadius = switch (category) {
                case IE_MINERAL -> IE_CLUSTER_CHUNK_RADIUS;
                case IP_RESERVOIR -> IP_CLUSTER_CHUNK_RADIUS;
                case IG_ORE -> IG_CLUSTER_CHUNK_RADIUS;
            };

            Optional<DiscoveredVein> existingNearby = data.findNearbySameMineral(
                    ownerId, dim, inspected.centerChunkX(), inspected.centerChunkZ(),
                    category, mineralId, clusterRadius
            );

            DiscoveredVein toStore;
            if (existingNearby.isPresent()) {
                DiscoveredVein existing = existingNearby.get();
                if (category == VeinCategory.IG_ORE && source == DiscoverySource.MINING) {
                    boolean significantChange = existing.grade() != inspected.grade()
                            || Math.abs(existing.oreCount() - inspected.oreCount()) >= 8
                            || (existing.primaryMineral().isEmpty() && !inspected.primaryProduct().isEmpty());
                    if (!significantChange) {
                        continue;
                    }
                } else if (category != VeinCategory.IG_ORE
                        && source == DiscoverySource.GEOLOGICAL_RADAR
                        && existing.amount() == inspected.amount()
                        && existing.capacity() == inspected.capacity()
                        && existing.depleted() == inspected.depleted()
                        && existing.footprintRadius() == inspected.footprintRadius()
                        && existing.grade() == inspected.grade()
                        && !existing.primaryMineral().isEmpty()) {
                    // Skip redundant radar re-sync if nothing changed
                    continue;
                }

                toStore = existing.mergeUpdate(
                        inspected.centerPos(),
                        inspected.primaryProduct(),
                        inspected.associates(),
                        inspected.grade(),
                        inspected.oreCount(),
                        inspected.footprintRadius(),
                        inspected.amount(),
                        inspected.capacity(),
                        inspected.depleted(),
                        source,
                        gameTick
                );
            } else {
                VeinKey key = new VeinKey(dim, inspected.centerChunkX(), inspected.centerChunkZ(), category, mineralId);
                toStore = new DiscoveredVein(
                        key,
                        inspected.centerPos(),
                        inspected.primaryProduct(),
                        inspected.associates(),
                        inspected.grade(),
                        inspected.oreCount(),
                        inspected.footprintRadius(),
                        inspected.amount(),
                        inspected.capacity(),
                        inspected.depleted(),
                        source,
                        gameTick,
                        gameTick
                );
            }

            VeinSavedData.UpsertResult upsertResult = data.upsert(ownerId, toStore);
            upsertResult.stored().ifPresent(changed::add);
            upsertResult.evictedKey().ifPresent(evictedKeys::add);
        }

        if (!changed.isEmpty() || !evictedKeys.isEmpty()) {
            List<ServerPlayer> recipients = FtbTeamsCompat.resolveOnlineRecipients(actor);
            if (!changed.isEmpty()) {
                ModNetwork.sendUpsert(recipients, changed);
            }
            for (VeinKey evicted : evictedKeys) {
                ModNetwork.sendRemoveSingle(recipients, evicted);
            }
        }
        return changed.size();
    }

    public static void handleSetDepleted(ServerPlayer actor, VeinKey key, boolean depleted) {
        if (actor == null || key == null || !key.isValidForNetwork() || actor.getServer() == null) {
            return;
        }
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(actor);
        VeinSavedData data = VeinSavedData.get(actor.getServer());
        long gameTick = actor.serverLevel().getGameTime();
        Optional<DiscoveredVein> updated = data.setDepleted(ownerId, key, depleted, gameTick);
        if (updated.isPresent()) {
            List<ServerPlayer> recipients = FtbTeamsCompat.resolveOnlineRecipients(actor);
            ModNetwork.sendUpsert(recipients, List.of(updated.get()));
        }
    }

    public static void handleDelete(ServerPlayer actor, VeinKey key) {
        if (actor == null || key == null || !key.isValidForNetwork() || actor.getServer() == null) {
            return;
        }
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(actor);
        VeinSavedData data = VeinSavedData.get(actor.getServer());
        if (data.remove(ownerId, key)) {
            List<ServerPlayer> recipients = FtbTeamsCompat.resolveOnlineRecipients(actor);
            ModNetwork.sendRemoveSingle(recipients, key);
        }
    }

    public static int clearDimension(ServerPlayer actor, ResourceLocation dimension) {
        if (actor == null || dimension == null || actor.getServer() == null) {
            return 0;
        }
        UUID ownerId = FtbTeamsCompat.resolveOwnerId(actor);
        VeinSavedData data = VeinSavedData.get(actor.getServer());
        int removed = data.clearDimension(ownerId, dimension);
        if (removed > 0) {
            List<ServerPlayer> recipients = FtbTeamsCompat.resolveOnlineRecipients(actor);
            ModNetwork.sendClearDimension(recipients, dimension);
        }
        return removed;
    }

    private static void pruneThrottleIfLarge(long nowTick) {
        if (MINING_THROTTLE.size() > 2048) {
            MINING_THROTTLE.entrySet().removeIf(e -> (nowTick - e.getValue()) > MINING_COOLDOWN_TICKS * 4L);
        }
    }
}
