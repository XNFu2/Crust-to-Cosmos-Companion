package com.xnfu.crust_to_cosmos.feature.worldgen;

import com.igteam.immersivegeology.common.world.features.IGOreFeature;
import com.igteam.immersivegeology.common.world.features.helper.IGOreGenUtils;
import com.igteam.immersivegeology.common.world.features.helper.noise.IGGenerationType;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;

/** Supplementary ores only. IG still owns its native placements, materials and ore grades. */
public final class IgAssociatedVeinFeature extends Feature<IgAssociatedVeinConfig> {
    public static void register(IEventBus bus) {
        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, CrustToCosmosCompanion.MODID);
        features.register("ig_associated_vein", IgAssociatedVeinFeature::new);
        features.register(bus);
    }

    private IgAssociatedVeinFeature() {
        super(IgAssociatedVeinConfig.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<IgAssociatedVeinConfig> context) {
        IgAssociatedVeinConfig config = context.config();
        WorldGenLevel level = context.level();
        if (!config.dimension().equals(level.getLevel().dimension().location())) return false;

        BlockPos origin = context.origin();
        if (level.isOutsideBuildHeight(origin) || !Level.isInSpawnableBounds(origin)) return false;
        ChunkPos center = new ChunkPos(origin);
        // Consume the placement RNG exactly once, even if entire sections are skipped.
        long veinSeed = context.random().nextLong();
        var pattern = IGGenerationType.valueOf(config.pattern()).getPattern();
        var noise = pattern.getiNoise3D(config.size(), veinSeed);
        // IG 0.9.1-b5526's world-coordinate noise overload reads only Vein.noise().
        // These blocks have no IG material. Never pass this vein into IG's material/placement methods.
        var vein = new IGOreFeature.Vein(center.getMiddleBlockPosition(origin.getY()), noise, null);

        boolean placed = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess chunk = availableChunk(level, center.x + dx, center.z + dz);
                if (chunk == null) continue;
                placed |= placeInChunk(level, chunk, config, center, vein, veinSeed);
            }
        }
        return placed;
    }

    @Nullable
    private static ChunkAccess availableChunk(WorldGenLevel level, int x, int z) {
        if (level instanceof WorldGenRegion region) {
            // During FEATURES only the center and its eight neighbors are writable.
            // Region.getChunk can throw outside the cache even when requireChunk is false.
            if (region.getCenter().getChessboardDistance(x, z) > 1 || !region.hasChunk(x, z)) return null;
            return region.getChunk(x, z, ChunkStatus.EMPTY, false);
        }
        // /place feature supplies a live server level. Never schedule missing chunks.
        return level instanceof ServerLevel server ? server.getChunkSource().getChunkNow(x, z) : null;
    }

    private static boolean placeInChunk(WorldGenLevel level, ChunkAccess chunk, IgAssociatedVeinConfig config,
                                        ChunkPos center, IGOreFeature.Vein vein, long veinSeed) {
        var height = chunk.getHeightAccessorForGeneration();
        int minY = Math.max(vein.pos().getY() - config.halfHeight(), height.getMinBuildHeight());
        int maxY = Math.min(vein.pos().getY() + config.halfHeight(), height.getMaxBuildHeight() - 1);
        if (minY > maxY) return false;

        ChunkPos chunkPos = chunk.getPos();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int index = chunk.getSectionIndex(minY); index <= chunk.getSectionIndex(maxY); index++) {
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(s -> config.hosts().find(s.getBlock()) != null)) continue;

            int bottom = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            int top = Math.min(maxY, bottom + 15);
            for (int y = Math.max(minY, bottom); y <= top; y++) {
                for (int x = 0; x < 16; x++) {
                    int worldX = chunkPos.getBlockX(x);
                    for (int z = 0; z < 16; z++) {
                        int worldZ = chunkPos.getBlockZ(z);
                        int roll = VeinPalette.rollAt(veinSeed, BlockPos.asLong(worldX, y, worldZ), config.density());
                        if (roll < 0) continue;
                        BlockState state = section.getBlockState(x, y - bottom, z);
                        var table = config.hosts().find(state.getBlock());
                        if (table == null || state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) continue;
                        Block ore = table.pick(roll);
                        if (ore == null) continue;

                        double value = IGOreGenUtils.noise(worldX, y, worldZ, vein, center);
                        if (!(value > IGOreFeature.THRESHOLD)) continue;

                        cursor.set(worldX, y, worldZ);
                        if (!Level.isInSpawnableBounds(cursor) || !level.ensureCanWrite(cursor)
                                || chunk.getBlockEntityNbt(cursor) != null || chunk.getBlockEntity(cursor) != null) continue;
                        placed |= level.setBlock(cursor, ore.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
        }
        return placed;
    }
}
