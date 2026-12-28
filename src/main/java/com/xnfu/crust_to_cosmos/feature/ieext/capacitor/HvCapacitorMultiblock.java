package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.resources.ResourceLocation;

public class HvCapacitorMultiblock extends CtcTemplateMultiblock {
    public static final ResourceLocation TEMPLATE_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/hv_capacitor_bank");

    public static final HvCapacitorMultiblock INSTANCE = new HvCapacitorMultiblock();

    private HvCapacitorMultiblock() {
        super(TEMPLATE_ID, HvCapacitorStructure.INSTANCE, 10.0F, IeExtRegistration.HV_CAPACITOR);
    }
}
