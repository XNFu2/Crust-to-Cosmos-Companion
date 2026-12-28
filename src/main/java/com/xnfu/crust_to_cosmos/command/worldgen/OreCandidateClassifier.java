package com.xnfu.crust_to_cosmos.command.worldgen;

import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.OreClassification;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Classifies blocks into tag-verified ores (#c:ores) vs keyword-suspected ores,
 * with per-run identity caching.
 */
final class OreCandidateClassifier {
    private static final Set<String> SUSPECTED_ORE_TOKENS = Set.of(
            "ore",
            "ores",
            "debris",
            "budding",
            "bud",
            "cluster",
            "clusters",
            "geode",
            "geodes",
            "crystal",
            "crystals"
    );

    private final Map<Block, OreClassification> classificationCache = new IdentityHashMap<>();

    OreClassification classifyBlock(Block block) {
        return classificationCache.computeIfAbsent(block, OreCandidateClassifier::computeClassification);
    }

    static String blockIdString(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    static boolean isAirBlock(@Nullable Block block) {
        return block == null || block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR;
    }

    private static OreClassification computeClassification(Block block) {
        ResourceLocation rl = BuiltInRegistries.BLOCK.getKey(block);
        String blockId = rl.toString();

        boolean blockInTag = false;
        boolean itemInTag = false;
        try {
            blockInTag = BuiltInRegistries.BLOCK.wrapAsHolder(block).is(Tags.Blocks.ORES);
        } catch (Throwable ignored) {
        }
        try {
            Item item = block.asItem();
            if (item != null && item != Items.AIR) {
                itemInTag = BuiltInRegistries.ITEM.wrapAsHolder(item).is(Tags.Items.ORES);
            }
        } catch (Throwable ignored) {
        }

        boolean inCOresTag = blockInTag || itemInTag;
        String matchedKeyword = null;
        if (!inCOresTag) {
            matchedKeyword = matchSuspectedOreKeyword(rl.getPath());
        }

        return new OreClassification(
                blockId,
                inCOresTag,
                blockInTag,
                itemInTag,
                matchedKeyword != null,
                matchedKeyword
        );
    }

    @Nullable
    private static String matchSuspectedOreKeyword(String rawPath) {
        String path = rawPath.toLowerCase(Locale.ROOT);
        if (path.contains("budding_")) return "budding_";
        if (path.contains("debris")) return "debris";
        if (path.contains("geode")) return "geode";

        String[] tokens = path.split("[_/.-]+");
        for (String token : tokens) {
            if (SUSPECTED_ORE_TOKENS.contains(token)) {
                return token;
            }
        }
        return null;
    }
}
