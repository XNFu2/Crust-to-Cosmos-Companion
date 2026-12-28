package com.xnfu.crust_to_cosmos.feature.ieext.common;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.blocks.MultiblockRegistration;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.ComparatorManager;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockItem;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockPartBlock;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.multiblock.ItemFeedPartBlock;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerLogic;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerMenu;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerMultiblock;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerState;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblyRecipe;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorLogic;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorMenu;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorMultiblock;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorState;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressLogic;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressMenu;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressMultiblock;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressState;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorLogic;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorMenu;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorMultiblock;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorState;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Registers the IE Extended multiblocks (pure IE dependency — no IG required),
 * using {@link MultiblockItem} so they behave identically to native IE multiblocks.
 */
public final class IeExtRegistration {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, CrustToCosmosCompanion.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, CrustToCosmosCompanion.MODID);

    public static Supplier<RecipeType<PrecisionAssemblyRecipe>> PRECISION_ASSEMBLY_TYPE;
    public static Supplier<RecipeSerializer<PrecisionAssemblyRecipe>> PRECISION_ASSEMBLY_SERIALIZER;

    public static MultiblockRegistration<HvCapacitorState> HV_CAPACITOR;
    public static MultiblockRegistration<HeavyPressState> HEAVY_PRESS;
    public static MultiblockRegistration<UniversalProcessorState> UNIVERSAL_PROCESSOR;
    public static MultiblockRegistration<PrecisionAssemblerState> PRECISION_ASSEMBLER;

    public static Supplier<MenuType<HvCapacitorMenu>> HV_CAPACITOR_MENU;
    public static Supplier<MenuType<HeavyPressMenu>> HEAVY_PRESS_MENU;
    public static Supplier<MenuType<UniversalProcessorMenu>> UNIVERSAL_PROCESSOR_MENU;
    public static Supplier<MenuType<PrecisionAssemblerMenu>> PRECISION_ASSEMBLER_MENU;

    private static boolean initialized = false;

    private IeExtRegistration() {
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static void init(IEventBus modEventBus) {
        if (initialized) {
            return;
        }
        initialized = true;

        CtcStructureRegistry.register(PrecisionAssemblerStructure.INSTANCE);
        CtcStructureRegistry.register(HeavyPressStructure.INSTANCE);
        CtcStructureRegistry.register(UniversalProcessorStructure.INSTANCE);
        CtcStructureRegistry.register(HvCapacitorStructure.INSTANCE);

        RECIPE_TYPES.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);

        PRECISION_ASSEMBLY_TYPE = RECIPE_TYPES.register(
                "precision_assembly",
                () -> RecipeType.simple(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "precision_assembly"))
        );
        PRECISION_ASSEMBLY_SERIALIZER = RECIPE_SERIALIZERS.register(
                "precision_assembly",
                PrecisionAssemblyRecipe.Serializer::new
        );

        HV_CAPACITOR_MENU = ModRegistry.MENUS.register("hv_capacitor_bank",
                () -> IMenuTypeExtension.create(HvCapacitorMenu::new));
        HEAVY_PRESS_MENU = ModRegistry.MENUS.register("heavy_metal_press",
                () -> IMenuTypeExtension.create(HeavyPressMenu::new));
        UNIVERSAL_PROCESSOR_MENU = ModRegistry.MENUS.register("universal_processor",
                () -> IMenuTypeExtension.create(UniversalProcessorMenu::new));
        PRECISION_ASSEMBLER_MENU = ModRegistry.MENUS.register("precision_assembler",
                () -> IMenuTypeExtension.create(PrecisionAssemblerMenu::new));

        List<Consumer<IEventBus>> busHooks = new ArrayList<>();
        BlockBehaviour.Properties partProps = BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(4.5F, 12.0F)
                .sound(SoundType.METAL)
                .noOcclusion()
                .isViewBlocking((st, lvl, p) -> false)
                .requiresCorrectToolForDrops();

        HV_CAPACITOR = MultiblockRegistration.builder(
                        new HvCapacitorLogic(),
                        ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "hv_capacitor_bank"))
                .notMirrored()
                .redstoneAware()
                .withComparator()
                .defaultBEs(ModRegistry.BLOCK_ENTITIES)
                .customBlock(ModRegistry.BLOCKS, ModRegistry.ITEMS,
                        reg -> new MultiblockPartBlock<>(partProps, reg),
                        MultiblockItem::new)
                .structure(() -> HvCapacitorMultiblock.INSTANCE)
                .selfWrappingComponent(new RedstoneControl<>(HvCapacitorState::rsState, HvCapacitorStructure.REDSTONE_POS))
                .selfWrappingComponent(ComparatorManager.makeSimple(HvCapacitorState::getComparatorOutput, HvCapacitorStructure.COMPARATOR_POS))
                .build(busHooks::add);

        HEAVY_PRESS = MultiblockRegistration.builder(
                        new HeavyPressLogic(),
                        ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "heavy_metal_press"))
                .notMirrored()
                .redstoneAware()
                .withComparator()
                .defaultBEs(ModRegistry.BLOCK_ENTITIES)
                .customBlock(ModRegistry.BLOCKS, ModRegistry.ITEMS,
                        reg -> new ItemFeedPartBlock<>(partProps, reg, HeavyPressStructure.INSTANCE),
                        MultiblockItem::new)
                .structure(() -> HeavyPressMultiblock.INSTANCE)
                .selfWrappingComponent(new RedstoneControl<>(HeavyPressState::rsState, HeavyPressStructure.REDSTONE_POS))
                .selfWrappingComponent(ComparatorManager.makeSimple(HeavyPressState::getComparatorOutput, HeavyPressStructure.COMPARATOR_POS))
                .build(busHooks::add);

        UNIVERSAL_PROCESSOR = MultiblockRegistration.builder(
                        new UniversalProcessorLogic(),
                        ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "universal_processor"))
                .notMirrored()
                .redstoneAware()
                .withComparator()
                .defaultBEs(ModRegistry.BLOCK_ENTITIES)
                .customBlock(ModRegistry.BLOCKS, ModRegistry.ITEMS,
                        reg -> new MultiblockPartBlock<>(partProps, reg),
                        MultiblockItem::new)
                .structure(() -> UniversalProcessorMultiblock.INSTANCE)
                .selfWrappingComponent(new RedstoneControl<>(UniversalProcessorState::rsState, UniversalProcessorStructure.REDSTONE_POS))
                .selfWrappingComponent(ComparatorManager.makeSimple(UniversalProcessorState::getComparatorOutput, UniversalProcessorStructure.COMPARATOR_POS))
                .build(busHooks::add);

        PRECISION_ASSEMBLER = MultiblockRegistration.builder(
                        new PrecisionAssemblerLogic(),
                        ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "precision_assembler"))
                .notMirrored()
                .redstoneAware()
                .withComparator()
                .defaultBEs(ModRegistry.BLOCK_ENTITIES)
                .customBlock(ModRegistry.BLOCKS, ModRegistry.ITEMS,
                        reg -> new ItemFeedPartBlock<>(partProps, reg, PrecisionAssemblerStructure.INSTANCE),
                        MultiblockItem::new)
                .structure(() -> PrecisionAssemblerMultiblock.INSTANCE)
                .selfWrappingComponent(new RedstoneControl<>(PrecisionAssemblerState::rsState, PrecisionAssemblerStructure.REDSTONE_POS))
                .selfWrappingComponent(ComparatorManager.makeSimple(PrecisionAssemblerState::getComparatorOutput, PrecisionAssemblerStructure.COMPARATOR_POS))
                .build(busHooks::add);

        for (Consumer<IEventBus> hook : busHooks) {
            hook.accept(modEventBus);
        }

        modEventBus.addListener(IeExtRegistration::onCommonSetup);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            MultiblockHandler.registerMultiblock(PrecisionAssemblerMultiblock.INSTANCE);
            MultiblockHandler.registerMultiblock(HeavyPressMultiblock.INSTANCE);
            MultiblockHandler.registerMultiblock(UniversalProcessorMultiblock.INSTANCE);
            MultiblockHandler.registerMultiblock(HvCapacitorMultiblock.INSTANCE);
        });
    }
}
