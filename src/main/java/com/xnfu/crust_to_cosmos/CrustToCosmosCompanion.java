package com.xnfu.crust_to_cosmos;

import com.xnfu.crust_to_cosmos.feature.flint.FlintTools;
import com.mojang.logging.LogUtils;
import com.xnfu.crust_to_cosmos.client.advanced.AdvancedClientInit;
import com.xnfu.crust_to_cosmos.client.ieext.IeExtClientInit;
import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockClientInit;
import com.xnfu.crust_to_cosmos.client.oreprocessor.OreProcessorClientInit;
import com.xnfu.crust_to_cosmos.command.CtcCommands;
import com.xnfu.crust_to_cosmos.compat.ie.IeRecipeSyncFix;
import com.xnfu.crust_to_cosmos.compat.xaero.XaeroCompat;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import com.xnfu.crust_to_cosmos.feature.radar.client.GeologicalRadarScreen;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinDiscoveryEvents;
import com.xnfu.crust_to_cosmos.feature.worldgen.IgAssociatedVeinFeature;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(CrustToCosmosCompanion.MODID)
public class CrustToCosmosCompanion {
    public static final String MODID = "crust_to_cosmos";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CrustToCosmosCompanion(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, CtcServerConfig.SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, CtcClientConfig.SPEC);

        FlintTools.register(modEventBus, NeoForge.EVENT_BUS);
        ModRegistry.register(modEventBus);
        AdvancedMachine.register(modEventBus);
        modEventBus.addListener(ModNetwork::register);

        NeoForge.EVENT_BUS.addListener(CtcCommands::register);
        VeinDiscoveryEvents.register(NeoForge.EVENT_BUS);

        if (ModList.get().isLoaded("immersivegeology")) {
            IgAssociatedVeinFeature.register(modEventBus);
        }

        if (ModList.get().isLoaded("immersiveengineering")) {
            IeRecipeSyncFix.register(NeoForge.EVENT_BUS);
            IeExtRegistration.init(modEventBus);
            modEventBus.addListener(com.xnfu.crust_to_cosmos.test.MultiblockGameTests::register);
            if (ModList.get().isLoaded("immersivegeology")) {
                OreProcessorRegistration.init(modEventBus, NeoForge.EVENT_BUS);
            }
        }

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.init(modEventBus, modContainer);
        }
    }

    private static final class ClientBootstrap {
        private static void init(IEventBus modEventBus, ModContainer modContainer) {
            modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
            modEventBus.addListener(ClientBootstrap::registerScreens);
            AdvancedClientInit.init(modEventBus);
            if (ModList.get().isLoaded("immersiveengineering")) {
                CtcMultiblockClientInit.init(modEventBus);
                IeExtClientInit.init(modEventBus);
                if (ModList.get().isLoaded("immersivegeology")) OreProcessorClientInit.init(modEventBus);
            }
            XaeroCompat.initClient(modEventBus);
        }

        private static void registerScreens(RegisterMenuScreensEvent event) {
            event.register(ModRegistry.GEOLOGICAL_RADAR_MENU.get(), GeologicalRadarScreen::new);
        }
    }
}
