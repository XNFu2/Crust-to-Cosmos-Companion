package com.xnfu.crust_to_cosmos.feature.veinmap;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * Mod-agnostic inspected deposit DTO shared by IG, IE, and IP inspectors
 * and consumed by {@link VeinDiscoveryService}.
 */
public record InspectedDeposit(
        VeinCategory category,
        String mineralId,
        int centerChunkX,
        int centerChunkZ,
        BlockPos centerPos,
        int footprintRadius,
        String primaryProduct,
        List<String> associates,
        VeinGrade grade,
        int oreCount,
        long amount,
        long capacity,
        boolean depleted
) {
    public InspectedDeposit {
        category = category == null ? VeinCategory.IG_ORE : category;
        mineralId = VeinKey.normalizeMineralId(mineralId);
        footprintRadius = Math.max(1, Math.min(4, footprintRadius));
        primaryProduct = primaryProduct == null ? "" : primaryProduct;
        associates = associates == null ? List.of() : List.copyOf(associates);
        grade = grade == null ? VeinGrade.UNVERIFIED : grade;
        oreCount = Math.max(0, oreCount);
        amount = Math.max(0L, amount);
    }
}
