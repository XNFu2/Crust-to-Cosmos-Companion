package com.xnfu.crust_to_cosmos.feature.worldgen;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One immutable, validated percentage table per host, shared by all placements of a feature. */
final class VeinPalette<T> {
    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;
    private static final long WEIGHT_RANGE = 1L << 40;

    /** Stateless SplitMix64 sample indexed by the packed world position. -1 means density rejected it. */
    static int rollAt(long seed, long packedPosition, double density) {
        long key = seed + GOLDEN_GAMMA * (packedPosition + 1);
        long bits = mix64(key);
        // Match IG's nextFloat density gate with 24 bits. The other 40 are a separate ore draw.
        if (density < (bits >>> 40) * 0x1.0p-24) return -1;
        long ticket = bits & (WEIGHT_RANGE - 1);
        // Reject the last incomplete group of 100 without advancing any other position's RNG.
        while (ticket >= WEIGHT_RANGE - WEIGHT_RANGE % 100) {
            key += GOLDEN_GAMMA;
            ticket = mix64(key) & (WEIGHT_RANGE - 1);
        }
        return (int) (ticket % 100);
    }

    private static long mix64(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }

    record Ore<T>(T block, int weight) {}

    record Host<T>(T host, List<Ore<T>> ores) {
        Host {
            ores = List.copyOf(ores);
        }

        /** Roll is in [0, 100). Unassigned percentages leave the original rock intact. */
        T pick(int roll) {
            for (int i = 0; i < ores.size(); i++) {
                Ore<T> ore = ores.get(i);
                roll -= ore.weight();
                if (roll < 0) return ore.block();
            }
            return null;
        }
    }

    private final List<Host<T>> hosts;
    private final Map<T, Host<T>> byBlock;

    VeinPalette(List<Host<T>> hosts) {
        if (hosts.isEmpty()) throw new IllegalArgumentException("Expected at least one host");
        this.hosts = List.copyOf(hosts);
        Map<T, Host<T>> index = new HashMap<>();
        for (Host<T> host : hosts) {
            if (index.put(host.host(), host) != null) {
                throw new IllegalArgumentException("Duplicate host " + host.host());
            }
        }
        for (Host<T> host : hosts) {
            if (host.ores().isEmpty()) throw new IllegalArgumentException("No ores for " + host.host());
            int remaining = 100;
            Set<T> seen = new HashSet<>();
            for (Ore<T> ore : host.ores()) {
                if (index.containsKey(ore.block())) {
                    throw new IllegalArgumentException("Ore also listed as host: " + ore.block());
                }
                if (!seen.add(ore.block())) {
                    throw new IllegalArgumentException("Duplicate ore " + ore.block() + " for " + host.host());
                }
                if (ore.weight() <= 0 || ore.weight() > remaining) {
                    throw new IllegalArgumentException("Expected positive ore weights totaling at most 100 for " + host.host());
                }
                remaining -= ore.weight();
            }
        }
        this.byBlock = Map.copyOf(index);
    }

    List<Host<T>> hosts() {
        return hosts;
    }

    Host<T> find(T block) {
        return byBlock.get(block);
    }
}
