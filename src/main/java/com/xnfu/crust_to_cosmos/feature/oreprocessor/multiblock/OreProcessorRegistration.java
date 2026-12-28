package com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.blocks.MultiblockRegistration;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.ComparatorManager;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockItem;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockPartBlock;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorMenu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Registers the Integrated Ore Processing Plant multiblock (100% native IE/IG blocks,
 * {@link MultiblockItem} for JEI/preview), menu type, and recipe compilation lifecycle listeners.
 */
public final class OreProcessorRegistration {
    public static Supplier<MenuType<OreProcessorMenu>> MENU_TYPE;
    public static MultiblockRegistration<OreProcessorState> MULTIBLOCK;

    private static boolean initialized = false;

    private OreProcessorRegistration() {
    }

    public static void init(IEventBus modEventBus, IEventBus forgeEventBus) {
        if (initialized) {
            return;
        }
        initialized = true;

        CtcStructureRegistry.register(OreProcessorStructure.INSTANCE);

        MENU_TYPE = ModRegistry.MENUS.register("ore_processor",
                () -> IMenuTypeExtension.create(OreProcessorMenu::new));

        List<Consumer<IEventBus>> busHooks = new ArrayList<>();
        BlockBehaviour.Properties partProps = BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(5.0F, 15.0F)
                .sound(SoundType.METAL)
                .noOcclusion()
                .isViewBlocking((state, level, pos) -> false)
                .requiresCorrectToolForDrops();

        MULTIBLOCK = MultiblockRegistration.builder(
                        new OreProcessorLogic(),
                        ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor"))
                .notMirrored()
                .redstoneAware()
                .withComparator()
                .defaultBEs(ModRegistry.BLOCK_ENTITIES)
                .customBlock(
                        ModRegistry.BLOCKS,
                        ModRegistry.ITEMS,
                        reg -> new MultiblockPartBlock<>(partProps, reg),
                        MultiblockItem::new
                )
                .structure(() -> OreProcessorMultiblock.INSTANCE)
                .selfWrappingComponent(new RedstoneControl<>(OreProcessorState::rsState, OreProcessorStructure.REDSTONE_POS))
                .selfWrappingComponent(ComparatorManager.makeSimple(OreProcessorState::getComparatorOutput, OreProcessorStructure.COMPARATOR_POS))
                .build(busHooks::add);

        for (Consumer<IEventBus> hook : busHooks) {
            hook.accept(modEventBus);
        }

        modEventBus.addListener(OreProcessorRegistration::onCommonSetup);

        forgeEventBus.addListener(OreProcessorRegistration::onServerStarted);
        forgeEventBus.addListener(OreProcessorRegistration::onServerStopping);
        forgeEventBus.addListener(OreProcessorRegistration::onDatapackSync);
    }

    public static boolean isInitialized() {
        return initialized;
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> MultiblockHandler.registerMultiblock(OreProcessorMultiblock.INSTANCE));
    }

    private static void onServerStarted(ServerStartedEvent event) {
        OreProcessorRecipeCache.compileServer(event.getServer());
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        OreProcessorRecipeCache.clearServer();
    }

    private static void onDatapackSync(OnDatapackSyncEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            // /reload completed: recompile & push to all online players
            var server = event.getPlayerList().getServer();
            OreProcessorRecipeCache.compileServer(server);
            ModNetwork.sendOreProcessorRoutesToAll(server, OreProcessorRecipeCache.getAllRoutes());
        } else {
            // Player logged in: push compiled route snapshot for GUI & JEI
            ModNetwork.sendOreProcessorRoutes(player, OreProcessorRecipeCache.getAllRoutes());
        }
    }
}
