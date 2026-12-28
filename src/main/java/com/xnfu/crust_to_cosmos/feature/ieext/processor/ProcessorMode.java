package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;

/**
 * The 5 native IE machine modes supported by the 5x5x3 Universal High-Pressure Processor.
 */
public enum ProcessorMode {
    SQUEEZER("squeezer", 0xFFE6B437),   // Amber
    FERMENTER("fermenter", 0xFF3FD47A), // Emerald
    REFINERY("refinery", 0xFFF06A32),   // Orange-red
    BOTTLING("bottling", 0xFF47B7F5),   // Sky blue
    MIXER("mixer", 0xFF6EF0E6);         // Cyan-white

    private final String key;
    private final int colorRgb;

    ProcessorMode(String key, int colorRgb) {
        this.key = key;
        this.colorRgb = colorRgb;
    }

    public String getKey() {
        return key;
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public boolean isEnabled() {
        return CtcServerConfig.UP_ENABLED_MODES.get().contains(key);
    }

    public static ProcessorMode byOrdinal(int ord) {
        ProcessorMode[] vals = values();
        return (ord < 0 || ord >= vals.length) ? SQUEEZER : vals[ord];
    }

    public ProcessorMode nextEnabled() {
        ProcessorMode[] vals = values();
        for (int step = 1; step <= vals.length; step++) {
            ProcessorMode cand = vals[(ordinal() + step) % vals.length];
            if (cand.isEnabled()) {
                return cand;
            }
        }
        return this;
    }
}
