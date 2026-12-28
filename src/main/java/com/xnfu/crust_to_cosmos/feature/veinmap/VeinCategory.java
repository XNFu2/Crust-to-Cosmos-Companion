package com.xnfu.crust_to_cosmos.feature.veinmap;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * Classifies discovered subsurface deposits by source mod / mechanic.
 */
public enum VeinCategory {
    IG_ORE("ig_ore"),
    IE_MINERAL("ie_mineral"),
    IP_RESERVOIR("ip_reservoir");

    public static final StreamCodec<ByteBuf, VeinCategory> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            VeinCategory::byOrdinal,
            Enum::ordinal
    );

    private final String id;

    VeinCategory(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public String getTranslationKey() {
        return "veinmap.crust_to_cosmos.category." + id;
    }

    public String getShortTranslationKey() {
        return "veinmap.crust_to_cosmos.category." + id + ".short";
    }

    public static VeinCategory byOrdinal(int ordinal) {
        VeinCategory[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return IG_ORE;
        }
        return values[ordinal];
    }

    public static VeinCategory byName(String name) {
        if (name == null || name.isBlank()) {
            return IG_ORE;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (VeinCategory category : values()) {
            if (category.name().equals(normalized) || category.id.equalsIgnoreCase(normalized)) {
                return category;
            }
        }
        return IG_ORE;
    }
}
