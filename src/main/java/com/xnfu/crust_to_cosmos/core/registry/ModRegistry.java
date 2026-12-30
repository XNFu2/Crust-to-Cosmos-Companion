package com.xnfu.crust_to_cosmos.core.registry;

import com.xnfu.crust_to_cosmos.feature.flint.FlintTools;
import com.mojang.serialization.Codec;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarBlock;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarBlockEntity;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarItem;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarMenu;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/**
 * Deferred registers and capability wiring for Crust to Cosmos blocks, items,
 * data components, block entities, menus, and creative tab.
 */
public final class ModRegistry {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, CrustToCosmosCompanion.MODID);
    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(CrustToCosmosCompanion.MODID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(CrustToCosmosCompanion.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CrustToCosmosCompanion.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, CrustToCosmosCompanion.MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CrustToCosmosCompanion.MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RADAR_ENERGY =
            DATA_COMPONENTS.registerComponentType(
                    "radar_energy",
                    builder -> builder.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT)
            );

    public static final DeferredBlock<GeologicalRadarBlock> GEOLOGICAL_RADAR_BLOCK =
            BLOCKS.register("geological_radar", GeologicalRadarBlock::new);

    public static final DeferredItem<GeologicalRadarItem> GEOLOGICAL_RADAR_ITEM =
            ITEMS.register("geological_radar", () -> new GeologicalRadarItem(GEOLOGICAL_RADAR_BLOCK.get()));

    public static final Supplier<BlockEntityType<GeologicalRadarBlockEntity>> GEOLOGICAL_RADAR_BE =
            BLOCK_ENTITIES.register(
                    "geological_radar",
                    () -> BlockEntityType.Builder.of(
                            GeologicalRadarBlockEntity::new,
                            GEOLOGICAL_RADAR_BLOCK.get()
                    ).build(null)
            );

    public static final Supplier<MenuType<GeologicalRadarMenu>> GEOLOGICAL_RADAR_MENU =
            MENUS.register(
                    "geological_radar",
                    () -> IMenuTypeExtension.create(GeologicalRadarMenu::new)
            );

    public static final Supplier<CreativeModeTab> CTC_TAB =
            CREATIVE_TABS.register(
                    "main",
                    () -> CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.crust_to_cosmos"))
                            .icon(() -> new ItemStack(GEOLOGICAL_RADAR_ITEM.get()))
                            .displayItems((params, output) -> {
                                output.accept(GEOLOGICAL_RADAR_ITEM.get());
                                FlintTools.addToTab(output);
                                com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine.addToTab(output);
                                if (ModList.get().isLoaded("immersiveengineering")) {
                                    output.accept(com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration.PRECISION_ASSEMBLER.blockItem().get());
                                    output.accept(com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration.HEAVY_PRESS.blockItem().get());
                                    output.accept(com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration.UNIVERSAL_PROCESSOR.blockItem().get());
                                    output.accept(com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration.HV_CAPACITOR.blockItem().get());
                                }
                                if (ModList.get().isLoaded("immersiveengineering") && ModList.get().isLoaded("immersivegeology")) {
                                    output.accept(com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration.MULTIBLOCK.blockItem().get());
                                }
                            })
                            .build()
            );

    private ModRegistry() {
    }

    public static void register(IEventBus modEventBus) {
        DATA_COMPONENTS.register(modEventBus);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(ModRegistry::registerCapabilities);
        modEventBus.addListener(ModRegistry::addToCreativeTabs);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                GEOLOGICAL_RADAR_BE.get(),
                (be, side) -> {
                    if (be.getBlockState().getValue(GeologicalRadarBlock.HALF) != DoubleBlockHalf.LOWER) {
                        return null;
                    }
                    if (side == Direction.UP) {
                        return null;
                    }
                    return be.getEnergyStorage();
                }
        );

        event.registerItem(
                Capabilities.EnergyStorage.ITEM,
                (stack, context) -> new GeologicalRadarItem.ItemEnergyStorage(stack),
                GEOLOGICAL_RADAR_ITEM.get()
        );
    }

    private static void addToCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(GEOLOGICAL_RADAR_ITEM.get());
        }
    }
}
