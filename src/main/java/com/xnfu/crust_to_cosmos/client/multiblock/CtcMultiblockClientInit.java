package com.xnfu.crust_to_cosmos.client.multiblock;

import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * Shared client bootstrap for all Crust to Cosmos IE multiblocks.
 * Registers unified geometry loaders (in-world dynamic parts + 3D miniature items),
 * cache invalidation on resource reload, and manual preview factory.
 */
public final class CtcMultiblockClientInit {
    private static boolean initialized = false;

    private CtcMultiblockClientInit() {
    }

    public static void init(IEventBus modEventBus) {
        if (initialized) {
            return;
        }
        initialized = true;

        CtcTemplateMultiblock.setClientManualDataFactory(CtcMultiblockManualData::new);

        modEventBus.addListener(CtcMultiblockClientInit::registerGeometryLoaders);
        modEventBus.addListener(CtcMultiblockClientInit::onBakingCompleted);
    }

    private static void registerGeometryLoaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(CtcMultiblockPartBakedModel.LOADER_ID, CtcMultiblockPartBakedModel.Loader.INSTANCE);
        event.register(CtcMultiblockItemBakedModel.LOADER_ID, CtcMultiblockItemBakedModel.Loader.INSTANCE);
    }

    private static void onBakingCompleted(ModelEvent.BakingCompleted event) {
        CtcMultiblockItemBakedModel.invalidateAllCaches();
        CtcMultiblockManualData.invalidateAllCaches();
    }
}
