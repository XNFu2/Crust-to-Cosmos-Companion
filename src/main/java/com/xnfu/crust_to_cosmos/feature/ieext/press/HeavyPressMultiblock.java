package com.xnfu.crust_to_cosmos.feature.ieext.press;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.resources.ResourceLocation;

public class HeavyPressMultiblock extends CtcTemplateMultiblock {
    public static final ResourceLocation TEMPLATE_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/heavy_metal_press");

    public static final HeavyPressMultiblock INSTANCE = new HeavyPressMultiblock();

    private HeavyPressMultiblock() {
        super(TEMPLATE_ID, HeavyPressStructure.INSTANCE, 7.0F, IeExtRegistration.HEAVY_PRESS);
    }
}
