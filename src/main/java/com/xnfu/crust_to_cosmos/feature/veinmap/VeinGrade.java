package com.xnfu.crust_to_cosmos.feature.veinmap;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * Pure mod-agnostic grade enum mirroring Immersive Geology's DepositGrade
 * so server, networking, and persistence never depend on IG classes directly.
 */
public enum VeinGrade {
    UNVERIFIED("unverified", 0xFF9E9E9E),
    DEPLETED("depleted", 0xFF757575),
    POOR("poor", 0xFFD49B54),
    NORMAL("normal", 0xFF4CAF50),
    RICH("rich", 0xFF29B6F6),
    EMPTY("empty", 0xFF616161);

    public static final StreamCodec<ByteBuf, VeinGrade> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            VeinGrade::byOrdinal,
            Enum::ordinal
    );

    private final String id;
    private final int borderArgb;

    VeinGrade(String id, int borderArgb) {
        this.id = id;
        this.borderArgb = borderArgb;
    }

    public String getId() {
        return id;
    }

    public int getBorderArgb() {
        return borderArgb;
    }

    public String getTranslationKey() {
        return "veinmap.crust_to_cosmos.grade." + id;
    }

    public static VeinGrade byOrdinal(int ordinal) {
        VeinGrade[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return UNVERIFIED;
        }
        return values[ordinal];
    }

    public static VeinGrade byName(String name) {
        if (name == null || name.isEmpty()) {
            return UNVERIFIED;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (VeinGrade grade : values()) {
            if (grade.name().equals(normalized) || grade.id.equalsIgnoreCase(normalized)) {
                return grade;
            }
        }
        return UNVERIFIED;
    }

    public static VeinGrade estimateFromCount(int count) {
        if (count <= 0) {
            return EMPTY;
        }
        if (count < 16) {
            return DEPLETED;
        }
        if (count < 64) {
            return POOR;
        }
        if (count < 192) {
            return NORMAL;
        }
        return RICH;
    }
}
