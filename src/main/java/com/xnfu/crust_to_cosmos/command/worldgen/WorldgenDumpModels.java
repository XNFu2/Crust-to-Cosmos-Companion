package com.xnfu.crust_to_cosmos.command.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Data models, aggregators, and public result records for worldgen dumps.
 */
public final class WorldgenDumpModels {
    private WorldgenDumpModels() {
    }

    record BiomeEntry(String id, Holder<Biome> holder) {
    }

    record OreClassification(
            String blockId,
            boolean inCOresTag,
            boolean blockInCOresTag,
            boolean itemInCOresTag,
            boolean suspectedOre,
            @Nullable String matchedKeyword
    ) {
    }

    record PlacedFeatureAnalysis(
            String placedFeatureId,
            String configuredFeatureId,
            String featureTypeId,
            Set<Block> blocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> placementSummary,
            List<String> errors
    ) {
    }

    record SourceGroupKey(
            int stepOrdinal,
            String step,
            String placedFeatureId,
            String configuredFeatureId
    ) implements Comparable<SourceGroupKey> {
        @Override
        public int compareTo(SourceGroupKey o) {
            int c = Integer.compare(this.stepOrdinal, o.stepOrdinal);
            if (c != 0) return c;
            c = this.placedFeatureId.compareTo(o.placedFeatureId);
            if (c != 0) return c;
            return this.configuredFeatureId.compareTo(o.configuredFeatureId);
        }
    }

    static final class SourceAggregate {
        final PlacedFeatureAnalysis analysis;
        final String step;
        final Set<String> biomes = new TreeSet<>();

        SourceAggregate(PlacedFeatureAnalysis analysis, String step) {
            this.analysis = analysis;
            this.step = step;
        }

        JsonObject toJson(String forBlockId) {
            JsonObject obj = new JsonObject();
            obj.addProperty("placed_feature", analysis.placedFeatureId());
            obj.addProperty("configured_feature", analysis.configuredFeatureId());
            obj.addProperty("feature_type", analysis.featureTypeId());
            obj.addProperty("step", step);

            Set<Integer> veinSizes = analysis.veinSizesByBlock().get(forBlockId);
            if (veinSizes != null && !veinSizes.isEmpty()) {
                if (veinSizes.size() == 1) {
                    obj.addProperty("vein_size", veinSizes.iterator().next());
                } else {
                    JsonArray arr = new JsonArray();
                    for (Integer sz : veinSizes) arr.add(sz);
                    obj.add("vein_sizes", arr);
                }
            }

            Set<String> targets = analysis.replaceTargetsByBlock().get(forBlockId);
            if (targets != null && !targets.isEmpty()) {
                obj.add("replace_targets", toJsonArray(targets));
            }
            obj.add("biomes", toJsonArray(biomes));
            obj.add("placement_summary", toJsonArray(analysis.placementSummary()));
            return obj;
        }
    }

    static final class OreAggregate {
        final OreClassification classification;
        final Map<SourceGroupKey, SourceAggregate> sources = new TreeMap<>();

        OreAggregate(OreClassification classification) {
            this.classification = classification;
        }

        void recordSource(SourceGroupKey key, PlacedFeatureAnalysis analysis, String step, String biomeId) {
            sources.computeIfAbsent(key, k -> new SourceAggregate(analysis, step)).biomes.add(biomeId);
        }

        JsonObject toJson(boolean suspectedView) {
            JsonObject obj = new JsonObject();
            obj.addProperty("block", classification.blockId());
            if (suspectedView) {
                obj.addProperty("suspected_ore", true);
                obj.addProperty("in_c_ores_tag", false);
                obj.addProperty("reason", "keyword_match_not_in_c_ores");
                if (classification.matchedKeyword() != null) {
                    obj.addProperty("matched_keyword", classification.matchedKeyword());
                }
            } else {
                obj.addProperty("in_c_ores_tag", true);
                obj.addProperty("block_in_c_ores_tag", classification.blockInCOresTag());
                obj.addProperty("item_in_c_ores_tag", classification.itemInCOresTag());
            }
            JsonArray srcArr = new JsonArray();
            for (SourceAggregate src : sources.values()) {
                srcArr.add(src.toJson(classification.blockId()));
            }
            obj.add("sources", srcArr);
            return obj;
        }
    }

    static final class FeatureAggregate {
        final PlacedFeatureAnalysis analysis;
        final int stepOrdinal;
        final String step;
        final Set<String> biomes = new TreeSet<>();

        FeatureAggregate(PlacedFeatureAnalysis analysis, int stepOrdinal, String step) {
            this.analysis = analysis;
            this.stepOrdinal = stepOrdinal;
            this.step = step;
        }

