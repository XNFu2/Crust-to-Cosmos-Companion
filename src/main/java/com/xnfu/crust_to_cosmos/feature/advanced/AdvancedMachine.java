package com.xnfu.crust_to_cosmos.feature.advanced;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Supplier;

import static com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole.*;

/** Registration and immutable blueprints shared between the controller, capability ports and guide. */
public enum AdvancedMachine {
    SEPARATOR("electromagnetic_separator", "electromagnetic_controller", new BlockPos(5, 2, 10), new BlockPos(3, 1, 6)),
    TOWER("plasma_refining_tower", "plasma_controller", new BlockPos(4, 2, 8), new BlockPos(2, 1, 4));

    public static final class Layout extends MachineLayout {
        public final BlockPos input, output, fluid, power;
        final List<BlockPos> bays;
        private final List<BlockPos> allPorts;

        private Layout(String key, BlockPos master, String folder) {
            super(key, master, folder);
            if (!master.equals(triggerPos())) throw new IllegalStateException("Misplaced controller for " + key);
            input = single(PORT_INPUT_ITEM);
            output = single(PORT_OUTPUT_ITEM);
            fluid = single(PORT_INPUT_FLUID);
            power = single(PORT_ENERGY_HV);
            redstonePos();
            comparatorPos();
            int x = sizeX() / 2, z = sizeZ() - 1;
            bays = List.of(new BlockPos(x - 1, 1, z), new BlockPos(x + 1, 1, z),
                    new BlockPos(x - 1, 1, 0), new BlockPos(x + 1, 1, 0));
            var ports = new ArrayList<>(List.of(input, output, fluid, power));
            ports.addAll(bays);
            allPorts = List.copyOf(ports);
        }

        public BlockPos world(BlockPos anchor, BlockPos local, Rotation rotation) {
            return world(anchor, local, rotation, null);
        }

        // Scans use one cursor. Never retain it or pass it to permission/event callbacks.
        BlockPos world(BlockPos anchor, BlockPos local, Rotation rotation, BlockPos.MutableBlockPos cursor) {
            int dx = local.getX() - masterPos().getX(), dz = local.getZ() - masterPos().getZ();
            int x = anchor.getX(), z = anchor.getZ();
            int y = anchor.getY() + local.getY() - masterPos().getY();
            switch (rotation) {
                case NONE -> { x += dx; z += dz; }
                case CLOCKWISE_90 -> { x -= dz; z += dx; }
                case CLOCKWISE_180 -> { x -= dx; z -= dz; }
                case COUNTERCLOCKWISE_90 -> { x += dz; z -= dx; }
            }
            return cursor == null ? new BlockPos(x, y, z) : cursor.set(x, y, z);
        }

        List<BlockPos> ports() { return allPorts; }
    }

