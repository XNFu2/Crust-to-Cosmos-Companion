package com.xnfu.crust_to_cosmos.compat.jade;

import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockBlockEntityDummy;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockBlockEntityMaster;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockPartBlock;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import net.neoforged.fml.ModList;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Soft-dependency Jade plugin for the Integrated Ore Processing Plant
 * and all four IE Extended multiblocks.
 */
@WailaPlugin
public class CtcJadePlugin implements IWailaPlugin {
    private static boolean isOreProcessorEnabled() {
        return ModList.get().isLoaded("immersiveengineering")
                && ModList.get().isLoaded("immersivegeology")
                && OreProcessorRegistration.isInitialized();
    }

    private static boolean isIeExtEnabled() {
        return ModList.get().isLoaded("immersiveengineering")
                && IeExtRegistration.isInitialized();
    }

    @Override
    public void register(IWailaCommonRegistration registration) {
        if (isOreProcessorEnabled()) {
            registration.registerBlockDataProvider(OreProcessorJadeProvider.INSTANCE, MultiblockBlockEntityMaster.class);
            registration.registerBlockDataProvider(OreProcessorJadeProvider.INSTANCE, MultiblockBlockEntityDummy.class);
        }
        if (isIeExtEnabled()) {
            registration.registerBlockDataProvider(IeExtJadeProvider.INSTANCE, MultiblockBlockEntityMaster.class);
            registration.registerBlockDataProvider(IeExtJadeProvider.INSTANCE, MultiblockBlockEntityDummy.class);
        }
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        if (isOreProcessorEnabled()) {
            registration.registerBlockComponent(OreProcessorJadeProvider.INSTANCE, MultiblockPartBlock.class);
        }
        if (isIeExtEnabled()) {
            registration.registerBlockComponent(IeExtJadeProvider.INSTANCE, MultiblockPartBlock.class);
        }
    }
}
