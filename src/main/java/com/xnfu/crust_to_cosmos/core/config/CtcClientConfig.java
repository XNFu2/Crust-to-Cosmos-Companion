package com.xnfu.crust_to_cosmos.core.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CtcClientConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue SHOW_ON_WORLD_MAP;
    public static final ModConfigSpec.BooleanValue SHOW_ON_MINIMAP;
    public static final ModConfigSpec.BooleanValue SHOW_IG_ORE_VEINS;
    public static final ModConfigSpec.BooleanValue SHOW_IE_VIRTUAL_VEINS;
    public static final ModConfigSpec.BooleanValue SHOW_IP_FLUID_RESERVOIRS;
    public static final ModConfigSpec.BooleanValue SHOW_CHUNK_FOOTPRINT;
    public static final ModConfigSpec.BooleanValue HIDE_DEPLETED;
    public static final ModConfigSpec.DoubleValue WORLD_MAP_LABEL_MIN_SCALE;
    public static final ModConfigSpec.DoubleValue MINIMAP_ICON_SCALE;
    public static final ModConfigSpec.IntValue MINIMAP_MAX_DISTANCE;
    public static final ModConfigSpec.DoubleValue FOOTPRINT_ALPHA;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("veinmap");

        SHOW_ON_WORLD_MAP = builder
                .comment("Show discovered veins and fluid reservoirs on Xaero's World Map.")
                .translation("config.crust_to_cosmos.client.show_on_world_map")
                .define("showOnWorldMap", true);

        SHOW_ON_MINIMAP = builder
                .comment("Show discovered veins and fluid reservoirs on Xaero's Minimap.")
                .translation("config.crust_to_cosmos.client.show_on_minimap")
                .define("showOnMinimap", true);

        SHOW_IG_ORE_VEINS = builder
                .comment("Show Immersive Geology physical ore veins by default.")
                .translation("config.crust_to_cosmos.client.show_ig_ore_veins")
                .define("showIgOreVeins", true);

        SHOW_IE_VIRTUAL_VEINS = builder
                .comment("Show Immersive Engineering virtual mineral veins by default.")
                .translation("config.crust_to_cosmos.client.show_ie_virtual_veins")
                .define("showIeVirtualVeins", true);

        SHOW_IP_FLUID_RESERVOIRS = builder
                .comment("Show Immersive Petroleum underground fluid reservoirs by default.")
                .translation("config.crust_to_cosmos.client.show_ip_fluid_reservoirs")
                .define("showIpFluidReservoirs", true);

        SHOW_CHUNK_FOOTPRINT = builder
                .comment("Highlight chunk footprints of discovered veins and reservoirs on Xaero maps.")
                .translation("config.crust_to_cosmos.client.show_chunk_footprint")
                .define("showChunkFootprint", true);

        HIDE_DEPLETED = builder
                .comment("Hide veins and reservoirs marked as depleted by default.")
                .translation("config.crust_to_cosmos.client.hide_depleted")
                .define("hideDepleted", false);

        WORLD_MAP_LABEL_MIN_SCALE = builder
                .comment("Minimum World Map zoom scale required to render text labels below deposit icons.")
                .translation("config.crust_to_cosmos.client.world_map_label_min_scale")
                .defineInRange("worldMapLabelMinScale", 1.5D, 0.25D, 32.0D);

        MINIMAP_ICON_SCALE = builder
                .comment("Scale factor for deposit icons rendered on Xaero's Minimap.")
                .translation("config.crust_to_cosmos.client.minimap_icon_scale")
                .defineInRange("minimapIconScale", 0.75D, 0.25D, 2.0D);

        MINIMAP_MAX_DISTANCE = builder
                .comment("Maximum horizontal distance (in blocks) for rendering deposit icons on the Minimap.")
                .translation("config.crust_to_cosmos.client.minimap_max_distance")
                .defineInRange("minimapMaxDistance", 192, 32, 1024);

        FOOTPRINT_ALPHA = builder
                .comment("Opacity of the chunk footprint highlight on Xaero maps.")
                .translation("config.crust_to_cosmos.client.footprint_alpha")
                .defineInRange("footprintAlpha", 0.28D, 0.05D, 0.85D);

        builder.pop();

        SPEC = builder.build();
    }

    private CtcClientConfig() {
    }
}
