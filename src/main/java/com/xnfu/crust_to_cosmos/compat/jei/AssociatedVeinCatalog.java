package com.xnfu.crust_to_cosmos.compat.jei;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Reads the custom associated-vein definitions straight from the KubeJS data pack:
 * {@code <data>/<namespace>/worldgen/configured_feature/**.json},
 * {@code worldgen/placed_feature/**.json} and {@code neoforge/biome_modifier/**.json}.
 * Works on any client because the data pack ships with the modpack; no server sync is needed.
 */
public final class AssociatedVeinCatalog {
    public static final String FEATURE_TYPE = "crust_to_cosmos:ig_associated_vein";
    private static final String CONFIGURED_DIR = "worldgen/configured_feature";
    private static final String PLACED_DIR = "worldgen/placed_feature";
    private static final String MODIFIER_DIR = "neoforge/biome_modifier";

    private AssociatedVeinCatalog() {}

    public static List<AssociatedVeinInfo> load(Path dataRoot) {
        if (dataRoot == null || !Files.isDirectory(dataRoot)) return List.of();
        Map<String, Configured> configured = new LinkedHashMap<>();
        Map<String, Placed> placed = new LinkedHashMap<>();
        Map<String, Attachment> attachments = new LinkedHashMap<>();

        for (String namespace : namespaces(dataRoot)) {
            Path namespaceRoot = dataRoot.resolve(namespace);
            scanJson(namespaceRoot.resolve(CONFIGURED_DIR), namespace, (id, json) -> {
                Configured parsed = parseConfigured(json);
                if (parsed != null) configured.putIfAbsent(id, parsed);
            });
            scanJson(namespaceRoot.resolve(PLACED_DIR), namespace, (id, json) -> {
                Placed parsed = parsePlaced(json);
                if (parsed != null) placed.putIfAbsent(id, parsed);
            });
            scanJson(namespaceRoot.resolve(MODIFIER_DIR), namespace, (id, json) -> {
                Attachment parsed = parseAttachment(id, json);
                if (parsed != null) {
                    for (String feature : parsed.features()) attachments.putIfAbsent(feature, parsed);
                }
            });
        }

        List<AssociatedVeinInfo> result = new ArrayList<>();
        for (Map.Entry<String, Placed> entry : placed.entrySet()) {
            Configured config = configured.get(entry.getValue().feature());
            if (config == null) continue;
            Attachment attachment = attachments.get(entry.getKey());
            result.add(new AssociatedVeinInfo(
                    entry.getKey(),
                    config.dimension(),
                    config.pattern(),
                    config.size(),
                    config.halfHeight(),
                    config.density(),
                    config.hosts(),
                    entry.getValue().rarityChance(),
                    entry.getValue().height(),
                    attachment != null ? attachment.biomes() : List.of(),
                    attachment != null ? attachment.step() : "",
                    attachment != null ? attachment.modifierId() : ""
            ));
        }
        result.sort(Comparator.comparing(AssociatedVeinInfo::id));
        return List.copyOf(result);
    }

    private static List<String> namespaces(Path dataRoot) {
        List<String> names = new ArrayList<>();
        try (Stream<Path> children = Files.list(dataRoot)) {
            children.filter(Files::isDirectory).forEach(path -> names.add(path.getFileName().toString()));
        } catch (IOException ignored) {
            return List.of();
        }
        names.sort(String::compareTo);
        return names;
    }

    private static void scanJson(Path root, String namespace, JsonConsumer consumer) {
        if (!Files.isDirectory(root)) return;
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .forEach(files::add);
        } catch (IOException ignored) {
            return;
        }
        files.sort(Comparator.comparing(Path::toString));
        for (Path file : files) {
            JsonObject json = readObject(file);
            if (json == null) continue;
            String relative = root.relativize(file).toString().replace('\\', '/');
            String id = namespace + ":" + relative.substring(0, relative.length() - ".json".length());
            consumer.accept(id, json);
        }
    }

    private static JsonObject readObject(Path file) {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement element = JsonParser.parseReader(reader);
            return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static Configured parseConfigured(JsonObject json) {
        if (!FEATURE_TYPE.equals(string(json, "type"))) return null;
        JsonObject config = object(json, "config");
        if (config == null) return null;
        String dimension = string(config, "dimension");
        String pattern = string(config, "pattern");
        if (dimension == null || pattern == null) return null;
        int size = integer(config, "size", 0);
        int halfHeight = integer(config, "half_height", 0);
        double density = number(config, "density", 0.0);
        JsonArray hostArray = array(config, "hosts");
        if (hostArray == null || hostArray.isEmpty()) return null;

        List<AssociatedVeinInfo.Host> hosts = new ArrayList<>();
        for (JsonElement hostElement : hostArray) {
            if (!hostElement.isJsonObject()) continue;
            JsonObject hostJson = hostElement.getAsJsonObject();
            String hostBlock = string(hostJson, "host");
            JsonArray oreArray = array(hostJson, "ores");
            if (hostBlock == null || oreArray == null) continue;
            List<AssociatedVeinInfo.Ore> ores = new ArrayList<>();
            for (JsonElement oreElement : oreArray) {
                if (!oreElement.isJsonObject()) continue;
                JsonObject oreJson = oreElement.getAsJsonObject();
                String oreBlock = string(oreJson, "block");
                int weight = integer(oreJson, "weight", 0);
                if (oreBlock == null || weight <= 0) continue;
                ores.add(new AssociatedVeinInfo.Ore(oreBlock, weight));
            }
            if (!ores.isEmpty()) hosts.add(new AssociatedVeinInfo.Host(hostBlock, ores));
        }
        if (hosts.isEmpty()) return null;
        return new Configured(dimension, pattern, size, halfHeight, density, hosts);
    }

    private static Placed parsePlaced(JsonObject json) {
        String feature = string(json, "feature");
        if (feature == null) return null;
        int rarityChance = 0;
        AssociatedVeinInfo.Height height = AssociatedVeinInfo.Height.UNKNOWN;
        JsonArray placement = array(json, "placement");
        if (placement != null) {
            String heightmap = null;
            JsonObject randomOffset = null;
            for (JsonElement element : placement) {
                if (!element.isJsonObject()) continue;
                JsonObject step = element.getAsJsonObject();
                String type = string(step, "type");
                if ("minecraft:rarity_filter".equals(type)) {
                    rarityChance = integer(step, "chance", 0);
                } else if ("minecraft:height_range".equals(type)) {
                    JsonObject range = object(step, "height");
                    if (range != null && "minecraft:uniform".equals(string(range, "type"))) {
                        int min = absoluteOrRaw(range.get("min_inclusive"));
                        int max = absoluteOrRaw(range.get("max_inclusive"));
                        if (min != Integer.MIN_VALUE && max != Integer.MIN_VALUE) {
                            height = new AssociatedVeinInfo.Height(
                                    AssociatedVeinInfo.HeightKind.ABSOLUTE, min, max, "");
                        }
                    }
                } else if ("minecraft:heightmap".equals(type)) {
                    heightmap = string(step, "heightmap");
                } else if ("minecraft:random_offset".equals(type)) {
                    randomOffset = step;
                }
            }
            if (height.kind() == AssociatedVeinInfo.HeightKind.UNKNOWN && heightmap != null) {
                int min = 0;
                int max = 0;
                JsonObject spread = randomOffset != null ? object(randomOffset, "y_spread") : null;
                if (spread != null && "minecraft:uniform".equals(string(spread, "type"))) {
                    int parsedMin = absoluteOrRaw(spread.get("min_inclusive"));
                    int parsedMax = absoluteOrRaw(spread.get("max_inclusive"));
                    if (parsedMin != Integer.MIN_VALUE) min = parsedMin;
                    if (parsedMax != Integer.MIN_VALUE) max = parsedMax;
                }
                height = new AssociatedVeinInfo.Height(
                        AssociatedVeinInfo.HeightKind.HEIGHTMAP_OFFSET, min, max, heightmap);
            }
        }
        return new Placed(feature, rarityChance, height);
    }

    private static Attachment parseAttachment(String id, JsonObject json) {
        if (!"neoforge:add_features".equals(string(json, "type"))) return null;
        List<String> features = stringList(json.get("features"));
        if (features.isEmpty()) return null;
        List<String> biomes = stringList(json.get("biomes"));
        String step = string(json, "step");
        return new Attachment(id, features, biomes, step != null ? step : "");
    }

    private static List<String> stringList(JsonElement element) {
        List<String> values = new ArrayList<>();
        if (element == null || element.isJsonNull()) return values;
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            values.add(element.getAsString());
        } else if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
                if (item != null && item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                    values.add(item.getAsString());
                }
            }
        }
        return values;
    }

    private static int absoluteOrRaw(JsonElement value) {
        if (value == null || value.isJsonNull()) return Integer.MIN_VALUE;
        if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            if (!object.has("absolute") || !object.get("absolute").isJsonPrimitive()) return Integer.MIN_VALUE;
            try {
                return object.get("absolute").getAsInt();
            } catch (RuntimeException ignored) {
                return Integer.MIN_VALUE;
            }
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return Integer.MIN_VALUE;
        try {
            return value.getAsInt();
        } catch (RuntimeException ignored) {
            return Integer.MIN_VALUE;
        }
    }

    private static String string(JsonObject json, String key) {
        JsonElement element = json.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) return null;
        return element.getAsString();
    }

    private static int integer(JsonObject json, String key, int fallback) {
        JsonElement element = json.get(key);
        if (element == null || !element.isJsonPrimitive()) return fallback;
        try {
            return element.getAsInt();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static double number(JsonObject json, String key, double fallback) {
        JsonElement element = json.get(key);
        if (element == null || !element.isJsonPrimitive()) return fallback;
        try {
            return element.getAsDouble();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static JsonObject object(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static JsonArray array(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    @FunctionalInterface
    private interface JsonConsumer {
        void accept(String id, JsonObject json);
    }

    private record Configured(String dimension, String pattern, int size, int halfHeight,
                              double density, List<AssociatedVeinInfo.Host> hosts) {}

    private record Placed(String feature, int rarityChance, AssociatedVeinInfo.Height height) {}

    private record Attachment(String modifierId, List<String> features, List<String> biomes, String step) {}
}
