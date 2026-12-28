package com.xnfu.crust_to_cosmos.command.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.OreClassification;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.PlacedFeatureAnalysis;
import com.xnfu.crust_to_cosmos.feature.worldgen.IgAssociatedVeinConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GeodeBlockSettings;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.BlockStateConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.DeltaFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.GeodeConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.MultifaceGrowthConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.ReplaceBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RootSystemConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.VegetationPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Per-run feature, block-state provider, rule-test, and placement-modifier analyzer
 * with identity caches for fast cross-dimension dumps.
 */
final class BiomeFeatureAnalyzer {
    private static final int MAX_FEATURE_RECURSION_DEPTH = 32;
    private static final int MAX_JSON_RECURSION_DEPTH = 48;
    private static final int MAX_MODIFIER_JSON_LENGTH = 160;

    private static final Set<String> IGNORED_JSON_KEYS = Set.of(
            "type",
            "predicate_type",
            "predicate",
            "block_predicate",
            "cannot_replace",
            "invalid_blocks",
            "can_be_placed_on",
            "allowed_placement",
            "replaceable",
            "whitelist",
            "blacklist",
            "filter",
            "target_block",
            "replace_block",
            "replaced_block",
            "valid_blocks",
            "can_grow_through",
            "muddy_roots_in",
            "placement",
            "if_true",
            "allowed_tree_position",
            "target_condition",
            "allowed_search_condition",
            "loot_table",
            "sound",
            "particle",
            "entity",
            "biome",
            "biomes",
            "dimension",
            "noise",
            "structure",
            "structures"
    );

    private static final Set<String> FEATURE_REF_KEYS = Set.of(
            "feature",
            "features",
            "default",
            "feature_true",
            "feature_false",
            "vegetation_feature",
            "tree_feature",
            "placed_feature",
            "configured_feature"
    );

    private final DynamicOps<JsonElement> registryOps;
    @Nullable
    private final Registry<PlacedFeature> placedFeatureRegistry;
    @Nullable
    private final Registry<ConfiguredFeature<?, ?>> configuredFeatureRegistry;
    private final OreCandidateClassifier classifier = new OreCandidateClassifier();

    private final IdentityHashMap<PlacedFeature, PlacedFeatureAnalysis> placedCache = new IdentityHashMap<>();
    private final IdentityHashMap<PlacedFeature, String> inlinePlacedIds = new IdentityHashMap<>();
    private final IdentityHashMap<ConfiguredFeature<?, ?>, String> inlineConfiguredIds = new IdentityHashMap<>();
    private int nextInlinePlacedSeq = 0;
    private int nextInlineConfiguredSeq = 0;

    BiomeFeatureAnalyzer(RegistryAccess registryAccess) {
        this.registryOps = registryAccess.createSerializationContext(JsonOps.INSTANCE);
        this.placedFeatureRegistry = registryAccess.registry(Registries.PLACED_FEATURE).orElse(null);
        this.configuredFeatureRegistry = registryAccess.registry(Registries.CONFIGURED_FEATURE).orElse(null);
    }

    OreCandidateClassifier classifier() {
        return classifier;
    }

    OreClassification classifyBlock(Block block) {
        return classifier.classifyBlock(block);
    }

    String resolveBiomeSourceId(@Nullable BiomeSource biomeSource) {
        if (biomeSource == null) return "<null>";
        try {
            var encoded = BiomeSource.CODEC.encodeStart(registryOps, biomeSource);
            if (encoded.result().isPresent()) {
                JsonElement el = encoded.result().get();
                if (el.isJsonObject() && el.getAsJsonObject().has("type")) {
                    return el.getAsJsonObject().get("type").getAsString();
                }
            }
        } catch (Throwable ignored) {
        }
        return biomeSource.getClass().getSimpleName();
    }

    String safePlacedFeatureId(@Nullable Holder<PlacedFeature> holder) {
        if (holder == null) return "<null>";
        Optional<ResourceKey<PlacedFeature>> key = holder.unwrapKey();
        if (key.isPresent()) {
            return key.get().location().toString();
        }
        try {
            if (holder.isBound()) {
                return getInlinePlacedFeatureId(holder.value());
            }
        } catch (Throwable ignored) {
        }
        return "<unbound_placed_feature>";
    }

