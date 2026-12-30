package com.xnfu.crust_to_cosmos.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class BrandonMultiblockFilter {
    private static final Set<String> NAMESPACES = Set.of(
            "immersiveengineering", "immersivepetroleum", "immersivetechnology");

    private BrandonMultiblockFilter() {}

    public static Map<ResourceLocation, JsonElement> filter(Map<ResourceLocation, JsonElement> definitions) {
        // Both loaders scan multiblocks/. Keep the original resources intact for IC.
        var local = new LinkedHashMap<>(definitions);
        local.entrySet().removeIf(entry -> NAMESPACES.contains(entry.getKey().getNamespace())
                && entry.getValue() instanceof JsonObject json
                && json.has("pointsOfInterest") && !json.has("keys"));
        return local;
    }
}
