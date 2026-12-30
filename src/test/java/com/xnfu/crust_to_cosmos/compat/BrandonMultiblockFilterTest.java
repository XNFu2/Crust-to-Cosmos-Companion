package com.xnfu.crust_to_cosmos.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BrandonMultiblockFilterTest {
    @Test
    void excludesOnlyImmersiveMetadataAndPreservesOriginalInput() {
        var metadata = JsonParser.parseString("""
                {"pointsOfInterest":{}}
                """);
        var input = new LinkedHashMap<ResourceLocation, JsonElement>();
        for (String namespace : List.of("immersiveengineering", "immersivepetroleum", "immersivetechnology")) {
            input.put(ResourceLocation.fromNamespaceAndPath(namespace, "machine"), metadata);
        }
        var kept = new LinkedHashMap<ResourceLocation, JsonElement>();
        kept.put(ResourceLocation.parse("draconicevolution:core"), metadata);
        kept.put(ResourceLocation.parse("other:machine"), metadata);
        kept.put(ResourceLocation.parse("immersiveengineering:both"), JsonParser.parseString("""
                {"pointsOfInterest":{}, "keys":null}
                """));
        kept.put(ResourceLocation.parse("immersivepetroleum:missing"), JsonParser.parseString("{}"));
        kept.put(ResourceLocation.parse("immersivetechnology:invalid"), JsonParser.parseString("[]"));
        input.putAll(kept);

        var result = BrandonMultiblockFilter.filter(input);
        assertEquals(kept, result);
        assertEquals(List.copyOf(kept.keySet()), List.copyOf(result.keySet()));
        assertEquals(kept.size() + 3, input.size());
        assertSame(metadata, result.get(ResourceLocation.parse("draconicevolution:core")));
        assertTrue(BrandonMultiblockFilter.filter(Map.of()).isEmpty());
    }
}
