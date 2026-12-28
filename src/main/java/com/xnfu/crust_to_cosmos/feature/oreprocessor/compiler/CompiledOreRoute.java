package com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable folded ore processing route produced by {@link OreRouteCompiler}
 * (or datapack overrides). Contains no client-only references and supports
 * compact network synchronization for GUI & JEI display.
 */
public record CompiledOreRoute(
        ResourceLocation routeId,
        String mineralId,
        RouteCategory category,
        ItemStack representativeInput,
        List<AdditiveCost> additives,
        List<FluidStack> fluidInputs,
        List<ChancedItem> primaryOutputs,
        List<ChancedItem> byproducts,
        List<MoltenOutput> moltenOutputs,
        List<FluidStack> fluidOutputs,
        long baseEnergy,
        int baseTimeTicks,
        List<String> stepTrace,
        int priorityScore
) {
    public static final StreamCodec<RegistryFriendlyByteBuf, CompiledOreRoute> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public CompiledOreRoute decode(RegistryFriendlyByteBuf buf) {
                    ResourceLocation routeId = buf.readResourceLocation();
                    String mineralId = buf.readUtf(128);
                    RouteCategory category = RouteCategory.byId(buf.readVarInt());
                    ItemStack repInput = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);

                    int addCount = buf.readVarInt();
                    List<AdditiveCost> additives = new ArrayList<>(addCount);
                    for (int i = 0; i < addCount; i++) {
                        additives.add(AdditiveCost.decode(buf));
                    }

                    int flInCount = buf.readVarInt();
                    List<FluidStack> fluidInputs = new ArrayList<>(flInCount);
                    for (int i = 0; i < flInCount; i++) {
                        fluidInputs.add(FluidStack.OPTIONAL_STREAM_CODEC.decode(buf));
                    }

                    int priCount = buf.readVarInt();
                    List<ChancedItem> primaryOutputs = new ArrayList<>(priCount);
                    for (int i = 0; i < priCount; i++) {
                        primaryOutputs.add(ChancedItem.decode(buf));
                    }

                    int bypCount = buf.readVarInt();
                    List<ChancedItem> byproducts = new ArrayList<>(bypCount);
                    for (int i = 0; i < bypCount; i++) {
                        byproducts.add(ChancedItem.decode(buf));
                    }

                    int molCount = buf.readVarInt();
                    List<MoltenOutput> moltenOutputs = new ArrayList<>(molCount);
                    for (int i = 0; i < molCount; i++) {
                        moltenOutputs.add(MoltenOutput.decode(buf));
                    }

                    int flOutCount = buf.readVarInt();
                    List<FluidStack> fluidOutputs = new ArrayList<>(flOutCount);
                    for (int i = 0; i < flOutCount; i++) {
                        fluidOutputs.add(FluidStack.OPTIONAL_STREAM_CODEC.decode(buf));
                    }

                    long baseEnergy = buf.readVarLong();
                    int baseTimeTicks = buf.readVarInt();

                    int traceCount = buf.readVarInt();
                    List<String> stepTrace = new ArrayList<>(traceCount);
                    for (int i = 0; i < traceCount; i++) {
                        stepTrace.add(buf.readUtf(256));
                    }

                    int priorityScore = buf.readVarInt();
                    return new CompiledOreRoute(
                            routeId, mineralId, category, repInput,
                            List.copyOf(additives), List.copyOf(fluidInputs),
                            List.copyOf(primaryOutputs), List.copyOf(byproducts),
                            List.copyOf(moltenOutputs), List.copyOf(fluidOutputs),
                            baseEnergy, baseTimeTicks, List.copyOf(stepTrace), priorityScore
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, CompiledOreRoute route) {
                    buf.writeResourceLocation(route.routeId);
                    buf.writeUtf(route.mineralId, 128);
                    buf.writeVarInt(route.category.ordinal());
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, route.representativeInput);

                    buf.writeVarInt(route.additives.size());
                    for (AdditiveCost a : route.additives) {
                        a.encode(buf);
                    }

                    buf.writeVarInt(route.fluidInputs.size());
                    for (FluidStack f : route.fluidInputs) {
                        FluidStack.OPTIONAL_STREAM_CODEC.encode(buf, f);
                    }

                    buf.writeVarInt(route.primaryOutputs.size());
                    for (ChancedItem c : route.primaryOutputs) {
                        c.encode(buf);
                    }

                    buf.writeVarInt(route.byproducts.size());
                    for (ChancedItem c : route.byproducts) {
                        c.encode(buf);
                    }

                    buf.writeVarInt(route.moltenOutputs.size());
                    for (MoltenOutput m : route.moltenOutputs) {
                        m.encode(buf);
                    }

                    buf.writeVarInt(route.fluidOutputs.size());
                    for (FluidStack f : route.fluidOutputs) {
                        FluidStack.OPTIONAL_STREAM_CODEC.encode(buf, f);
                    }

                    buf.writeVarLong(route.baseEnergy);
                    buf.writeVarInt(route.baseTimeTicks);

                    buf.writeVarInt(route.stepTrace.size());
                    for (String s : route.stepTrace) {
                        buf.writeUtf(s, 256);
                    }

                    buf.writeVarInt(route.priorityScore);
                }
            };

    public static final StreamCodec<RegistryFriendlyByteBuf, List<CompiledOreRoute>> LIST_STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public List<CompiledOreRoute> decode(RegistryFriendlyByteBuf buf) {
                    int size = buf.readVarInt();
                    List<CompiledOreRoute> list = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        list.add(STREAM_CODEC.decode(buf));
                    }
                    return list;
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, List<CompiledOreRoute> list) {
                    buf.writeVarInt(list.size());
                    for (CompiledOreRoute r : list) {
                        STREAM_CODEC.encode(buf, r);
                    }
                }
            };

    public enum RouteCategory {
        PYRO("pyro"),
        HYDRO("hydro"),
        HYBRID("hybrid"),
        OVERRIDE("override");

        private final String id;

        RouteCategory(String id) {
            this.id = id;
        }

        public String getId() {
            return id;
        }

        public static RouteCategory byId(int ordinal) {
            RouteCategory[] vals = values();
            if (ordinal < 0 || ordinal >= vals.length) {
                return HYBRID;
            }
            return vals[ordinal];
        }
    }

    public record ChancedItem(ItemStack stack, double expectedCount) {
        public void encode(RegistryFriendlyByteBuf buf) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
            buf.writeDouble(expectedCount);
        }

        public static ChancedItem decode(RegistryFriendlyByteBuf buf) {
            ItemStack stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            double expected = buf.readDouble();
            return new ChancedItem(stack, expected);
        }
    }

    public record MoltenOutput(Fluid fluid, double amountMb) {
        public void encode(RegistryFriendlyByteBuf buf) {
            buf.writeResourceLocation(BuiltInRegistries.FLUID.getKey(fluid));
            buf.writeDouble(amountMb);
        }

        public static MoltenOutput decode(RegistryFriendlyByteBuf buf) {
            ResourceLocation id = buf.readResourceLocation();
            double amount = buf.readDouble();
            Fluid fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
            return new MoltenOutput(fluid, amount);
        }
    }

    /**
     * Explicit solid additive requirement. On server, {@code ingredient} is populated for
     * accurate tag/predicate matching; on client, {@code acceptedItemIds} provides display matching.
     */
    public static final class AdditiveCost {
        private final ItemStack displayStack;
        private final Ingredient ingredient;
        private final List<ResourceLocation> acceptedItemIds;
        private final double netAmountPerUnit;

        public AdditiveCost(
                ItemStack displayStack,
                Ingredient ingredient,
                List<ResourceLocation> acceptedItemIds,
                double netAmountPerUnit
        ) {
            this.displayStack = displayStack.copy();
            this.displayStack.setCount(1);
            this.ingredient = ingredient;
            this.acceptedItemIds = List.copyOf(acceptedItemIds);
            this.netAmountPerUnit = netAmountPerUnit;
        }

        public ItemStack displayStack() {
            return displayStack;
        }

        public Ingredient ingredient() {
            return ingredient;
        }

        public List<ResourceLocation> acceptedItemIds() {
            return acceptedItemIds;
        }

        public double netAmountPerUnit() {
            return netAmountPerUnit;
        }

        public boolean matches(ItemStack stack) {
            if (stack.isEmpty()) {
                return false;
            }
            if (ingredient != null && !ingredient.isEmpty()) {
                return ingredient.test(stack);
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return acceptedItemIds.contains(id) || ItemStack.isSameItem(displayStack, stack);
        }

        public void encode(RegistryFriendlyByteBuf buf) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, displayStack);
            int limit = Math.min(acceptedItemIds.size(), 16);
            buf.writeVarInt(limit);
            for (int i = 0; i < limit; i++) {
                buf.writeResourceLocation(acceptedItemIds.get(i));
            }
            buf.writeDouble(netAmountPerUnit);
        }

        public static AdditiveCost decode(RegistryFriendlyByteBuf buf) {
            ItemStack display = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            int count = buf.readVarInt();
            List<ResourceLocation> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ids.add(buf.readResourceLocation());
            }
            double net = buf.readDouble();
            return new AdditiveCost(display, Ingredient.EMPTY, ids, net);
        }

        public static AdditiveCost ofItem(Item item, double netAmountPerUnit) {
            ItemStack stack = new ItemStack(item);
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            return new AdditiveCost(stack, Ingredient.of(item), List.of(id), netAmountPerUnit);
        }

        public static AdditiveCost ofIngredient(Ingredient ingredient, double netAmountPerUnit) {
            ItemStack[] matches = ingredient.getItems();
            ItemStack display = matches.length > 0 ? matches[0].copy() : ItemStack.EMPTY;
            display.setCount(1);
            List<ResourceLocation> ids = new ArrayList<>();
            for (ItemStack m : matches) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(m.getItem());
                if (!ids.contains(id)) {
                    ids.add(id);
                    if (ids.size() >= 16) {
                        break;
                    }
                }
            }
            return new AdditiveCost(display, ingredient, ids, netAmountPerUnit);
        }
    }
}
