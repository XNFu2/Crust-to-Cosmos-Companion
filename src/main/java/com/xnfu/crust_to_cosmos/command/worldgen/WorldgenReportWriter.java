package com.xnfu.crust_to_cosmos.command.worldgen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.BiomeSummary;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.DimensionDumpResult;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.DimensionReportData;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.FeatureAggregate;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.OreAggregate;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.ParseErrorRecord;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Formats and writes per-dimension and index JSON reports for worldgen dumps.
 */
final class WorldgenReportWriter {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private WorldgenReportWriter() {
    }

    static Path writeDimensionReport(
            Path outputDir,
            ResourceLocation dimId,
            DimensionReportData data,
            OreCandidateClassifier classifier
    ) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("dimension", data.dimensionId());
        root.addProperty("dimension_type", data.dimensionTypeId());
        root.addProperty("chunk_generator", data.chunkGeneratorId());
        root.addProperty("biome_source", data.biomeSourceId());
        if (data.noiseSettingsId() != null) {
            root.addProperty("noise_settings", data.noiseSettingsId());
        }
        if (data.defaultBlockId() != null) {
            root.addProperty("default_block", data.defaultBlockId());
        }
        if (data.finalDensityMax() != null) {
            root.addProperty("final_density_max", data.finalDensityMax());
        }
        if (data.minY() != null) {
            root.addProperty("min_y", data.minY());
        }
        if (data.genHeight() != null) {
            root.addProperty("height", data.genHeight());
        }
        if (data.seaLevel() != null) {
            root.addProperty("sea_level", data.seaLevel());
        }
        root.addProperty("void_dimension", data.voidDimension());
        if (data.voidReason() != null) {
            root.addProperty("void_reason", data.voidReason());
        }
        root.addProperty("all_features_included", data.allFeatures());
        root.addProperty("biome_count", data.biomeCount());
        root.addProperty("placed_feature_count", data.placedFeatureCount());
        root.addProperty("ore_block_count", data.standardOres().size());
        root.addProperty("suspected_ore_block_count", data.suspectedOres().size());
        root.addProperty("parse_error_count", data.parseErrors().size());

        // 1. Ores view (reverse lookup: block -> sources -> biomes)
        JsonArray oresArray = new JsonArray();
        for (OreAggregate agg : data.standardOres().values()) {
            oresArray.add(agg.toJson(false));
        }
        root.add("ores", oresArray);

        // 2. Suspected ores view (keyword matches without #c:ores)
        JsonArray suspectedArray = new JsonArray();
        for (OreAggregate agg : data.suspectedOres().values()) {
            suspectedArray.add(agg.toJson(true));
        }
        root.add("suspected_ores", suspectedArray);

        // 3. Biomes view (forward lookup: biome -> ore_blocks, ore_features, [features_by_step])
        JsonObject biomesObj = new JsonObject();
        for (Map.Entry<String, BiomeSummary> entry : data.biomeSummaries().entrySet()) {
            biomesObj.add(entry.getKey(), entry.getValue().toJson(data.allFeatures(), classifier));
        }
        root.add("biomes", biomesObj);

        // 4. Optional full feature dump when all_features = true (sorted by GenerationStep ordinal)
        if (data.allFeatures()) {
            JsonArray allFeaturesArray = new JsonArray();
            List<FeatureAggregate> sortedFeatures = new ArrayList<>(data.allFeatureAggregates().values());
            sortedFeatures.sort(Comparator.comparingInt((FeatureAggregate fa) -> fa.stepOrdinal)
                    .thenComparing(fa -> fa.analysis.placedFeatureId())
                    .thenComparing(fa -> fa.analysis.configuredFeatureId()));
            for (FeatureAggregate fa : sortedFeatures) {
                allFeaturesArray.add(fa.toJson(classifier));
            }
            root.add("all_features", allFeaturesArray);
        }

        // 5. Parse errors (always present for transparent verification)
        JsonArray errorsArray = new JsonArray();
        for (ParseErrorRecord err : data.parseErrors()) {
            errorsArray.add(err.toJson());
        }
        root.add("parse_errors", errorsArray);

        Path outputFile = outputDir.resolve(WorldgenDumpService.dimensionSlug(dimId) + ".json");
        Files.writeString(outputFile, GSON.toJson(root), StandardCharsets.UTF_8);
        return outputFile;
    }

    static Path writeIndexReport(
            Path outputDir,
            boolean allFeatures,
            List<DimensionDumpResult> results
    ) throws IOException {
        JsonArray indexDimensions = new JsonArray();
        for (DimensionDumpResult res : results) {
            JsonObject entry = new JsonObject();
            entry.addProperty("dimension", res.dimensionId());
            if (res.isFailed()) {
                entry.addProperty("failed", true);
                entry.addProperty("error", res.fatalError());
            } else {
                entry.addProperty("file", res.outputFile().getFileName().toString());
                entry.addProperty("chunk_generator", res.chunkGenerator());
                entry.addProperty("void_dimension", res.voidDimension());
                if (res.voidReason() != null) {
                    entry.addProperty("void_reason", res.voidReason());
                }
                entry.addProperty("biome_count", res.biomeCount());
                entry.addProperty("placed_feature_count", res.placedFeatureCount());
                entry.addProperty("ore_block_count", res.oreBlockCount());
                entry.addProperty("suspected_ore_block_count", res.suspectedOreBlockCount());
                entry.addProperty("parse_error_count", res.parseErrorCount());
            }
            indexDimensions.add(entry);
        }

        JsonObject indexRoot = new JsonObject();
        indexRoot.addProperty("dimension_count", results.size());
        indexRoot.addProperty("all_features_included", allFeatures);
        indexRoot.add("dimensions", indexDimensions);

        Path indexFile = outputDir.resolve("_index.json");
        Files.writeString(indexFile, GSON.toJson(indexRoot), StandardCharsets.UTF_8);
        return indexFile;
    }
}