    static String describeError(Throwable t) {
        String msg = t.getMessage();
        return msg == null || msg.isBlank()
                ? t.getClass().getSimpleName()
                : t.getClass().getSimpleName() + ": " + msg;
    }

    private String getInlinePlacedFeatureId(PlacedFeature pf) {
        return inlinePlacedIds.computeIfAbsent(pf, k -> "<inline_placed#" + (++nextInlinePlacedSeq) + ">");
    }

    private String getInlineConfiguredFeatureId(ConfiguredFeature<?, ?> cf) {
        return inlineConfiguredIds.computeIfAbsent(cf, k -> {
            ResourceLocation featType = BuiltInRegistries.FEATURE.getKey(cf.feature());
            String suffix = featType != null ? ":" + featType : "";
            return "<inline_configured#" + (++nextInlineConfiguredSeq) + suffix + ">";
        });
    }

    // A biome may be reused in other dimensions. Check before consulting the shared placement cache.
    boolean isForeignAssociatedVein(@Nullable Holder<PlacedFeature> placedHolder, ResourceLocation dimension) {
        if (placedHolder == null || !placedHolder.isBound()) return false;
        var configured = placedHolder.value().feature();
        return configured != null && configured.isBound()
                && configured.value().config() instanceof IgAssociatedVeinConfig vein
                && !vein.dimension().equals(dimension);
    }

    PlacedFeatureAnalysis analyzePlacedFeature(@Nullable Holder<PlacedFeature> placedHolder) {
        if (placedHolder == null || !placedHolder.isBound()) {
            String id = placedHolder != null
                    ? placedHolder.unwrapKey().map(k -> k.location().toString()).orElse("<unbound_placed_feature>")
                    : "<null_placed_feature>";
            return new PlacedFeatureAnalysis(
                    id,
                    "<unbound>",
                    "<unknown>",
                    Collections.emptySet(),
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    Collections.emptyList(),
                    List.of("PlacedFeature holder is null or not bound")
            );
        }

        PlacedFeature pf = placedHolder.value();
        PlacedFeatureAnalysis cached = placedCache.get(pf);
        if (cached != null) {
            Optional<ResourceKey<PlacedFeature>> keyOpt = placedHolder.unwrapKey();
            if (keyOpt.isEmpty() || cached.placedFeatureId().equals(keyOpt.get().location().toString())) {
                return cached;
            }
            return new PlacedFeatureAnalysis(
                    keyOpt.get().location().toString(),
                    cached.configuredFeatureId(),
                    cached.featureTypeId(),
                    cached.blocks(),
                    cached.replaceTargetsByBlock(),
                    cached.veinSizesByBlock(),
                    cached.placementSummary(),
                    cached.errors()
            );
        }

        String placedId = placedHolder.unwrapKey()
                .map(k -> k.location().toString())
                .orElseGet(() -> getInlinePlacedFeatureId(pf));

        Holder<ConfiguredFeature<?, ?>> cfHolder = pf.feature();
        String configuredId;
        String featureTypeId = "<unknown>";

        Set<Block> blocks = new LinkedHashSet<>();
        Map<String, Set<String>> replaceTargetsByBlock = new TreeMap<>();
        Map<String, Set<Integer>> veinSizesByBlock = new TreeMap<>();
        List<String> errors = new ArrayList<>();

        if (cfHolder == null || !cfHolder.isBound()) {
            configuredId = cfHolder != null && cfHolder.unwrapKey().isPresent()
                    ? cfHolder.unwrapKey().get().location().toString()
                    : "<unbound_configured_feature>";
            errors.add("ConfiguredFeature holder is not bound");
        } else {
            ConfiguredFeature<?, ?> cf = cfHolder.value();
            configuredId = cfHolder.unwrapKey()
                    .map(k -> k.location().toString())
                    .orElseGet(() -> getInlineConfiguredFeatureId(cf));
            ResourceLocation typeKey = BuiltInRegistries.FEATURE.getKey(cf.feature());
            if (typeKey != null) {
                featureTypeId = typeKey.toString();
            }

            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            visited.add(pf);
            extractFromConfiguredFeature(cf, blocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, 0);
        }

        List<String> placementSummary = summarizePlacementModifiers(pf.placement(), errors);

        PlacedFeatureAnalysis analysis = new PlacedFeatureAnalysis(
                placedId,
                configuredId,
                featureTypeId,
                Collections.unmodifiableSet(blocks),
                replaceTargetsByBlock,
                veinSizesByBlock,
                Collections.unmodifiableList(placementSummary),
                Collections.unmodifiableList(errors)
        );
        placedCache.put(pf, analysis);
        return analysis;
    }

