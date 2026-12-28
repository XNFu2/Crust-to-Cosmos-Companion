package com.xnfu.crust_to_cosmos.core.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class CtcServerConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue SHARE_WITH_FTB_TEAM;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_MINE;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_PROSPECTOR_TOOL;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_METAL_DETECTOR;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_CORE_SAMPLE;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_SEISMIC_SURVEY;
    public static final ModConfigSpec.BooleanValue DISCOVER_ON_GEOLOGICAL_RADAR;
    public static final ModConfigSpec.IntValue MAX_VEINS_PER_DIMENSION;

    // Ore Processor Multiblock ([ore_processor])
    public static final ModConfigSpec.IntValue OP_MAX_PARALLEL;
    public static final ModConfigSpec.LongValue OP_ENERGY_CAPACITY;
    public static final ModConfigSpec.IntValue OP_MAX_ENERGY_INPUT_PER_PORT;
    public static final ModConfigSpec.DoubleValue OP_YIELD_MULTIPLIER_POOR;
    public static final ModConfigSpec.DoubleValue OP_YIELD_MULTIPLIER_NORMAL;
    public static final ModConfigSpec.DoubleValue OP_YIELD_MULTIPLIER_RICH;
    public static final ModConfigSpec.DoubleValue OP_YIELD_MULTIPLIER_CRUSHED;
    public static final ModConfigSpec.DoubleValue OP_FLUID_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue OP_ADDITIVE_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue OP_ENERGY_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue OP_TIME_MULTIPLIER;
    public static final ModConfigSpec.IntValue OP_MIN_PROCESS_TICKS;
    public static final ModConfigSpec.BooleanValue OP_FREE_WATER_LOOP;
    public static final ModConfigSpec.IntValue OP_WATER_LOOP_FE_PER_100MB;
    public static final ModConfigSpec.IntValue OP_COKE_RATIO_TO_FE;
    public static final ModConfigSpec.IntValue OP_BLAST_HEAT_TO_FE;
    public static final ModConfigSpec.IntValue OP_KILN_HEAT_TO_FE;
    public static final ModConfigSpec.IntValue OP_REV_FURNACE_FE_PER_TICK;
    public static final ModConfigSpec.IntValue OP_PELLETIZER_BINDER_FE;
    public static final ModConfigSpec.IntValue OP_ARC_ELECTRODE_WEAR_FE;
    public static final ModConfigSpec.BooleanValue OP_DEFAULT_VOID_WASTE_FLUIDS;
    public static final ModConfigSpec.BooleanValue OP_SKIP_COAL_ORES;

    // IE Extended Multiblocks ([ie_extended])
    public static final ModConfigSpec.IntValue PA_MAX_PARALLEL;
    public static final ModConfigSpec.DoubleValue PA_SPEED_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue PA_ENERGY_MULTIPLIER;
    public static final ModConfigSpec.IntValue PA_MIN_PROCESS_TICKS;
    public static final ModConfigSpec.LongValue PA_ENERGY_CAPACITY;
    public static final ModConfigSpec.IntValue PA_MAX_ENERGY_INPUT;

    public static final ModConfigSpec.IntValue HP_MAX_PARALLEL;
    public static final ModConfigSpec.DoubleValue HP_SPEED_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue HP_ENERGY_MULTIPLIER;
    public static final ModConfigSpec.IntValue HP_MIN_PROCESS_TICKS;
    public static final ModConfigSpec.LongValue HP_ENERGY_CAPACITY;
    public static final ModConfigSpec.IntValue HP_MAX_ENERGY_INPUT;

    public static final ModConfigSpec.IntValue UP_MAX_PARALLEL;
    public static final ModConfigSpec.DoubleValue UP_SPEED_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue UP_ENERGY_MULTIPLIER;
    public static final ModConfigSpec.IntValue UP_MIN_PROCESS_TICKS;
    public static final ModConfigSpec.LongValue UP_ENERGY_CAPACITY;
    public static final ModConfigSpec.IntValue UP_MAX_ENERGY_INPUT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> UP_ENABLED_MODES;

    public static final ModConfigSpec.LongValue CAP_ENERGY_CAPACITY;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("veinmap");

        SHARE_WITH_FTB_TEAM = builder
                .comment("Share discovered veins and reservoirs across FTB Teams party members when FTB Teams is installed.")
                .translation("config.crust_to_cosmos.server.share_with_ftb_team")
                .define("shareWithFtbTeam", true);

        DISCOVER_ON_MINE = builder
                .comment("Automatically record a vein when mining an Immersive Geology ore or evaporate mineral block.")
                .translation("config.crust_to_cosmos.server.discover_on_mine")
                .define("discoverOnMine", true);

        DISCOVER_ON_PROSPECTOR_TOOL = builder
                .comment("Automatically record veins detected when using an Immersive Geology mineral testing/prospecting tool.")
                .translation("config.crust_to_cosmos.server.discover_on_prospector_tool")
                .define("discoverOnProspectorTool", true);

        DISCOVER_ON_METAL_DETECTOR = builder
                .comment("Batch import verified deposits when interacting with or opening an Immersive Geology Metal Detector.")
                .translation("config.crust_to_cosmos.server.discover_on_metal_detector")
                .define("discoverOnMetalDetector", true);

        DISCOVER_ON_CORE_SAMPLE = builder
                .comment("Automatically record IE virtual mineral veins when using a Core Sample or reading a finished Core Sample Drill.")
                .translation("config.crust_to_cosmos.server.discover_on_core_sample")
                .define("discoverOnCoreSample", true);

        DISCOVER_ON_SEISMIC_SURVEY = builder
                .comment("Automatically record IP underground fluid reservoirs when using a Seismic Survey Result item.")
                .translation("config.crust_to_cosmos.server.discover_on_seismic_survey")
                .define("discoverOnSeismicSurvey", true);

        DISCOVER_ON_GEOLOGICAL_RADAR = builder
                .comment("Automatically sync detected IE virtual veins and IP fluid reservoirs to the map when interacting with a Geological Radar.")
                .translation("config.crust_to_cosmos.server.discover_on_geological_radar")
                .define("discoverOnGeologicalRadar", true);

        MAX_VEINS_PER_DIMENSION = builder
                .comment("Maximum number of discovered deposits (IG + IE + IP combined) stored per owner per dimension.")
                .translation("config.crust_to_cosmos.server.max_veins_per_dimension")
                .defineInRange("maxVeinsPerDimension", 2000, 64, 10000);

        builder.pop();

        builder.push("ore_processor");

        OP_MAX_PARALLEL = builder
                .comment("Maximum parallel batches executed simultaneously by the Integrated Ore Processing Plant.")
                .translation("config.crust_to_cosmos.server.op.max_parallel")
                .defineInRange("max_parallel", 16, 1, 64);

        OP_ENERGY_CAPACITY = builder
                .comment("Internal energy buffer capacity in FE (uses long precision).")
                .translation("config.crust_to_cosmos.server.op.energy_capacity")
                .defineInRange("energy_capacity", 100_000_000L, 100_000L, Long.MAX_VALUE);

        OP_MAX_ENERGY_INPUT_PER_PORT = builder
                .comment("Maximum FE/t accepted by each of the 3 HV energy input ports.")
                .translation("config.crust_to_cosmos.server.op.max_energy_input_per_port")
                .defineInRange("max_energy_input_per_port", 1_000_000, 1_000, Integer.MAX_VALUE);

        OP_YIELD_MULTIPLIER_POOR = builder
                .comment("Base yield multiplier applied to poor_ore_* inputs.")
                .translation("config.crust_to_cosmos.server.op.yield_multiplier_poor")
                .defineInRange("yield_multiplier_poor", 1.5, 0.5, 8.0);

        OP_YIELD_MULTIPLIER_NORMAL = builder
                .comment("Base yield multiplier applied to normal_ore_* inputs.")
                .translation("config.crust_to_cosmos.server.op.yield_multiplier_normal")
                .defineInRange("yield_multiplier_normal", 2.0, 0.5, 8.0);

        OP_YIELD_MULTIPLIER_RICH = builder
                .comment("Base yield multiplier applied to rich_ore_* inputs.")
                .translation("config.crust_to_cosmos.server.op.yield_multiplier_rich")
                .defineInRange("yield_multiplier_rich", 2.5, 0.5, 8.0);

        OP_YIELD_MULTIPLIER_CRUSHED = builder
                .comment("Base yield multiplier applied to dirty_crushed_ore_* and crushed_ore_* inputs.")
                .translation("config.crust_to_cosmos.server.op.yield_multiplier_crushed")
                .defineInRange("yield_multiplier_crushed", 1.25, 0.5, 4.0);

        OP_FLUID_COST_MULTIPLIER = builder
                .comment("Multiplier applied to net fluid consumption (rounded up to 5 mB increments).")
                .translation("config.crust_to_cosmos.server.op.fluid_cost_multiplier")
                .defineInRange("fluid_cost_multiplier", 0.75, 0.0, 2.0);

        OP_ADDITIVE_COST_MULTIPLIER = builder
                .comment("Multiplier applied to net solid additive consumption.")
                .translation("config.crust_to_cosmos.server.op.additive_cost_multiplier")
                .defineInRange("additive_cost_multiplier", 0.75, 0.0, 2.0);

        OP_ENERGY_MULTIPLIER = builder
                .comment("Global multiplier applied to total converted FE cost per batch.")
                .translation("config.crust_to_cosmos.server.op.energy_multiplier")
                .defineInRange("energy_multiplier", 0.85, 0.1, 4.0);

        OP_TIME_MULTIPLIER = builder
                .comment("Global multiplier applied to total folded processing time.")
                .translation("config.crust_to_cosmos.server.op.time_multiplier")
                .defineInRange("time_multiplier", 0.15, 0.05, 2.0);

        OP_MIN_PROCESS_TICKS = builder
                .comment("Minimum duration in ticks for a single folded batch.")
                .translation("config.crust_to_cosmos.server.op.min_process_ticks")
                .defineInRange("min_process_ticks", 20, 1, 200);

        OP_FREE_WATER_LOOP = builder
                .comment("Enable internal closed-loop water recycling (converts water usage into FE so water does not occupy a fluid input tank).")
                .translation("config.crust_to_cosmos.server.op.free_water_loop")
                .define("free_water_loop", true);

        OP_WATER_LOOP_FE_PER_100MB = builder
                .comment("FE cost per 100 mB of water when free_water_loop is enabled.")
                .translation("config.crust_to_cosmos.server.op.water_loop_fe_per_100mb")
                .defineInRange("water_loop_fe_per_100mb", 120, 0, 5_000);

        OP_COKE_RATIO_TO_FE = builder
                .comment("FE equivalent per 1.0 unit of Bulk Blast Furnace cokeRatio.")
                .translation("config.crust_to_cosmos.server.op.coke_ratio_to_fe")
                .defineInRange("coke_ratio_to_fe", 25_000, 0, 500_000);

        OP_BLAST_HEAT_TO_FE = builder
                .comment("FE equivalent per heat unit required by Bulk Blast Furnace recipes.")
                .translation("config.crust_to_cosmos.server.op.blast_heat_to_fe")
                .defineInRange("blast_heat_to_fe", 400, 0, 10_000);

        OP_KILN_HEAT_TO_FE = builder
                .comment("FE equivalent per heat unit required by Rotary Kiln recipes.")
                .translation("config.crust_to_cosmos.server.op.kiln_heat_to_fe")
                .defineInRange("kiln_heat_to_fe", 350, 0, 10_000);

        OP_REV_FURNACE_FE_PER_TICK = builder
                .comment("FE/t equivalent for Reverberation Furnace roasting fuel.")
                .translation("config.crust_to_cosmos.server.op.rev_furnace_fe_per_tick")
                .defineInRange("rev_furnace_fe_per_tick", 80, 0, 2_000);

        OP_PELLETIZER_BINDER_FE = builder
                .comment("FE equivalent for Pelletizer implicit binding_agent consumption.")
                .translation("config.crust_to_cosmos.server.op.pelletizer_binder_fe")
                .defineInRange("pelletizer_binder_fe", 6_400, 0, 100_000);

        OP_ARC_ELECTRODE_WEAR_FE = builder
                .comment("FE equivalent for Arc Furnace graphite electrode wear per smelting step.")
                .translation("config.crust_to_cosmos.server.op.arc_electrode_wear_fe")
                .defineInRange("arc_electrode_wear_fe", 12_800, 0, 200_000);

        OP_DEFAULT_VOID_WASTE_FLUIDS = builder
                .comment("Automatically void chemical waste and sulfur dioxide output fluids on newly formed Ore Processors.")
                .translation("config.crust_to_cosmos.server.op.default_void_waste_fluids")
                .define("default_void_waste_fluids", true);

        OP_SKIP_COAL_ORES = builder
                .comment("Skip pure fuel coal ores (lignite, bituminous, anthracite) during automatic route compilation.")
                .translation("config.crust_to_cosmos.server.op.skip_coal_ores")
                .define("skip_coal_ores", true);

        builder.pop();

        builder.push("ie_extended");

        builder.push("precision_assembler");
        PA_MAX_PARALLEL = builder
                .comment("Maximum parallel crafts for the Precision Blueprint Assembly Line.")
                .translation("config.crust_to_cosmos.server.pa.max_parallel")
                .defineInRange("max_parallel", 8, 1, 32);
        PA_SPEED_MULTIPLIER = builder
                .comment("Speed multiplier applied to Precision Blueprint Assembly recipes.")
                .translation("config.crust_to_cosmos.server.pa.speed_multiplier")
                .defineInRange("speed_multiplier", 4.0, 0.25, 32.0);
        PA_ENERGY_MULTIPLIER = builder
                .comment("Energy multiplier applied to Precision Blueprint Assembly recipes.")
                .translation("config.crust_to_cosmos.server.pa.energy_multiplier")
                .defineInRange("energy_multiplier", 1.0, 0.1, 10.0);
        PA_MIN_PROCESS_TICKS = builder
                .comment("Minimum duration in ticks per Precision Blueprint Assembly batch.")
                .translation("config.crust_to_cosmos.server.pa.min_process_ticks")
                .defineInRange("min_process_ticks", 10, 1, 200);
        PA_ENERGY_CAPACITY = builder
                .comment("Internal FE buffer capacity of the Precision Blueprint Assembly Line.")
                .translation("config.crust_to_cosmos.server.pa.energy_capacity")
                .defineInRange("energy_capacity", 2_000_000L, 100_000L, Long.MAX_VALUE);
        PA_MAX_ENERGY_INPUT = builder
                .comment("Maximum FE/t accepted by the Precision Blueprint Assembly Line HV coil.")
                .translation("config.crust_to_cosmos.server.pa.max_energy_input")
                .defineInRange("max_energy_input", 64_000, 1_000, Integer.MAX_VALUE);
        builder.pop();

        builder.push("heavy_metal_press");
        HP_MAX_PARALLEL = builder
                .comment("Maximum parallel stamps per batch for the Heavy Multi-Station Metal Press.")
                .translation("config.crust_to_cosmos.server.hp.max_parallel")
                .defineInRange("max_parallel", 16, 1, 64);
        HP_SPEED_MULTIPLIER = builder
                .comment("Speed multiplier applied to Heavy Metal Press recipes.")
                .translation("config.crust_to_cosmos.server.hp.speed_multiplier")
                .defineInRange("speed_multiplier", 4.0, 0.25, 32.0);
        HP_ENERGY_MULTIPLIER = builder
                .comment("Energy multiplier applied to Heavy Metal Press recipes.")
                .translation("config.crust_to_cosmos.server.hp.energy_multiplier")
                .defineInRange("energy_multiplier", 1.0, 0.1, 10.0);
        HP_MIN_PROCESS_TICKS = builder
                .comment("Minimum duration in ticks per Heavy Metal Press batch.")
                .translation("config.crust_to_cosmos.server.hp.min_process_ticks")
                .defineInRange("min_process_ticks", 15, 1, 200);
        HP_ENERGY_CAPACITY = builder
                .comment("Internal FE buffer capacity of the Heavy Metal Press.")
                .translation("config.crust_to_cosmos.server.hp.energy_capacity")
                .defineInRange("energy_capacity", 2_000_000L, 100_000L, Long.MAX_VALUE);
        HP_MAX_ENERGY_INPUT = builder
                .comment("Maximum FE/t accepted by the Heavy Metal Press HV coil.")
                .translation("config.crust_to_cosmos.server.hp.max_energy_input")
                .defineInRange("max_energy_input", 64_000, 1_000, Integer.MAX_VALUE);
        builder.pop();

        builder.push("universal_processor");
        UP_MAX_PARALLEL = builder
                .comment("Maximum parallel operations per batch for the Universal High-Pressure Processor.")
                .translation("config.crust_to_cosmos.server.up.max_parallel")
                .defineInRange("max_parallel", 32, 1, 64);
        UP_SPEED_MULTIPLIER = builder
                .comment("Speed multiplier applied to Universal Processor recipes.")
                .translation("config.crust_to_cosmos.server.up.speed_multiplier")
                .defineInRange("speed_multiplier", 2.0, 0.25, 32.0);
        UP_ENERGY_MULTIPLIER = builder
                .comment("Energy multiplier applied to Universal Processor recipes.")
                .translation("config.crust_to_cosmos.server.up.energy_multiplier")
                .defineInRange("energy_multiplier", 1.0, 0.1, 10.0);
        UP_MIN_PROCESS_TICKS = builder
                .comment("Minimum duration in ticks per Universal Processor batch.")
                .translation("config.crust_to_cosmos.server.up.min_process_ticks")
                .defineInRange("min_process_ticks", 10, 1, 200);
        UP_ENERGY_CAPACITY = builder
                .comment("Internal FE buffer capacity of the Universal Processor.")
                .translation("config.crust_to_cosmos.server.up.energy_capacity")
                .defineInRange("energy_capacity", 4_000_000L, 100_000L, Long.MAX_VALUE);
        UP_MAX_ENERGY_INPUT = builder
                .comment("Maximum FE/t accepted by the Universal Processor HV coil.")
                .translation("config.crust_to_cosmos.server.up.max_energy_input")
                .defineInRange("max_energy_input", 128_000, 1_000, Integer.MAX_VALUE);
        UP_ENABLED_MODES = builder
                .comment("Enabled processing modes for the Universal Processor (squeezer, fermenter, refinery, bottling, mixer).")
                .translation("config.crust_to_cosmos.server.up.enabled_modes")
                .defineListAllowEmpty(
                        "enabled_modes",
                        List.of("squeezer", "fermenter", "refinery", "bottling", "mixer"),
                        () -> "squeezer",
                        obj -> obj instanceof String s && List.of("squeezer", "fermenter", "refinery", "bottling", "mixer").contains(s)
                );
        builder.pop();

        builder.push("hv_capacitor_bank");
        CAP_ENERGY_CAPACITY = builder
                .comment("Total internal energy capacity in FE (uses 64-bit long). Default: 100 GFE.")
                .translation("config.crust_to_cosmos.server.cap.energy_capacity")
                .defineInRange("energy_capacity", 100_000_000_000L, 10_000_000L, Long.MAX_VALUE);
        builder.pop();

        builder.pop();

        SPEC = builder.build();
    }

    private CtcServerConfig() {
    }
}