        JsonObject toJson(OreCandidateClassifier classifier) {
            JsonObject obj = new JsonObject();
            obj.addProperty("placed_feature", analysis.placedFeatureId());
            obj.addProperty("configured_feature", analysis.configuredFeatureId());
            obj.addProperty("feature_type", analysis.featureTypeId());
            obj.addProperty("step", step);

            if (!analysis.veinSizesByBlock().isEmpty()) {
                Set<Integer> distinctSizes = new TreeSet<>();
                for (Set<Integer> s : analysis.veinSizesByBlock().values()) {
                    distinctSizes.addAll(s);
                }
                if (distinctSizes.size() == 1) {
                    obj.addProperty("vein_size", distinctSizes.iterator().next());
                } else if (distinctSizes.size() > 1) {
                    JsonArray arr = new JsonArray();
                    for (Integer sz : distinctSizes) arr.add(sz);
                    obj.add("vein_sizes", arr);
                }
            }

            Set<String> allBlockIds = new TreeSet<>();
            Set<String> oreBlockIds = new TreeSet<>();
            Set<String> suspectedBlockIds = new TreeSet<>();
            for (Block b : analysis.blocks()) {
                OreClassification cls = classifier.classifyBlock(b);
                allBlockIds.add(cls.blockId());
                if (cls.inCOresTag()) {
                    oreBlockIds.add(cls.blockId());
                } else if (cls.suspectedOre()) {
                    suspectedBlockIds.add(cls.blockId());
                }
            }

            obj.add("blocks", toJsonArray(allBlockIds));
            if (!oreBlockIds.isEmpty()) {
                obj.add("ore_blocks", toJsonArray(oreBlockIds));
            }
            if (!suspectedBlockIds.isEmpty()) {
                obj.add("suspected_ore_blocks", toJsonArray(suspectedBlockIds));
            }
            obj.add("biomes", toJsonArray(biomes));
            obj.add("placement_summary", toJsonArray(analysis.placementSummary()));
            return obj;
        }
    }

    static final class BiomeSummary {
        final Set<String> oreBlocks = new TreeSet<>();
        final Set<String> suspectedOreBlocks = new TreeSet<>();
        final Set<String> oreFeatures = new TreeSet<>();
        final Map<String, List<PlacedFeatureAnalysis>> featuresByStep = new LinkedHashMap<>();

        JsonObject toJson(boolean allFeatures, OreCandidateClassifier classifier) {
            JsonObject obj = new JsonObject();
            obj.add("ore_blocks", toJsonArray(oreBlocks));
            obj.add("suspected_ore_blocks", toJsonArray(suspectedOreBlocks));
            obj.add("ore_features", toJsonArray(oreFeatures));

            if (allFeatures) {
                JsonObject stepsObj = new JsonObject();
                for (Map.Entry<String, List<PlacedFeatureAnalysis>> entry : featuresByStep.entrySet()) {
                    JsonArray arr = new JsonArray();
                    for (PlacedFeatureAnalysis pf : entry.getValue()) {
                        JsonObject fObj = new JsonObject();
                        fObj.addProperty("placed_feature", pf.placedFeatureId());
                        fObj.addProperty("configured_feature", pf.configuredFeatureId());
                        fObj.addProperty("feature_type", pf.featureTypeId());
                        Set<String> blockIds = new TreeSet<>();
                        for (Block b : pf.blocks()) {
                            blockIds.add(classifier.classifyBlock(b).blockId());
                        }
                        fObj.add("blocks", toJsonArray(blockIds));
                        fObj.add("placement_summary", toJsonArray(pf.placementSummary()));
                        arr.add(fObj);
                    }
                    stepsObj.add(entry.getKey(), arr);
                }
                obj.add("features_by_step", stepsObj);
            }
            return obj;
        }
    }

    record ParseErrorRecord(
            @Nullable String biome,
            @Nullable String step,
            @Nullable String placedFeature,
            String stage,
            String error
    ) {
        JsonObject toJson() {
            JsonObject obj = new JsonObject();
            if (biome != null) obj.addProperty("biome", biome);
            if (step != null) obj.addProperty("step", step);
            if (placedFeature != null) obj.addProperty("placed_feature", placedFeature);
            obj.addProperty("stage", stage);
            obj.addProperty("error", error);
            return obj;
        }
    }

    record DimensionReportData(
            String dimensionId,
            String dimensionTypeId,
            String chunkGeneratorId,
            String biomeSourceId,
            @Nullable String noiseSettingsId,
            @Nullable String defaultBlockId,
            @Nullable Double finalDensityMax,
            @Nullable Integer minY,
            @Nullable Integer genHeight,
            @Nullable Integer seaLevel,
            boolean voidDimension,
            @Nullable String voidReason,
            boolean allFeatures,
            int biomeCount,
            int placedFeatureCount,
            Map<String, OreAggregate> standardOres,
            Map<String, OreAggregate> suspectedOres,
            Map<String, BiomeSummary> biomeSummaries,
            Map<SourceGroupKey, FeatureAggregate> allFeatureAggregates,
            List<ParseErrorRecord> parseErrors
    ) {
    }

    static JsonArray toJsonArray(Iterable<String> strings) {
        JsonArray arr = new JsonArray();
        for (String s : strings) {
            arr.add(s);
        }
        return arr;
    }

    public record DimensionDumpResult(
            String dimensionId,
            @Nullable Path outputFile,
            String chunkGenerator,
            boolean voidDimension,
            @Nullable String voidReason,
            int biomeCount,
            int placedFeatureCount,
            int oreBlockCount,
            int suspectedOreBlockCount,
            int parseErrorCount,
            @Nullable String fatalError
    ) {
        public boolean isFailed() {
            return fatalError != null;
        }

        public static DimensionDumpResult failed(String dimensionId, String error) {
            return new DimensionDumpResult(dimensionId, null, "<error>", false, null, 0, 0, 0, 0, 1, error);
        }
    }

    public record AllDimensionsDumpResult(
            Path outputDirectory,
            Path indexFile,
            List<DimensionDumpResult> dimensions
    ) {
    }
}
