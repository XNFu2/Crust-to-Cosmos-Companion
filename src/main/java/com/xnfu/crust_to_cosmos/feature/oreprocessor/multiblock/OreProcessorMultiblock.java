package com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.resources.ResourceLocation;

/**
 * IE TemplateMultiblock definition for the 15x8x9 Integrated Ore Processing Plant.
 * Automatically discovered by Engineer's Hammer, Engineer's Manual, and jeimultiblocks.
 */
public class OreProcessorMultiblock extends CtcTemplateMultiblock {
    public static final ResourceLocation TEMPLATE_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/ore_processor");

    public static final OreProcessorMultiblock INSTANCE = new OreProcessorMultiblock();

    private OreProcessorMultiblock() {
        super(TEMPLATE_ID, OreProcessorStructure.INSTANCE, 5.5F, OreProcessorRegistration.MULTIBLOCK);
    }
}
