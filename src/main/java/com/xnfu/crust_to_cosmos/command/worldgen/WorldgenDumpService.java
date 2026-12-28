package com.xnfu.crust_to_cosmos.command.worldgen;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.AllDimensionsDumpResult;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.BiomeEntry;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.BiomeSummary;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.DimensionDumpResult;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.DimensionReportData;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.FeatureAggregate;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.OreAggregate;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.OreClassification;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.ParseErrorRecord;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.PlacedFeatureAnalysis;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.SourceGroupKey;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Runtime worldgen ore & feature inspector.
 * Orchestrates dimension traversal, delegates feature/block inspection to {@link BiomeFeatureAnalyzer}
 * and report serialization to {@link WorldgenReportWriter}.
 */
public final class WorldgenDumpService {
    private WorldgenDumpService() {
    }

    public static Path getOutputDirectory(MinecraftServer server) {
        return server.getServerDirectory().resolve("kubejs").resolve("logs").resolve("worldgen_dump");
    }

    public static String dimensionSlug(ResourceLocation dimensionId) {
        String raw = dimensionId.getNamespace() + "__" + dimensionId.getPath().replace('/', '_');
        return raw.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static DimensionDumpResult dumpDimension(MinecraftServer server, ServerLevel level, boolean allFeatures) throws IOException {
        BiomeFeatureAnalyzer analyzer = new BiomeFeatureAnalyzer(server.registryAccess());
        Path outputDir = getOutputDirectory(server);
        Files.createDirectories(outputDir);
        return dumpDimensionInternal(level, allFeatures, analyzer, outputDir);
    }

    public static AllDimensionsDumpResult dumpAllDimensions(MinecraftServer server, boolean allFeatures) throws IOException {
        BiomeFeatureAnalyzer analyzer = new BiomeFeatureAnalyzer(server.registryAccess());
        Path outputDir = getOutputDirectory(server);
        Files.createDirectories(outputDir);

        List<ServerLevel> levels = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            levels.add(level);
        }
        levels.sort(Comparator.comparing(lvl -> lvl.dimension().location().toString()));

        List<DimensionDumpResult> results = new ArrayList<>(levels.size());
        for (ServerLevel level : levels) {
            String dimIdStr = level.dimension().location().toString();
            try {
                results.add(dumpDimensionInternal(level, allFeatures, analyzer, outputDir));
            } catch (Throwable t) {
                String errMsg = BiomeFeatureAnalyzer.describeError(t);
                CrustToCosmosCompanion.LOGGER.error("[CTC Worldgen Dump] Failed to dump dimension {} during dump all", dimIdStr, t);
                results.add(DimensionDumpResult.failed(dimIdStr, errMsg));
            }
        }

        Path indexFile = WorldgenReportWriter.writeIndexReport(outputDir, allFeatures, results);
        return new AllDimensionsDumpResult(outputDir, indexFile, results);
    }