    private void extractFromPlacedFeatureHolder(
            @Nullable Holder<PlacedFeature> holder,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> errors,
            Set<Object> visited,
            int depth
    ) {
        if (holder == null) return;
        if (!holder.isBound()) {
            String id = holder.unwrapKey().map(k -> k.location().toString()).orElse("<unbound>");
            errors.add("unbound_child_placed_feature: " + id);
            return;
        }
        if (depth > MAX_FEATURE_RECURSION_DEPTH) {
            errors.add("feature_recursion_depth_exceeded (max=" + MAX_FEATURE_RECURSION_DEPTH + ")");
            return;
        }
        PlacedFeature pf = holder.value();
        if (!visited.add(pf)) {
            return;
        }
        Holder<ConfiguredFeature<?, ?>> cfHolder = pf.feature();
        if (cfHolder == null || !cfHolder.isBound()) {
            String id = cfHolder != null && cfHolder.unwrapKey().isPresent()
                    ? cfHolder.unwrapKey().get().location().toString()
                    : "<unbound>";
            errors.add("unbound_child_configured_feature: " + id);
            return;
        }
        extractFromConfiguredFeature(cfHolder.value(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
    }

    private void extractFromConfiguredFeature(
            ConfiguredFeature<?, ?> cf,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> errors,
            Set<Object> visited,
            int depth
    ) {
        if (cf == null) return;
        if (depth > MAX_FEATURE_RECURSION_DEPTH) {
            errors.add("feature_recursion_depth_exceeded (max=" + MAX_FEATURE_RECURSION_DEPTH + ")");
            return;
        }
        if (!visited.add(cf)) {
            return;
        }

        FeatureConfiguration config = cf.config();

        // Layer 1: Direct inspection of known configurations
        try {
            if (config instanceof IgAssociatedVeinConfig vein) {
                vein.forEachTarget((host, ore) -> {
                    outBlocks.add(ore);
                    String id = OreCandidateClassifier.blockIdString(ore);
                    replaceTargetsByBlock.computeIfAbsent(id, k -> new TreeSet<>())
                            .add(OreCandidateClassifier.blockIdString(host));
                    veinSizesByBlock.computeIfAbsent(id, k -> new TreeSet<>()).add(vein.size());
                });
                return; // The generic JSON scanner would also report host blocks as outputs.
            }
            if (config instanceof OreConfiguration oreCfg) {
                for (OreConfiguration.TargetBlockState tbs : oreCfg.targetStates) {
                    addTargetBlockState(tbs, oreCfg.size, outBlocks, replaceTargetsByBlock, veinSizesByBlock);
                }
            } else if (config instanceof ReplaceBlockConfiguration replaceCfg) {
                for (OreConfiguration.TargetBlockState tbs : replaceCfg.targetStates) {
                    addTargetBlockState(tbs, null, outBlocks, replaceTargetsByBlock, veinSizesByBlock);
                }
            } else if (config instanceof GeodeConfiguration geodeCfg) {
                GeodeBlockSettings gs = geodeCfg.geodeBlockSettings;
                extractFromBlockStateProvider(gs.fillingProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromBlockStateProvider(gs.innerLayerProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromBlockStateProvider(gs.alternateInnerLayerProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromBlockStateProvider(gs.middleLayerProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromBlockStateProvider(gs.outerLayerProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                if (gs.innerPlacements != null) {
                    for (BlockState state : gs.innerPlacements) {
                        addBlockState(state, outBlocks);
                    }
                }
            } else if (config instanceof RandomFeatureConfiguration randomCfg) {
                for (WeightedPlacedFeature wpf : randomCfg.features) {
                    extractFromPlacedFeatureHolder(wpf.feature, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
                }
                extractFromPlacedFeatureHolder(randomCfg.defaultFeature, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
            } else if (config instanceof SimpleRandomFeatureConfiguration simpleRandomCfg) {
                for (Holder<PlacedFeature> child : simpleRandomCfg.features) {
                    extractFromPlacedFeatureHolder(child, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
                }
            } else if (config instanceof RandomBooleanFeatureConfiguration boolCfg) {
                extractFromPlacedFeatureHolder(boolCfg.featureTrue, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
                extractFromPlacedFeatureHolder(boolCfg.featureFalse, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
            } else if (config instanceof RandomPatchConfiguration patchCfg) {
                extractFromPlacedFeatureHolder(patchCfg.feature(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
            } else if (config instanceof VegetationPatchConfiguration vegCfg) {
                extractFromBlockStateProvider(vegCfg.groundState, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromPlacedFeatureHolder(vegCfg.vegetationFeature, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
            } else if (config instanceof RootSystemConfiguration rootCfg) {
                extractFromBlockStateProvider(rootCfg.rootStateProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromBlockStateProvider(rootCfg.hangingRootStateProvider, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                extractFromPlacedFeatureHolder(rootCfg.treeFeature, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
            } else if (config instanceof SimpleBlockConfiguration simpleBlockCfg) {
                extractFromBlockStateProvider(simpleBlockCfg.toPlace(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
            } else if (config instanceof BlockStateConfiguration blockStateCfg) {
                addBlockState(blockStateCfg.state, outBlocks);
            } else if (config instanceof DeltaFeatureConfiguration deltaCfg) {
                addBlockState(deltaCfg.contents(), outBlocks);
                addBlockState(deltaCfg.rim(), outBlocks);
            } else if (config instanceof BlockColumnConfiguration columnCfg) {
                for (BlockColumnConfiguration.Layer layer : columnCfg.layers()) {
                    extractFromBlockStateProvider(layer.state(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth);
                }
            } else if (config instanceof MultifaceGrowthConfiguration multifaceCfg) {
                addBlock(multifaceCfg.placeBlock, outBlocks);
            }
        } catch (Throwable t) {
            errors.add("direct_config_parse(" + config.getClass().getSimpleName() + "): " + describeError(t));
        }

        // Follow any nested ConfiguredFeatures exposed by FeatureConfiguration#getFeatures()
        try {
            config.getFeatures().forEach(nested -> {
                if (nested != null && nested != cf) {
                    extractFromConfiguredFeature(nested, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth + 1);
                }
            });
        } catch (Throwable t) {
            errors.add("nested_getFeatures: " + describeError(t));
        }

        // Layer 2: Universal Codec JSON fallback scan (covers modded custom FeatureConfigurations & named child feature references)
        try {
            var encoded = ConfiguredFeature.DIRECT_CODEC.encodeStart(registryOps, cf);
            if (encoded.result().isPresent()) {
                scanJsonForBlocks(encoded.result().get(), null, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, depth, 0);
            } else if (encoded.error().isPresent()) {
                errors.add("codec_encode: " + encoded.error().get().message());
            }
        } catch (Throwable t) {
            errors.add("codec_encode_exception: " + describeError(t));
        }
    }

    private void addTargetBlockState(
            @Nullable OreConfiguration.TargetBlockState tbs,
            @Nullable Integer veinSize,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock
    ) {
        if (tbs == null || tbs.state == null) return;
        Block block = tbs.state.getBlock();
        if (OreCandidateClassifier.isAirBlock(block)) return;
        outBlocks.add(block);

        String blockId = OreCandidateClassifier.blockIdString(block);
        if (veinSize != null && veinSize > 0) {
            veinSizesByBlock.computeIfAbsent(blockId, k -> new TreeSet<>()).add(veinSize);
        }

        String targetDesc = summarizeRuleTest(tbs.target);
        if (targetDesc != null && !targetDesc.isBlank()) {
            replaceTargetsByBlock
                    .computeIfAbsent(blockId, k -> new TreeSet<>())
                    .add(targetDesc);
        }
    }

    private static void addBlockState(@Nullable BlockState state, Set<Block> outBlocks) {
        if (state != null) {
            addBlock(state.getBlock(), outBlocks);
        }
    }

    private static void addBlock(@Nullable Block block, Set<Block> outBlocks) {
        if (!OreCandidateClassifier.isAirBlock(block)) {
            outBlocks.add(block);
        }
    }

    private void extractFromBlockStateProvider(
            @Nullable BlockStateProvider provider,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> errors,
            Set<Object> visited,
            int featureDepth
    ) {
        if (provider == null) return;
        try {
            var encoded = BlockStateProvider.CODEC.encodeStart(registryOps, provider);
            if (encoded.result().isPresent()) {
                scanJsonForBlocks(encoded.result().get(), null, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth, 0);
            } else if (encoded.error().isPresent()) {
                errors.add("block_state_provider_encode: " + encoded.error().get().message());
            }
        } catch (Throwable t) {
            errors.add("block_state_provider_exception: " + describeError(t));
        }
    }

    private void scanJsonForBlocks(
            @Nullable JsonElement element,
            @Nullable String currentKey,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> errors,
            Set<Object> visited,
            int featureDepth,
            int jsonDepth
    ) {
        if (element == null || element.isJsonNull() || jsonDepth > MAX_JSON_RECURSION_DEPTH) {
            return;
        }

        if (element.isJsonPrimitive()) {
            JsonPrimitive prim = element.getAsJsonPrimitive();
            if (!prim.isString()) return;
            if (currentKey != null && IGNORED_JSON_KEYS.contains(currentKey)) return;

            String value = prim.getAsString();
            if (value.isEmpty() || value.startsWith("#") || !value.contains(":")) {
                return;
            }
            ResourceLocation rl = ResourceLocation.tryParse(value);
            if (rl == null) return;

            if (isFeatureReferenceKey(currentKey)) {
                tryExpandNamedFeatureReference(rl, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth);
                return;
            }

            if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                Block block = BuiltInRegistries.BLOCK.get(rl);
                addBlock(block, outBlocks);
                return;
            }

            tryExpandNamedFeatureReference(rl, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth);
            return;
        }

        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                scanJsonForBlocks(child, currentKey, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth, jsonDepth + 1);
            }
            return;
        }

        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();

            if (obj.has("predicate_type")) {
                return;
            }
            if (isBlockPredicateObject(obj)) {
                return;
            }

            boolean isTargetStatePair = obj.has("target") && (obj.has("state") || obj.has("state_provider"));

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String key = entry.getKey();
                if (IGNORED_JSON_KEYS.contains(key)) {
                    continue;
                }
                if (isTargetStatePair && "target".equals(key)) {
                    continue;
                }
                scanJsonForBlocks(entry.getValue(), key, outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth, jsonDepth + 1);
            }
        }
    }

    private void tryExpandNamedFeatureReference(
            ResourceLocation rl,
            Set<Block> outBlocks,
            Map<String, Set<String>> replaceTargetsByBlock,
            Map<String, Set<Integer>> veinSizesByBlock,
            List<String> errors,
            Set<Object> visited,
            int featureDepth
    ) {
        if (placedFeatureRegistry != null) {
            Optional<Holder.Reference<PlacedFeature>> placedRef = placedFeatureRegistry.getHolder(
                    ResourceKey.create(Registries.PLACED_FEATURE, rl));
            if (placedRef.isPresent()) {
                extractFromPlacedFeatureHolder(placedRef.get(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth + 1);
                return;
            }
        }
        if (configuredFeatureRegistry != null) {
            Optional<Holder.Reference<ConfiguredFeature<?, ?>>> cfRef = configuredFeatureRegistry.getHolder(
                    ResourceKey.create(Registries.CONFIGURED_FEATURE, rl));
            if (cfRef.isPresent()) {
                extractFromConfiguredFeature(cfRef.get().value(), outBlocks, replaceTargetsByBlock, veinSizesByBlock, errors, visited, featureDepth + 1);
            }
        }
    }

    private static boolean isFeatureReferenceKey(@Nullable String key) {
        if (key == null) return false;
        return FEATURE_REF_KEYS.contains(key) || key.endsWith("_feature") || key.endsWith("_features");
    }

    private static boolean isBlockPredicateObject(JsonObject obj) {
        if (!obj.has("type") || !obj.get("type").isJsonPrimitive() || obj.has("config")) {
            return false;
        }
        String type = obj.get("type").getAsString();
        ResourceLocation typeRl = ResourceLocation.tryParse(type);
        if (typeRl != null && BuiltInRegistries.BLOCK_PREDICATE_TYPE.containsKey(typeRl)) {
            return true;
        }
        return type.startsWith("minecraft:matching_")
                || type.equals("minecraft:would_survive")
                || type.equals("minecraft:has_sturdy_face")
                || type.equals("minecraft:inside_world_bounds")
                || type.equals("minecraft:solid")
                || type.equals("minecraft:replaceable")
                || type.equals("minecraft:unobstructed")
                || type.equals("minecraft:all_of")
                || type.equals("minecraft:any_of")
                || type.equals("minecraft:not")
                || type.equals("minecraft:true");
    }

    @Nullable
    private String summarizeRuleTest(@Nullable RuleTest ruleTest) {
        if (ruleTest == null) return null;
        try {
            var encoded = RuleTest.CODEC.encodeStart(registryOps, ruleTest);
            if (encoded.result().isPresent() && encoded.result().get().isJsonObject()) {
                JsonObject obj = encoded.result().get().getAsJsonObject();
                String predType = obj.has("predicate_type") ? obj.get("predicate_type").getAsString() : "";
                return switch (predType) {
                    case "minecraft:tag_match" -> "#" + getStringOrEmpty(obj, "tag");
                    case "minecraft:block_match" -> getStringOrEmpty(obj, "block");
                    case "minecraft:blockstate_match" -> "state:" + formatBlockStateJson(obj.get("block_state"));
                    case "minecraft:random_block_match" -> "random(" + getStringOrEmpty(obj, "block")
                            + ", p=" + formatPrimitive(obj.get("probability")) + ")";
                    case "minecraft:random_blockstate_match" -> "random(state:" + formatBlockStateJson(obj.get("block_state"))
                            + ", p=" + formatPrimitive(obj.get("probability")) + ")";
                    case "minecraft:always_true" -> "always_true";
                    default -> compactJson(obj, 120);
                };
            }
        } catch (Throwable ignored) {
        }
        return ruleTest.getClass().getSimpleName();
    }

    private List<String> summarizePlacementModifiers(List<PlacementModifier> modifiers, List<String> errors) {
        if (modifiers == null || modifiers.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> summaries = new ArrayList<>(modifiers.size());
        for (PlacementModifier modifier : modifiers) {
            if (modifier == null) continue;
            try {
                var encoded = PlacementModifier.CODEC.encodeStart(registryOps, modifier);
                if (encoded.result().isPresent() && encoded.result().get().isJsonObject()) {
                    summaries.add(formatPlacementModifierJson(encoded.result().get().getAsJsonObject()));
                } else {
                    summaries.add(fallbackPlacementModifierName(modifier));
                }
            } catch (Throwable t) {
                summaries.add(fallbackPlacementModifierName(modifier));
                errors.add("placement_modifier(" + modifier.getClass().getSimpleName() + "): " + describeError(t));
            }
        }
        return summaries;
    }

    private static String fallbackPlacementModifierName(PlacementModifier modifier) {
        try {
            ResourceLocation key = BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.getKey(modifier.type());
            if (key != null) {
                return key.toString();
            }
        } catch (Throwable ignored) {
        }
        return modifier.getClass().getSimpleName();
    }

    private static String formatPlacementModifierJson(JsonObject obj) {
        String type = getStringOrEmpty(obj, "type");
        return switch (type) {
            case "minecraft:count" -> "count=" + formatIntProvider(obj.get("count"));
            case "minecraft:count_on_every_layer" -> "count_on_every_layer=" + formatIntProvider(obj.get("count"));
            case "minecraft:rarity_filter" -> "rarity=1/" + formatPrimitive(obj.get("chance"));
            case "minecraft:height_range" -> "height_range=" + formatHeightProvider(obj.get("height"));
            case "minecraft:heightmap" -> "heightmap=" + getStringOrEmpty(obj, "heightmap");
            case "minecraft:in_square" -> "in_square";
            case "minecraft:biome" -> "biome";
            case "minecraft:surface_water_depth_filter" -> "max_water_depth=" + formatPrimitive(obj.get("max_water_depth"));
            case "minecraft:noise_based_count" -> "noise_based_count(ratio=" + formatPrimitive(obj.get("noise_to_count_ratio"))
                    + ", factor=" + formatPrimitive(obj.get("noise_factor")) + ")";
            case "minecraft:noise_threshold_count" -> "noise_threshold_count(level=" + formatPrimitive(obj.get("noise_level"))
                    + ", below=" + formatPrimitive(obj.get("below_noise"))
                    + ", above=" + formatPrimitive(obj.get("above_noise")) + ")";
            case "minecraft:block_predicate_filter" -> {
                JsonElement pred = obj.get("predicate");
                String predType = (pred != null && pred.isJsonObject()) ? getStringOrEmpty(pred.getAsJsonObject(), "type") : "";
                yield predType.isEmpty() ? "block_predicate_filter" : "block_predicate_filter(" + predType + ")";
            }
            case "minecraft:environment_scan" -> "environment_scan(dir=" + getStringOrEmpty(obj, "direction_of_search")
                    + ", max_steps=" + formatPrimitive(obj.get("max_steps")) + ")";
            default -> {
                if (obj.size() <= 1 && !type.isEmpty()) {
                    yield type;
                }
                yield compactJson(obj, MAX_MODIFIER_JSON_LENGTH);
            }
        };
    }

    private static String formatIntProvider(@Nullable JsonElement el) {
        if (el == null || el.isJsonNull()) return "?";
        if (el.isJsonPrimitive()) return el.getAsString();
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            String type = stripMinecraftPrefix(getStringOrEmpty(obj, "type"));
            JsonObject cfg = obj.has("value") && obj.get("value").isJsonObject()
                    ? obj.getAsJsonObject("value")
                    : obj;
            if (cfg.has("min_inclusive") && cfg.has("max_inclusive")) {
                return type + "(" + formatPrimitive(cfg.get("min_inclusive")) + ".." + formatPrimitive(cfg.get("max_inclusive")) + ")";
            }
            return compactJson(obj, 80);
        }
        return el.toString();
    }

    private static String formatHeightProvider(@Nullable JsonElement el) {
        if (el == null || el.isJsonNull()) return "?";
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (!obj.has("type")) {
                return formatVerticalAnchor(obj);
            }
            String type = stripMinecraftPrefix(getStringOrEmpty(obj, "type"));
            if (obj.has("min_inclusive") && obj.has("max_inclusive")) {
                String range = formatVerticalAnchor(obj.get("min_inclusive")) + ".." + formatVerticalAnchor(obj.get("max_inclusive"));
                if (obj.has("plateau") && obj.get("plateau").isJsonPrimitive() && obj.get("plateau").getAsJsonPrimitive().isNumber()) {
                    int plateau = obj.get("plateau").getAsInt();
                    if (plateau > 0) {
                        return type + "(" + range + ", plateau=" + plateau + ")";
                    }
                }
                if (obj.has("inner")) {
                    return type + "(" + range + ", inner=" + formatPrimitive(obj.get("inner")) + ")";
                }
                return type + "(" + range + ")";
            }
            if (obj.has("value")) {
                return type + "(" + formatVerticalAnchor(obj.get("value")) + ")";
            }
            return compactJson(obj, 100);
        }
        return el.toString();
    }

    private static String formatVerticalAnchor(@Nullable JsonElement el) {
        if (el == null || !el.isJsonObject()) return formatPrimitive(el);
        JsonObject obj = el.getAsJsonObject();
        if (obj.has("absolute")) return "y=" + formatPrimitive(obj.get("absolute"));
        if (obj.has("above_bottom")) return "above_bottom+" + formatPrimitive(obj.get("above_bottom"));
        if (obj.has("below_top")) return "below_top-" + formatPrimitive(obj.get("below_top"));
        return compactJson(obj, 60);
    }

    private static String formatBlockStateJson(@Nullable JsonElement el) {
        if (el == null) return "?";
        if (el.isJsonObject() && el.getAsJsonObject().has("Name")) {
            return el.getAsJsonObject().get("Name").getAsString();
        }
        return formatPrimitive(el);
    }

    private static String getStringOrEmpty(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return (el != null && el.isJsonPrimitive()) ? el.getAsString() : "";
    }

    private static String formatPrimitive(@Nullable JsonElement el) {
        if (el == null || el.isJsonNull()) return "?";
        return el.isJsonPrimitive() ? el.getAsString() : el.toString();
    }

    private static String stripMinecraftPrefix(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private static String compactJson(JsonElement el, int maxLen) {
        String s = el.toString();
        return s.length() <= maxLen ? s : s.substring(0, maxLen - 3) + "...";
    }
}
