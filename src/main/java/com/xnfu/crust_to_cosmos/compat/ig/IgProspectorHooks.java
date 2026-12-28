package com.xnfu.crust_to_cosmos.compat.ig;

import com.igteam.immersivegeology.common.block.entity.device.DepositGrade;
import com.igteam.immersivegeology.common.block.entity.device.IGMetalDetectorEntity;
import com.igteam.immersivegeology.common.item.IGMineralTestingItem;
import com.igteam.immersivegeology.core.material.helper.material.MaterialInterface;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Hooks for Immersive Geology prospecting tools (IGMineralTestingItem)
 * and the Metal Detector block entity (IGMetalDetectorEntity).
 * No Mixin required.
 */
public final class IgProspectorHooks {
    private IgProspectorHooks() {
    }

    public static boolean isMineralTestingItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IGMineralTestingItem;
    }

    /**
     * Reads all verified deposits from an IGMetalDetectorEntity's radar grid.
     * Uses exact loaded-chunk centroid when available, otherwise falls back to IWorldGenConfig mid-Y.
     */
    public static List<IgCompat.InspectedVein> extractMetalDetectorVeins(ServerLevel level, BlockPos detectorPos) {
        if (!level.isLoaded(detectorPos)) {
            return List.of();
        }
        BlockEntity be = level.getBlockEntity(detectorPos);
        if (!(be instanceof IGMetalDetectorEntity detector)) {
            return List.of();
        }
        if (!detector.hasVisibleDeposits()) {
            return List.of();
        }

        ChunkPos baseChunk = new ChunkPos(detectorPos);
        int radius = IGMetalDetectorEntity.RADAR_RADIUS;
        int size = IGMetalDetectorEntity.RADAR_SIZE;
        List<IgCompat.InspectedVein> found = new ArrayList<>();

        for (int rx = 0; rx < size; rx++) {
            for (int rz = 0; rz < size; rz++) {
                DepositGrade depositGrade = detector.getGrade(rx, rz);
                if (depositGrade == null || !depositGrade.hasDeposit()) {
                    continue;
                }
                MaterialInterface<?> material = detector.getRadarMaterial(rx, rz);
                if (material == null || material.getName() == null || material.getName().isBlank()) {
                    continue;
                }
                String mineralId = VeinKey.normalizeMineralId(material.getName());
                int chunkX = baseChunk.x + (rx - radius);
                int chunkZ = baseChunk.z + (rz - radius);
                int defaultMidY = IgVeinInspector.resolveDefaultMidY(mineralId, detectorPos.getY());
                BlockPos approxPos = new BlockPos((chunkX << 4) + 8, defaultMidY, (chunkZ << 4) + 8);

                if (level.hasChunk(chunkX, chunkZ)) {
                    Optional<IgCompat.InspectedVein> inspected = IgVeinInspector.inspectAround(level, approxPos, mineralId, false);
                    if (inspected.isPresent()) {
                        found.add(inspected.get());
                        continue;
                    }
                }

                VeinGrade grade = IgVeinInspector.mapGrade(depositGrade);
                IgVeinInspector.MaterialMetadata meta = IgVeinInspector.resolveMetadata(mineralId);
                int estimatedCount = Math.max(1, depositGrade.minimumCount);
                found.add(new IgCompat.InspectedVein(
                        mineralId,
                        chunkX,
                        chunkZ,
                        approxPos,
                        meta.primaryProduct(),
                        meta.associates(),
                        grade,
                        estimatedCount
                ));
            }
        }
        return found;
    }
}
