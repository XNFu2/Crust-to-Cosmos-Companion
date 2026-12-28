package com.xnfu.crust_to_cosmos.feature.multiblock;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry mapping machine keys (e.g. {@code "ore_processor"}, {@code "heavy_metal_press"})
 * to their {@link CtcMultiblockStructure} definitions. Used by unified client model loaders without
 * creating hard cross-feature imports.
 */
public final class CtcStructureRegistry {
    private static final Map<String, CtcMultiblockStructure> STRUCTURES = new ConcurrentHashMap<>();

    private CtcStructureRegistry() {
    }

    public static void register(CtcMultiblockStructure structure) {
        STRUCTURES.put(structure.machineKey(), structure);
    }

    public static CtcMultiblockStructure get(String machineKey) {
        if (machineKey == null) {
            return null;
        }
        return STRUCTURES.get(machineKey);
    }

    public static Collection<CtcMultiblockStructure> all() {
        return Collections.unmodifiableCollection(STRUCTURES.values());
    }
}
