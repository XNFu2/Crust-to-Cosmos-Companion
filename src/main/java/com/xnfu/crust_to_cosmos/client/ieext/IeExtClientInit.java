package com.xnfu.crust_to_cosmos.client.ieext;

import blusunrize.immersiveengineering.api.ManualHelper;
import blusunrize.lib.manual.ManualInstance;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtActionHandler;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/**
 * Client-side wiring for IE Extended multiblocks.
 * Shared geometry loaders, standalone sub-models, and manual preview factory
 * live in {@link com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockClientInit}.
 */
public final class IeExtClientInit {
    private IeExtClientInit() {
    }

    public static void init(IEventBus modEventBus) {
        ModNetwork.setIeExtSyncHandler(payload -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.containerMenu instanceof IeExtActionHandler handler
                    && handler.getMachineKind() == payload.machineKind()
                    && handler.getMasterPos().equals(payload.masterPos())) {
                handler.applyIeExtSync(payload.data());
            }
        });

        modEventBus.addListener(IeExtClientInit::registerRenderers);
        modEventBus.addListener(IeExtClientInit::registerScreens);
        modEventBus.addListener(IeExtClientInit::onClientSetup);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(IeExtRegistration.HV_CAPACITOR.masterBE().get(), ctx -> new HvCapacitorBankRenderer());
        event.registerBlockEntityRenderer(IeExtRegistration.HEAVY_PRESS.masterBE().get(), ctx -> new HeavyMetalPressRenderer());
        event.registerBlockEntityRenderer(IeExtRegistration.UNIVERSAL_PROCESSOR.masterBE().get(), ctx -> new UniversalProcessorRenderer());
        event.registerBlockEntityRenderer(IeExtRegistration.PRECISION_ASSEMBLER.masterBE().get(), ctx -> new PrecisionAssemblerRenderer());
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(IeExtRegistration.HV_CAPACITOR_MENU.get(), HvCapacitorScreen::new);
        event.register(IeExtRegistration.HEAVY_PRESS_MENU.get(), HeavyPressScreen::new);
        event.register(IeExtRegistration.UNIVERSAL_PROCESSOR_MENU.get(), UniversalProcessorScreen::new);
        event.register(IeExtRegistration.PRECISION_ASSEMBLER_MENU.get(), PrecisionAssemblerScreen::new);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(IeExtClientInit::registerManualEntries);
    }

    private static void registerManualEntries() {
        try {
            ManualInstance manual = ManualHelper.getManual();
            if (manual == null) return;
            var heavyCat = manual.getRoot().getOrCreateSubnode(
                    ResourceLocation.fromNamespaceAndPath("immersiveengineering", ManualHelper.CAT_HEAVY_MACHINERY));
            var elecCat = manual.getRoot().getOrCreateSubnode(
                    ResourceLocation.fromNamespaceAndPath("immersiveengineering", ManualHelper.CAT_ELECTRICAL_GRIDS));

            manual.addEntry(heavyCat, ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "precision_assembler"));
            manual.addEntry(heavyCat, ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "heavy_metal_press"));
            manual.addEntry(heavyCat, ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "universal_processor"));
            manual.addEntry(elecCat, ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "hv_capacitor_bank"));
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[IeExt] Could not register Engineer's Manual entries: {}", t.getMessage());
        }
    }
}
