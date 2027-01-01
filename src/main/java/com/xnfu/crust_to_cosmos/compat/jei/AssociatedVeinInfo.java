package com.xnfu.crust_to_cosmos.compat.jei;

import java.util.List;

/**
 * Client-side display model for one {@code crust_to_cosmos:ig_associated_vein}.
 * All identifiers stay as strings so the catalog parser and its tests need no Minecraft registries.
 */
public record AssociatedVeinInfo(
        String id,
        String dimension,
        String pattern,
        int size,
        int halfHeight,
        double density,
        List<Host> hosts,
        int rarityChance,
        Height height,
        List<String> biomes,
        String step,
        String modifierId
) {
    public AssociatedVeinInfo {
        hosts = List.copyOf(hosts);
        biomes = List.copyOf(biomes);
    }

    /** Last path segment of this placed feature id, e.g. {@code kimberlite}. */
    public String name() {
        int colon = id.indexOf(':');
        String path = colon >= 0 ? id.substring(colon + 1) : id;
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    public record Host(String block, List<Ore> ores) {
        public Host {
            ores = List.copyOf(ores);
        }

        public int totalWeight() {
            int total = 0;
            for (Ore ore : ores) total += ore.weight();
            return total;
        }
    }

    public record Ore(String block, int weight) {}

    public enum HeightKind { ABSOLUTE, HEIGHTMAP_OFFSET, UNKNOWN }

    public record Height(HeightKind kind, int min, int max, String heightmap) {
        public static final Height UNKNOWN = new Height(HeightKind.UNKNOWN, 0, 0, "");
    }
}
