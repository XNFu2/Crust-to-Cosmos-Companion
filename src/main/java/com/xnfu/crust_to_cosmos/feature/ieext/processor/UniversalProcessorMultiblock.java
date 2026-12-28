package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.resources.ResourceLocation;

public class UniversalProcessorMultiblock extends CtcTemplateMultiblock {
    public static final ResourceLocation TEMPLATE_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/universal_processor");

    public static final UniversalProcessorMultiblock INSTANCE = new UniversalProcessorMultiblock();

    private UniversalProcessorMultiblock() {
        super(TEMPLATE_ID, UniversalProcessorStructure.INSTANCE, 11.0F, IeExtRegistration.UNIVERSAL_PROCESSOR);
    }
}
