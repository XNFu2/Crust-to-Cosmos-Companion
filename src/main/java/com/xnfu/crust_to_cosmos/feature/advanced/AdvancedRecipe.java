package com.xnfu.crust_to_cosmos.feature.advanced;

import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.minecraft.world.item.crafting.Ingredient;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import java.util.List;
import java.util.Optional;

/** Each serializer fixes the machine. Only the separator can request the alternate material balance. */
public record AdvancedRecipe(AdvancedMachine machine, boolean secondary, List<SizedIngredient> inputs,
                             Optional<SizedFluidIngredient> fluidInput, List<ItemStack> outputs,
                             int energy, int time) implements Recipe<RecipeInput> {
    @Override public RecipeType<?> getType() { return machine.type(); }
    @Override public RecipeSerializer<?> getSerializer() { return machine.serializer(); }
    @Override public boolean matches(RecipeInput input, Level level) { return false; }
    @Override public boolean canCraftInDimensions(int width, int height) { return true; }
    @Override public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) {
        return getResultItem(registries);
    }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return outputs.getFirst().copy(); }

    public static final class Serializer implements RecipeSerializer<AdvancedRecipe> {
        private final MapCodec<AdvancedRecipe> codec;
        private final StreamCodec<RegistryFriendlyByteBuf, AdvancedRecipe> stream;

        public Serializer(AdvancedMachine machine) {
            Codec<Boolean> mode = Codec.STRING.comapFlatMap(s -> {
                if ("primary".equals(s)) return DataResult.success(false);
                if (machine == AdvancedMachine.SEPARATOR && "secondary".equals(s)) return DataResult.success(true);
                return DataResult.error(() -> "Unsupported mode " + s + " for " + machine.id);
            }, secondary -> secondary ? "secondary" : "primary");
            // Retain the established {basePredicate, count} pack format and plain vanilla inputs.
            Codec<SizedIngredient> counted = RecordCodecBuilder.create(instance -> instance.group(
                    Ingredient.CODEC_NONEMPTY.fieldOf("basePredicate").forGetter(SizedIngredient::ingredient),
                    Codec.intRange(1, AdvancedState.BANK * 64).fieldOf("count").forGetter(SizedIngredient::count)
            ).apply(instance, SizedIngredient::new));
            Codec<SizedIngredient> input = Codec.withAlternative(counted, SizedIngredient.FLAT_CODEC).validate(i ->
                    i.count() <= AdvancedState.BANK * 64
                            ? DataResult.success(i) : DataResult.error(() -> "Input count outside machine capacity"));
            Codec<SizedFluidIngredient> fluid = SizedFluidIngredient.FLAT_CODEC.validate(i ->
                    i.amount() > 0 && i.amount() <= AdvancedState.TANK_CAPACITY
                            ? DataResult.success(i) : DataResult.error(() -> "Fluid amount outside tank capacity"));
            codec = RecordCodecBuilder.<AdvancedRecipe>mapCodec(inst -> inst.group(
                    mode.optionalFieldOf("mode", false).forGetter(AdvancedRecipe::secondary),
                    input.listOf(1, 4).fieldOf("inputs").forGetter(AdvancedRecipe::inputs),
                    fluid.optionalFieldOf("fluid_input").forGetter(AdvancedRecipe::fluidInput),
                    ItemStack.STRICT_CODEC.listOf(1, 4).fieldOf("outputs").forGetter(AdvancedRecipe::outputs),
                    Codec.intRange(1, Integer.MAX_VALUE).fieldOf("energy").forGetter(AdvancedRecipe::energy),
                    Codec.intRange(1, Integer.MAX_VALUE).fieldOf("time").forGetter(AdvancedRecipe::time)
            ).apply(inst, (alt, ins, liquid, outs, fe, ticks) ->
                    new AdvancedRecipe(machine, alt, ins, liquid, outs, fe, ticks))).validate(recipe ->
                    recipe.energy() <= (long) recipe.time() * AdvancedState.POWER_LIMIT
                            ? DataResult.success(recipe) : DataResult.error(() -> "Single job exceeds FE/t limit"));
            stream = StreamCodec.composite(
                    ByteBufCodecs.BOOL, AdvancedRecipe::secondary,
                    SizedIngredient.STREAM_CODEC.apply(ByteBufCodecs.list(4)), AdvancedRecipe::inputs,
                    ByteBufCodecs.optional(SizedFluidIngredient.STREAM_CODEC), AdvancedRecipe::fluidInput,
                    ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(4)), AdvancedRecipe::outputs,
                    ByteBufCodecs.VAR_INT, AdvancedRecipe::energy,
                    ByteBufCodecs.VAR_INT, AdvancedRecipe::time,
                    (alt, ins, liquid, outs, fe, ticks) ->
                            new AdvancedRecipe(machine, alt, ins, liquid, outs, fe, ticks));
        }

        @Override public MapCodec<AdvancedRecipe> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, AdvancedRecipe> streamCodec() { return stream; }
    }
}