    private static DimensionDumpResult dumpDimensionInternal(
            ServerLevel level,
            boolean allFeatures,
            BiomeFeatureAnalyzer analyzer,
            Path outputDir
    ) throws IOException {
        ResourceLocation dimId = level.dimension().location();
        String dimIdStr = dimId.toString();
        ChunkGenerator generator = level.getChunkSource().getGenerator();

        List<ParseErrorRecord> parseErrors = new ArrayList<>();
        Set<String> reportedFeatureErrorKeys = new HashSet<>();

        String dimensionTypeId = level.dimensionTypeRegistration().unwrapKey()
                .map(k -> k.location().toString())
                .orElse("unregistered");
        String chunkGeneratorId = resolveChunkGeneratorId(generator);
        String biomeSourceId = analyzer.resolveBiomeSourceId(generator.getBiomeSource());

        String noiseSettingsId = null;
        String defaultBlockId = null;
        Double finalDensityMax = null;
        boolean voidDimension = false;
        String voidReason = null;

        if (chunkGeneratorId.toLowerCase(Locale.ROOT).contains("void")
                || generator.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("void")) {
            voidDimension = true;
            voidReason = "void_chunk_generator (" + chunkGeneratorId + ")";
        }

        if (generator instanceof NoiseBasedChunkGenerator noiseGen) {
            Holder<NoiseGeneratorSettings> settingsHolder = noiseGen.generatorSettings();
            noiseSettingsId = settingsHolder.unwrapKey()
                    .map(k -> k.location().toString())
                    .orElse("inline");
            try {
                NoiseGeneratorSettings settings = settingsHolder.value();
                Block defaultBlock = settings.defaultBlock().getBlock();
                defaultBlockId = OreCandidateClassifier.blockIdString(defaultBlock);
                DensityFunction finalDensity = settings.noiseRouter().finalDensity();
                double maxDensity = finalDensity.maxValue();
                if (Double.isFinite(maxDensity)) {
                    finalDensityMax = maxDensity;
                }
                if (!voidDimension && settings.defaultBlock().isAir() && !Double.isNaN(maxDensity)
                        && (maxDensity < 0.0 || (maxDensity <= 0.0 && settings.defaultFluid().isAir()))) {
                    voidDimension = true;
                    voidReason = "noise_settings default_block=minecraft:air & final_density.maxValue=" + maxDensity;
                }
            } catch (Throwable t) {
                parseErrors.add(new ParseErrorRecord(null, null, null, "noise_settings_inspect", BiomeFeatureAnalyzer.describeError(t)));
            }
        } else if (generator instanceof FlatLevelSource flatGen) {
            try {
                List<BlockState> layers = flatGen.settings().getLayers();
                boolean allAir = true;
                for (BlockState layer : layers) {
                    if (layer != null && !layer.isAir()) {
                        allAir = false;
                        break;
                    }
                }
                if (!voidDimension && allAir) {
                    voidDimension = true;
                    voidReason = "flat_generator_all_air_layers";
                }
            } catch (Throwable t) {
                parseErrors.add(new ParseErrorRecord(null, null, null, "flat_settings_inspect", BiomeFeatureAnalyzer.describeError(t)));
            }
        }

        Integer minY = null;
        Integer genHeight = null;
        Integer seaLevel = null;
        try {
            minY = generator.getMinY();
            genHeight = generator.getGenDepth();
            seaLevel = generator.getSeaLevel();
        } catch (Throwable t) {
            parseErrors.add(new ParseErrorRecord(null, null, null, "generator_bounds", BiomeFeatureAnalyzer.describeError(t)));
        }

        List<BiomeEntry> sortedBiomes = collectSortedBiomes(generator, parseErrors);

        Map<String, OreAggregate> standardOres = new TreeMap<>();
        Map<String, OreAggregate> suspectedOres = new TreeMap<>();
        Map<String, BiomeSummary> biomeSummaries = new TreeMap<>();
        Map<SourceGroupKey, FeatureAggregate> allFeatureAggregates = new LinkedHashMap<>();
        Set<String> distinctPlacedFeatureIds = new LinkedHashSet<>();

        GenerationStep.Decoration[] decorationSteps = GenerationStep.Decoration.values();

        for (BiomeEntry biomeEntry : sortedBiomes) {
            String biomeId = biomeEntry.id();
            BiomeSummary biomeSummary = biomeSummaries.computeIfAbsent(biomeId, k -> new BiomeSummary());

            List<HolderSet<PlacedFeature>> featuresByStep;
            try {
                featuresByStep = generator.getBiomeGenerationSettings(biomeEntry.holder()).features();
            } catch (Throwable t) {
                parseErrors.add(new ParseErrorRecord(biomeId, null, null, "biome_generation_settings", BiomeFeatureAnalyzer.describeError(t)));
                continue;
            }

            for (int stepIdx = 0; stepIdx < featuresByStep.size(); stepIdx++) {
                final int stepOrdinal = stepIdx;
                String stepName = stepOrdinal < decorationSteps.length
                        ? decorationSteps[stepOrdinal].name()
                        : "STEP_" + stepOrdinal;

                HolderSet<PlacedFeature> stepHolderSet = featuresByStep.get(stepIdx);
                if (stepHolderSet == null) continue;

                for (Holder<PlacedFeature> placedHolder : stepHolderSet) {
                    String placedIdHint = analyzer.safePlacedFeatureId(placedHolder);
                    try {
                        if (analyzer.isForeignAssociatedVein(placedHolder, dimId)) continue;
                        PlacedFeatureAnalysis analysis = analyzer.analyzePlacedFeature(placedHolder);
                        distinctPlacedFeatureIds.add(analysis.placedFeatureId());

                        for (String err : analysis.errors()) {
                            String errKey = analysis.placedFeatureId() + "|" + stepName + "|" + err;
                            if (reportedFeatureErrorKeys.add(errKey)) {
                                parseErrors.add(new ParseErrorRecord(biomeId, stepName, analysis.placedFeatureId(), "feature_parse", err));
                            }
                        }

                        SourceGroupKey groupKey = new SourceGroupKey(
                                stepOrdinal,
                                stepName,
                                analysis.placedFeatureId(),
                                analysis.configuredFeatureId()
                        );

                        FeatureAggregate featureAgg = allFeatureAggregates.computeIfAbsent(
                                groupKey,
                                k -> new FeatureAggregate(analysis, stepOrdinal, stepName)
                        );
                        featureAgg.biomes.add(biomeId);

                        if (allFeatures) {
                            biomeSummary.featuresByStep
                                    .computeIfAbsent(stepName, k -> new ArrayList<>())
                                    .add(analysis);
                        }

                        boolean featureHasOreOrSuspected = false;
                        for (Block block : analysis.blocks()) {
                            OreClassification cls = analyzer.classifyBlock(block);
                            if (cls.inCOresTag()) {
                                featureHasOreOrSuspected = true;
                                biomeSummary.oreBlocks.add(cls.blockId());
                                standardOres.computeIfAbsent(cls.blockId(), k -> new OreAggregate(cls))
                                        .recordSource(groupKey, analysis, stepName, biomeId);
                            } else if (cls.suspectedOre()) {
                                featureHasOreOrSuspected = true;
                                biomeSummary.suspectedOreBlocks.add(cls.blockId());
                                suspectedOres.computeIfAbsent(cls.blockId(), k -> new OreAggregate(cls))
                                        .recordSource(groupKey, analysis, stepName, biomeId);
                            }
                        }

                        if (featureHasOreOrSuspected) {
                            biomeSummary.oreFeatures.add(analysis.placedFeatureId());
                        }
                    } catch (Throwable t) {
                        parseErrors.add(new ParseErrorRecord(biomeId, stepName, placedIdHint, "placed_feature", BiomeFeatureAnalyzer.describeError(t)));
                    }
                }
            }
        }

        DimensionReportData reportData = new DimensionReportData(
                dimIdStr,
                dimensionTypeId,
                chunkGeneratorId,
                biomeSourceId,
                noiseSettingsId,
                defaultBlockId,
                finalDensityMax,
                minY,
                genHeight,
                seaLevel,
                voidDimension,
                voidReason,
                allFeatures,
                sortedBiomes.size(),
                distinctPlacedFeatureIds.size(),
                standardOres,
                suspectedOres,
                biomeSummaries,
                allFeatureAggregates,
                parseErrors
        );

        Path outputFile = WorldgenReportWriter.writeDimensionReport(outputDir, dimId, reportData, analyzer.classifier());

        return new DimensionDumpResult(
                dimIdStr,
                outputFile,
                chunkGeneratorId,
                voidDimension,
                voidReason,
                sortedBiomes.size(),
                distinctPlacedFeatureIds.size(),
                standardOres.size(),
                suspectedOres.size(),
                parseErrors.size(),
                null
        );
    }