    private static final String MOD = CrustToCosmosCompanion.MODID;
    private static final List<Supplier<? extends Item>> COMPONENTS = new ArrayList<>();
    private static final List<Supplier<? extends Block>> MATERIALS = new ArrayList<>();
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, MOD);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD);

    public final ResourceLocation id;
    public final Layout layout;
    final Layout legacy, previous, v060, v061;
    final List<BlockPos> componentPositions, volume, oldChecks;
    final AdvancedLogic logic = new AdvancedLogic();
    private final String controllerId;
    private Supplier<? extends Item> controller, displayItem;
    private Supplier<? extends AdvancedPartBlock> part;
    private Supplier<BlockEntityType<AdvancedBlockEntity>> master, proxy;
    private Supplier<RecipeType<AdvancedRecipe>> type;
    private Supplier<RecipeSerializer<AdvancedRecipe>> serializer;
    private Supplier<MenuType<AdvancedMenu>> menu;

    AdvancedMachine(String key, String controllerId, BlockPos anchor, BlockPos oldAnchor) {
        id = ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, key);
        layout = new Layout(key, anchor, "structure/multiblocks");
        legacy = new Layout(key, oldAnchor, "legacy/v020");
        previous = new Layout(key, anchor, "legacy/v051");
        v060 = new Layout(key, anchor, "legacy/v060");
        v061 = new Layout(key, anchor, "legacy/v061");
        // Component assemblies persist the material in the block itself. Both old versions
        // used the same save marker, so teardown checks the union and verifies each owner.
        var positions = new LinkedHashSet<>(layout.getBlueprint().keySet());
        positions.addAll(v061.getBlueprint().keySet());
        positions.addAll(v060.getBlueprint().keySet());
        componentPositions = List.copyOf(positions);
        for (var old : List.of(v061, v060)) {
            if (old.sizeX() != layout.sizeX() || old.sizeY() != layout.sizeY() || old.sizeZ() != layout.sizeZ()
                    || !old.masterPos().equals(layout.masterPos()))
                throw new IllegalStateException("Incompatible component bounds for " + key);
        }
        // Keep the canonical builder order. For the two old candidates only, test
        // a distinguishing material first, then check every other cell including air.
        volume = BlockPos.betweenClosedStream(0, 0, 0, layout.sizeX() - 1, layout.sizeY() - 1,
                layout.sizeZ() - 1).map(BlockPos::immutable).toList();
        var checks = new ArrayList<>(volume);
        for (var pos : volume) {
            var current = layout.getBlueprint().get(pos);
            if (current != null && !AdvancedSocket.isBay(layout, pos)
                    && !current.equals(v061.getBlueprint().get(pos))
                    && !current.equals(v060.getBlueprint().get(pos))) {
                checks.remove(pos);
                checks.addFirst(pos);
                break;
            }
        }
        oldChecks = List.copyOf(checks);
        this.controllerId = controllerId;
    }

    public RecipeType<AdvancedRecipe> type() { return type.get(); }
    public RecipeSerializer<AdvancedRecipe> serializer() { return serializer.get(); }
    public MenuType<AdvancedMenu> menu() { return menu.get(); }
    public Item controller() { return controller.get(); }
    public Item item() { return displayItem.get(); }
    public Block block() { return part.get(); }
    public BlockEntityType<AdvancedBlockEntity> blockEntityType() { return master.get(); }
    BlockEntityType<AdvancedBlockEntity> proxyType() { return proxy.get(); }
    public Component title() { return Component.translatable(id.toLanguageKey("block")); }

    public static Rotation rotation(Direction front) { return AdvancedAssembly.rotation(front); }

    @FunctionalInterface
    public interface PreviewHandler {
        void toggle(AdvancedMachine machine, BlockPos anchor, Direction front);
    }

    // Registered only by the client. Keep the common controller independent of client classes.
    private static PreviewHandler preview;

    public static void setPreviewHandler(PreviewHandler handler) { preview = handler; }

    void togglePreview(BlockPos anchor, Direction front) {
        if (preview != null) preview.toggle(this, anchor, front);
    }

    static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 15f)
                .sound(SoundType.METAL).requiresCorrectToolForDrops();
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        SERIALIZERS.register(bus);
        COMPONENTS.add(ModRegistry.ITEMS.register("assembly_tool", AssemblyToolItem::new));
        for (String component : List.of("advanced_casing", "core_frame", "field_winding",
                "torch_insulator", "containment_glass", "flux_port", "item_inlet", "item_outlet",
                "fluid_inlet", "energy_inlet", "parallel_module", "speed_module", "efficiency_module")) {
            var properties = metal().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
            if (component.equals("containment_glass")) properties.noOcclusion().sound(SoundType.GLASS);
            if (component.equals("field_winding") || component.equals("torch_insulator"))
                properties.lightLevel(s -> s.getValue(AdvancedComponentBlock.DETAIL) == AdvancedComponentBlock.Detail.CORE ? 11 : 0);
            var material = ModRegistry.BLOCKS.register(component, () -> new AdvancedComponentBlock(component, properties));
            MATERIALS.add(material);
            COMPONENTS.add(ModRegistry.ITEMS.registerSimpleBlockItem(material));
        }
        for (AdvancedMachine machine : values()) machine.init();
        bus.addListener(AdvancedMachine::registerPorts);
    }

    public boolean form(ServerLevel level, BlockPos anchor, Direction front, ServerPlayer player) {
        return AdvancedAssembly.form(level, this, anchor, front, player);
    }

    private void init() {
        CtcStructureRegistry.register(layout);
        var control = ModRegistry.BLOCKS.register(controllerId, () -> new AdvancedControllerBlock(this));
        controller = ModRegistry.ITEMS.registerSimpleBlockItem(control);
        String key = id.getPath();
        part = ModRegistry.BLOCKS.register(key, () -> new AdvancedPartBlock(this));
        // The assembled machine item is a guide/recipe icon. Placing a lone part must never bypass assembly.
        displayItem = ModRegistry.ITEMS.register(key, () -> new Item(new Item.Properties()) {
            @Override public String getDescriptionId() { return id.toLanguageKey("block"); }
        });
        // Preserve both 0.2.0 registry names. Only the master owns storage or receives a ticker.
        master = registerEntity(key + "_master", true);
        proxy = registerEntity(key + "_dummy", false);
        type = TYPES.register(key, () -> RecipeType.simple(id));
        serializer = SERIALIZERS.register(key, () -> new AdvancedRecipe.Serializer(this));
        menu = ModRegistry.MENUS.register(key, () -> IMenuTypeExtension.create((window, inv, data) ->
                new AdvancedMenu(this, window, inv, null, data.readBlockPos(), data.readBlockPos())));
    }

    private Supplier<BlockEntityType<AdvancedBlockEntity>> registerEntity(String key, boolean master) {
        return ModRegistry.BLOCK_ENTITIES.register(key, () -> BlockEntityType.Builder.of(
                (pos, state) -> new AdvancedBlockEntity(this, master, pos, state), entityBlocks(master)).build(null));
    }

    private Block[] entityBlocks(boolean master) {
        if (master) return new Block[]{block()};
        var blocks = new ArrayList<Block>();
        blocks.add(block()); // Previous versions stored an assembled block at every coordinate.
        MATERIALS.forEach(material -> blocks.add(material.get()));
        return blocks.toArray(Block[]::new);
    }

    private static void registerPorts(RegisterCapabilitiesEvent event) {
        for (AdvancedMachine machine : values()) {
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, machine.blockEntityType(),
                    (controller, side) -> controller.legacyDrain());
            var parts = machine.proxyType();
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, parts, AdvancedPorts::energy);
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, parts, AdvancedPorts::items);
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, parts, AdvancedPorts::fluid);
        }
    }

    public static void addToTab(CreativeModeTab.Output output) {
        for (var item : COMPONENTS) output.accept(item.get());
        for (AdvancedMachine machine : values()) {
            output.accept(machine.controller());
            output.accept(machine.item());
        }
    }
}
