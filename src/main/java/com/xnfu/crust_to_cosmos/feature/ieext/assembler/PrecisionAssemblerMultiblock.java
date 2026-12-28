package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.resources.ResourceLocation;

public class PrecisionAssemblerMultiblock extends CtcTemplateMultiblock {
    public static final ResourceLocation TEMPLATE_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/precision_assembler");

    public static final PrecisionAssemblerMultiblock INSTANCE = new PrecisionAssemblerMultiblock();

    private PrecisionAssemblerMultiblock() {
        super(TEMPLATE_ID, PrecisionAssemblerStructure.INSTANCE, 12.0F, IeExtRegistration.PRECISION_ASSEMBLER);
    }
}
