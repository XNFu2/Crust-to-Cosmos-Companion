package com.xnfu.crust_to_cosmos.client.oreprocessor;

import blusunrize.immersiveengineering.api.ManualHelper;
import blusunrize.lib.manual.ManualInstance;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorMenu;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorScreen;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Thin client-side wiring for the Integrated Ore Processing Plant.
 * Shared geometry loaders, standalone sub-models, and manual preview factory
 * live in {@link com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockClientInit}.
 */
public final class OreProcessorClientInit {
    private OreProcessorClientInit() {
    }

    public static void init(IEventBus modEventBus) {
        ModNetwork.setOreProcessorSyncHandler(payload -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.containerMenu instanceof OreProcessorMenu menu) {
                menu.applySyncPayload(payload);
            }
        });

        modEventBus.addListener(OreProcessorClientInit::registerRenderers);
        modEventBus.addListener(OreProcessorClientInit::registerScreens);
        modEventBus.addListener(OreProcessorClientInit::onClientSetup);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> OreProcessorRecipeCache.clearClient());
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                OreProcessorRegistration.MULTIBLOCK.masterBE().get(),
                ctx -> new OreProcessorRenderer()
        );
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(OreProcessorRegistration.MENU_TYPE.get(), OreProcessorScreen::new);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(OreProcessorClientInit::registerManualEntry);
    }

    private static void registerManualEntry() {
        try {
            ManualInstance manual = ManualHelper.getManual();
            if (manual == null) {
                return;
            }
            var category = manual.getRoot().getOrCreateSubnode(
                    ResourceLocation.fromNamespaceAndPath("immersiveengineering", ManualHelper.CAT_HEAVY_MACHINERY)
            );
            ResourceLocation entryId = ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor");
            manual.addEntry(category, entryId);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[OreProcessor] Could not register Engineer's Manual entry: {}", t.getMessage());
        }
    }
}
