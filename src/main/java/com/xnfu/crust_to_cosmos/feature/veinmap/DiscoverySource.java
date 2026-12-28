package com.xnfu.crust_to_cosmos.feature.veinmap;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

public enum DiscoverySource {
    MINING("mining"),
    PROSPECTOR_TOOL("prospector_tool"),
    METAL_DETECTOR("metal_detector"),
    COMMAND("command"),
    GEOLOGICAL_RADAR("geological_radar"),
    CORE_SAMPLE("core_sample"),
    SEISMIC_SURVEY("seismic_survey");

    public static final StreamCodec<ByteBuf, DiscoverySource> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            DiscoverySource::byOrdinal,
            Enum::ordinal
    );

    private final String id;

    DiscoverySource(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public String getTranslationKey() {
        return "veinmap.crust_to_cosmos.source." + id;
    }

    public static DiscoverySource byOrdinal(int ordinal) {
        DiscoverySource[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return MINING;
        }
        return values[ordinal];
    }

    public static DiscoverySource byName(String name) {
        if (name == null || name.isEmpty()) {
            return MINING;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (DiscoverySource source : values()) {
            if (source.name().equals(normalized) || source.id.equalsIgnoreCase(normalized)) {
                return source;
            }
        }
        return MINING;
    }
}