    private static List<BiomeEntry> collectSortedBiomes(ChunkGenerator generator, List<ParseErrorRecord> parseErrors) {
        List<BiomeEntry> sortedBiomes = new ArrayList<>();
        try {
            BiomeSource biomeSource = generator.getBiomeSource();
            if (biomeSource != null) {
                Set<Holder<Biome>> possibleBiomes = biomeSource.possibleBiomes();
                int inlineBiomeSeq = 0;
                for (Holder<Biome> biomeHolder : possibleBiomes) {
                    if (biomeHolder == null) continue;
                    String biomeId = biomeHolder.unwrapKey()
                            .map(k -> k.location().toString())
                            .orElse("<inline_biome#" + (++inlineBiomeSeq) + ">");
                    sortedBiomes.add(new BiomeEntry(biomeId, biomeHolder));
                }
                sortedBiomes.sort(Comparator.comparing(BiomeEntry::id));
            }
        } catch (Throwable t) {
            parseErrors.add(new ParseErrorRecord(null, null, null, "possible_biomes", BiomeFeatureAnalyzer.describeError(t)));
        }
        return sortedBiomes;
    }

    private static String resolveChunkGeneratorId(ChunkGenerator generator) {
        try {
            Optional<? extends ResourceKey<?>> key = generator.getTypeNameForDataFixer();
            if (key.isPresent()) {
                return key.get().location().toString();
            }
        } catch (Throwable ignored) {
        }
        return generator.getClass().getName();
    }
}
