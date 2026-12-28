package com.xnfu.crust_to_cosmos.feature.multiblock;

/**
 * Unified visual override roles for formed Crust to Cosmos IE multiblock parts.
 * Used across in-world dynamic baked models, 3D miniature item models, manual previews, and Jade tooltips.
 */
public enum CtcPartVisualRole {
    NONE("none"),
    TRIGGER_PANEL("trigger_panel"),
    REDSTONE_SWITCH("redstone_switch"),
    COMPARATOR_GAUGE("comparator_gauge"),
    PORT_INPUT_ITEM("port_input_item"),
    PORT_INPUT_FLUID("port_input_fluid"),
    PORT_OUTPUT_ITEM("port_output_item"),
    PORT_OUTPUT_FLUID("port_output_fluid"),
    PORT_OUTPUT_GAS("port_output_gas"),
    PORT_ENERGY_HV("port_energy_hv"),
    LIGHT_ENG_ACCENT("light_eng_accent"),
    HEAVY_ENG_ACCENT("heavy_eng_accent"),
    CAP_PORT("cap_port"),
    MODE_CHAMBER("mode_chamber");

    private final String langSuffix;

    CtcPartVisualRole(String langSuffix) {
        this.langSuffix = langSuffix;
    }

    public String getLangSuffix() {
        return langSuffix;
    }
}
