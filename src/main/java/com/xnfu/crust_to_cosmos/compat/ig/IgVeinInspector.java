package com.xnfu.crust_to_cosmos.compat.ig;

import com.igteam.immersivegeology.common.block.entity.device.DepositGrade;
import com.igteam.immersivegeology.common.block.helper.IOreBlock;
import com.igteam.immersivegeology.common.block.ore.IGEvaporateMineralBlock;
import com.igteam.immersivegeology.common.world.IWorldGenConfig;
import com.igteam.immersivegeology.common.world.features.helper.IGVeinLocator;
import com.igteam.immersivegeology.core.material.GeologyMaterial;
import com.igteam.immersivegeology.core.material.data.enums.MetalEnum;
import com.igteam.immersivegeology.core.material.data.enums.MineralEnum;
import com.igteam.immersivegeology.core.material.helper.flags.ItemCategoryFlags;
import com.igteam.immersivegeology.core.material.helper.material.MaterialHelper;
import com.igteam.immersivegeology.core.material.helper.material.MaterialInterface;
import com.igteam.immersivegeology.core.material.helper.material.MaterialTexture;
import com.mojang.datafixers.util.Pair;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Direct Immersive Geology inspection helper.
 * Must only be class-loaded when {@link IgCompat#isLoaded()} is true.
 */
public final class IgVeinInspector {
    private static final ItemCategoryFlags[] ICON_FALLBACK_ORDER = {
            ItemCategoryFlags.NORMAL_ORE,
            ItemCategoryFlags.POOR_ORE,
            ItemCategoryFlags.RICH_ORE,
            ItemCategoryFlags.CRUSHED_ORE,
            ItemCategoryFlags.GRIT,
            ItemCategoryFlags.POWDER,
            ItemCategoryFlags.INGOT,
            ItemCategoryFlags.CRYSTAL
    };

    private static final Map<String, ItemStack> ICON_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Integer> COLOR_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, MaterialInterface<?>> MATERIAL_LOOKUP_CACHE = new ConcurrentHashMap<>();
    private static final ItemStack FALLBACK_ICON = new ItemStack(Items.RAW_IRON);

    private static final Predicate<BlockState> ANY_IG_ORE_MATCHER =
            state -> extractMaterialFromBlock(state.getBlock()) != null;

    private IgVeinInspector() {
    }

    public static Optional<String> extractMineralId(BlockState state) {
        if (state == null) {
            return Optional.empty();
        }
        MaterialInterface<?> mat = extractMaterialFromBlock(state.getBlock());
        if (mat == null) {
            return Optional.empty();
        }
        String name = mat.getName();
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(VeinKey.normalizeMineralId(name));
    }

    public static MaterialInterface<?> extractMaterialFromBlock(Block block) {
        if (block instanceof IOreBlock oreBlock) {
            return oreBlock.getOreMaterial();
        }
        if (block instanceof IGEvaporateMineralBlock evaporateBlock) {
            return evaporateBlock.getMaterial(MaterialTexture.base);
        }
        return null;
    }

    public static int resolveDefaultMidY(String mineralId, int fallbackY) {
        IWorldGenConfig cfg = resolveWorldGenConfig(VeinKey.normalizeMineralId(mineralId));
        if (cfg != null) {
            return (cfg.getMinY() + cfg.getMaxY()) / 2;
        }
        return fallbackY;
    }

    public static Optional<IgCompat.InspectedVein> inspectAround(ServerLevel level, BlockPos originPos, String mineralId) {
        return inspectAround(level, originPos, mineralId, false);
    }

    /**
     * Single-pass LevelChunkSection scan of the loaded 3x3 chunk neighborhood around {@code originPos}.
     * Uses {@link LevelChunkSection#hasOnlyAir()} and {@link LevelChunkSection#maybeHas(Predicate)} fast-paths
     * to count exact ore block totals and compute the exact 3D centroid for both IOreBlock and IGEvaporateMineralBlock.
     * Never force-loads unloaded chunks.
     *
     * @param allowZeroFallback true only for mining (when the player may have broken the last remaining ore block);
     *                          false for prospecting/scanning so empty chunks return {@link Optional#empty()}.
     */
    public static Optional<IgCompat.InspectedVein> inspectAround(
            ServerLevel level,
            BlockPos originPos,
            String mineralId,
            boolean allowZeroFallback
    ) {
        String targetId = VeinKey.normalizeMineralId(mineralId);
        ChunkPos originChunk = new ChunkPos(originPos);
        IWorldGenConfig config = resolveWorldGenConfig(targetId);

        int levelMinY = level.getMinBuildHeight();
        int levelMaxY = level.getMaxBuildHeight() - 1;
        int minY = levelMinY;
        int maxY = levelMaxY;
        if (config != null) {
            minY = Math.max(levelMinY, config.getMinY() - 16);
            maxY = Math.min(levelMaxY, config.getMaxY() + 16);
        }
        minY = Math.min(minY, Math.max(levelMinY, originPos.getY() - 24));
        maxY = Math.max(maxY, Math.min(levelMaxY, originPos.getY() + 24));

        Predicate<BlockState> matcher = state -> matchesMineral(state, targetId);

        long sumX = 0L;
        long sumY = 0L;
        long sumZ = 0L;
        int totalCount = 0;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = originChunk.x + dx;
                int cz = originChunk.z + dz;
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                ChunkAccess chunk = level.getChunk(cx, cz);
                int baseX = cx << 4;
                int baseZ = cz << 4;
                LevelChunkSection[] sections = chunk.getSections();
                for (int sIdx = 0; sIdx < sections.length; sIdx++) {
                    LevelChunkSection section = sections[sIdx];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }
                    int sectionMinY = chunk.getSectionYFromSectionIndex(sIdx) << 4;
                    int sectionMaxY = sectionMinY + 15;
                    if (sectionMaxY < minY || sectionMinY > maxY) {
                        continue;
                    }
                    if (!section.maybeHas(matcher)) {
                        continue;
                    }
                    int startLy = Math.max(0, minY - sectionMinY);
                    int endLy = Math.min(15, maxY - sectionMinY);
                    for (int ly = startLy; ly <= endLy; ly++) {
                        int worldY = sectionMinY + ly;
                        for (int lz = 0; lz < 16; lz++) {
                            int worldZ = baseZ + lz;
                            for (int lx = 0; lx < 16; lx++) {
                                BlockState state = section.getBlockState(lx, ly, lz);
                                if (matcher.test(state)) {
                                    sumX += (baseX + lx);
                                    sumY += worldY;
                                    sumZ += worldZ;
                                    totalCount++;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (totalCount == 0) {
            if (!allowZeroFallback) {
                return Optional.empty();
            }
            BlockPos fallbackCenter = originPos.immutable();
            ChunkPos fallbackChunk = new ChunkPos(fallbackCenter);
            MaterialMetadata meta = resolveMetadata(targetId);
            return Optional.of(new IgCompat.InspectedVein(
                    targetId,
                    fallbackChunk.x,
                    fallbackChunk.z,
                    fallbackCenter,
                    meta.primaryProduct(),
                    meta.associates(),
                    VeinGrade.DEPLETED,
                    0
            ));
        }

        BlockPos centerPos = new BlockPos(
                (int) Math.round((double) sumX / totalCount),
                (int) Math.round((double) sumY / totalCount),
                (int) Math.round((double) sumZ / totalCount)
        );
        ChunkPos centerChunk = new ChunkPos(centerPos);
        VeinGrade grade = mapGrade(DepositGrade.of(totalCount));
        MaterialMetadata meta = resolveMetadata(targetId);

        return Optional.of(new IgCompat.InspectedVein(
                targetId,
                centerChunk.x,
                centerChunk.z,
                centerPos,
                meta.primaryProduct(),
                meta.associates(),
                grade,
                totalCount
        ));
    }

    /**
     * Single-pass LevelChunkSection scan of a single already-loaded chunk for all IG minerals
     * (used by IGMineralTestingItem). Expands each detected mineral to its 3x3 loaded neighborhood.
     */
    public static List<IgCompat.InspectedVein> inspectChunkForAllMinerals(ServerLevel level, ChunkPos chunkPos) {
        if (!level.hasChunk(chunkPos.x, chunkPos.z)) {
            return List.of();
        }
        ChunkAccess chunk = level.getChunk(chunkPos.x, chunkPos.z);
        int baseX = chunkPos.x << 4;
        int baseZ = chunkPos.z << 4;
        LevelChunkSection[] sections = chunk.getSections();

        Map<String, BlockPos> sampleByMineral = new HashMap<>();
        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            LevelChunkSection section = sections[sIdx];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(ANY_IG_ORE_MATCHER)) {
                continue;
            }
            int sectionMinY = chunk.getSectionYFromSectionIndex(sIdx) << 4;
            for (int ly = 0; ly < 16; ly++) {
                int worldY = sectionMinY + ly;
                for (int lz = 0; lz < 16; lz++) {
                    int worldZ = baseZ + lz;
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState state = section.getBlockState(lx, ly, lz);
                        MaterialInterface<?> mat = extractMaterialFromBlock(state.getBlock());
                        if (mat == null || mat.getName() == null || mat.getName().isBlank()) {
                            continue;
                        }
                        String id = VeinKey.normalizeMineralId(mat.getName());
                        sampleByMineral.putIfAbsent(id, new BlockPos(baseX + lx, worldY, worldZ));
                    }
                }
            }
        }

        if (sampleByMineral.isEmpty()) {
            return List.of();
        }

        List<IgCompat.InspectedVein> results = new ArrayList<>(sampleByMineral.size());
        for (Map.Entry<String, BlockPos> entry : sampleByMineral.entrySet()) {
            inspectAround(level, entry.getValue(), entry.getKey(), false).ifPresent(results::add);
        }
        results.sort(Comparator.comparingInt(IgCompat.InspectedVein::oreCount).reversed());
        return results;
    }

    /**
     * Asynchronously scans deposits via IGVeinLocator and switches back to the server main thread
     * before touching loaded chunks or invoking {@code mainThreadCallback}. Never blocks the server thread.
     */
    public static void scanDepositsAsync(
            ServerLevel level,
            ChunkPos center,
            int radius,
            Consumer<List<IgCompat.InspectedVein>> mainThreadCallback
    ) {
        MinecraftServer server = level.getServer();
        IGVeinLocator.scanDepositsAsync(level, center, radius)
                .whenComplete((deposits, error) -> server.execute(() -> {
                    if (error != null) {
                        CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Async IG deposit scan failed", error);
                        mainThreadCallback.accept(List.of());
                        return;
                    }
                    if (deposits == null || deposits.isEmpty()) {
                        mainThreadCallback.accept(List.of());
                        return;
                    }
                    List<IgCompat.InspectedVein> results = new ArrayList<>();
                    for (IGVeinLocator.ChunkDeposit deposit : deposits) {
                        ChunkPos cp = deposit.chunk();
                        IWorldGenConfig cfg = deposit.entry();
                        if (cp == null || cfg == null || cfg.getName() == null) {
                            continue;
                        }
                        if (!level.hasChunk(cp.x, cp.z)) {
                            continue;
                        }
                        String mineralId = VeinKey.normalizeMineralId(cfg.getName());
                        int midY = (cfg.getMinY() + cfg.getMaxY()) / 2;
                        BlockPos approxPos = new BlockPos(cp.getMiddleBlockX(), midY, cp.getMiddleBlockZ());
                        inspectAround(level, approxPos, mineralId, false).ifPresent(results::add);
                    }
                    mainThreadCallback.accept(results);
                }));
    }

    public static VeinGrade mapGrade(DepositGrade grade) {
        if (grade == null) {
            return VeinGrade.UNVERIFIED;
        }
        return switch (grade) {
            case UNVERIFIED -> VeinGrade.UNVERIFIED;
            case DEPLETED -> VeinGrade.DEPLETED;
            case POOR -> VeinGrade.POOR;
            case NORMAL -> VeinGrade.NORMAL;
            case RICH -> VeinGrade.RICH;
            case EMPTY -> VeinGrade.EMPTY;
        };
    }

    public static MaterialMetadata resolveMetadata(String mineralId) {
        MaterialInterface<?> mat = resolveMaterial(mineralId);
        if (mat == null) {
            return new MaterialMetadata("", List.of());
        }
        String primary = "";
        try {
            MaterialInterface<?> primaryMat = mat.getPrimaryProduct();
            if (primaryMat != null && primaryMat.getName() != null) {
                primary = VeinKey.normalizeMineralId(primaryMat.getName());
            }
        } catch (Throwable ignored) {
        }

        Set<String> associates = new LinkedHashSet<>();
        try {
            MaterialInterface<?> secondary = mat.getSecondaryProduct();
            if (secondary != null && secondary.getName() != null && !secondary.getName().isBlank()) {
                associates.add(VeinKey.normalizeMineralId(secondary.getName()));
            }
        } catch (Throwable ignored) {
        }
        try {
            GeologyMaterial geo = mat.instance();
            if (geo != null) {
                Set<Pair<Function<Integer, MaterialHelper>, Integer>> assocSet = geo.getAssociateMaterialSet();
                if (assocSet != null) {
                    for (Pair<Function<Integer, MaterialHelper>, Integer> pair : assocSet) {
                        if (pair != null && pair.getFirst() != null) {
                            MaterialHelper helper = pair.getFirst().apply(0);
                            if (helper != null && helper.getName() != null && !helper.getName().isBlank()) {
                                String id = VeinKey.normalizeMineralId(helper.getName());
                                if (!id.equals(VeinKey.normalizeMineralId(mineralId))) {
                                    associates.add(id);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return new MaterialMetadata(primary, List.copyOf(associates));
    }

    public static ItemStack getCachedIcon(String mineralId) {
        String key = VeinKey.normalizeMineralId(mineralId);
        return ICON_CACHE.computeIfAbsent(key, IgVeinInspector::resolveIconUncached);
    }

    private static ItemStack resolveIconUncached(String key) {
        MaterialInterface<?> mat = resolveMaterial(key);
        if (mat != null) {
            for (ItemCategoryFlags flag : ICON_FALLBACK_ORDER) {
                try {
                    ItemStack stack = mat.getStack(flag);
                    if (stack != null && !stack.isEmpty()) {
                        return stack.copyWithCount(1);
                    }
                } catch (Throwable ignored) {
                }
            }
            try {
                IWorldGenConfig cfg = resolveWorldGenConfig(key);
                if (cfg != null) {
                    BlockState defaultState = cfg.getDefaultBlockstate();
                    if (defaultState != null && defaultState.getBlock() instanceof IOreBlock oreBlock) {
                        ItemStack drop = oreBlock.getItemDrop();
                        if (drop != null && !drop.isEmpty()) {
                            return drop.copyWithCount(1);
                        }
                    }
                    if (defaultState != null && defaultState.getBlock() instanceof IGEvaporateMineralBlock evap) {
                        ItemStack drop = evap.getItemDrop();
                        if (drop != null && !drop.isEmpty()) {
                            return drop.copyWithCount(1);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return FALLBACK_ICON;
    }

    public static int getCachedThemeColor(String mineralId) {
        String key = VeinKey.normalizeMineralId(mineralId);
        return COLOR_CACHE.computeIfAbsent(key, IgVeinInspector::resolveThemeColorUncached);
    }

    private static int resolveThemeColorUncached(String key) {
        MaterialInterface<?> mat = resolveMaterial(key);
        if (mat != null) {
            for (ItemCategoryFlags flag : ICON_FALLBACK_ORDER) {
                try {
                    int color = mat.getColor(flag, 0) & 0xFFFFFF;
                    if (color != 0 && color != 0xFFFFFF) {
                        return color;
                    }
                } catch (Throwable ignored) {
                }
            }
            try {
                GeologyMaterial geo = mat.instance();
                if (geo != null) {
                    int color = geo.getColor(ItemCategoryFlags.CRUSHED_ORE, 0) & 0xFFFFFF;
                    if (color != 0) {
                        return color;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return IgCompat.fallbackColor(key);
    }

    public static Component getMineralDisplayName(String mineralId) {
        String key = VeinKey.normalizeMineralId(mineralId);
        MaterialInterface<?> mat = resolveMaterial(key);
        if (mat != null) {
            try {
                Component translated = mat.getTranslation();
                if (translated != null && !translated.getString().isBlank()) {
                    return translated;
                }
            } catch (Throwable ignored) {
            }
        }
        return Component.literal(IgCompat.formatFallbackName(key));
    }

    public static MaterialInterface<?> resolveMaterial(String mineralId) {
        String key = VeinKey.normalizeMineralId(mineralId);
        MaterialInterface<?> cached = MATERIAL_LOOKUP_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        for (MineralEnum mineral : MineralEnum.values()) {
            if (mineral.getName().equalsIgnoreCase(key) || mineral.name().equalsIgnoreCase(key)) {
                MATERIAL_LOOKUP_CACHE.put(key, mineral);
                return mineral;
            }
        }
        for (MetalEnum metal : MetalEnum.values()) {
            if (metal.getName().equalsIgnoreCase(key) || metal.name().equalsIgnoreCase(key)) {
                MATERIAL_LOOKUP_CACHE.put(key, metal);
                return metal;
            }
        }
        IWorldGenConfig cfg = resolveWorldGenConfig(key);
        if (cfg instanceof MaterialInterface<?> directMat) {
            MATERIAL_LOOKUP_CACHE.put(key, directMat);
            return directMat;
        }
        if (cfg != null) {
            for (MineralEnum mineral : MineralEnum.values()) {
                if (mineral.getConfig() == cfg) {
                    MATERIAL_LOOKUP_CACHE.put(key, mineral);
                    return mineral;
                }
            }
            for (MetalEnum metal : MetalEnum.values()) {
                if (metal.getConfig() == cfg) {
                    MATERIAL_LOOKUP_CACHE.put(key, metal);
                    return metal;
                }
            }
        }
        return null;
    }

    private static IWorldGenConfig resolveWorldGenConfig(String key) {
        try {
            IWorldGenConfig direct = IWorldGenConfig.getValue(key);
            if (direct != null) {
                return direct;
            }
        } catch (Throwable ignored) {
        }
        try {
            return IWorldGenConfig.getValue(key.toUpperCase(Locale.ROOT));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean matchesMineral(BlockState state, String targetMineralId) {
        MaterialInterface<?> mat = extractMaterialFromBlock(state.getBlock());
        if (mat == null || mat.getName() == null) {
            return false;
        }
        return VeinKey.normalizeMineralId(mat.getName()).equals(targetMineralId);
    }

    public record MaterialMetadata(String primaryProduct, List<String> associates) {
    }
}
