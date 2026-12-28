package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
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

/**
 * Custom liquid-solid assembly recipe type ({@code crust_to_cosmos:precision_assembly})
 * used by the Precision Blueprint Assembly Line for etched circuits, solder, and resin encapsulation.
 */
public record PrecisionAssemblyRecipe(
        String blueprintCategory,
        List<IngredientWithSize> inputs,
        Optional<SizedFluidIngredient> fluidInput,
        List<ItemStack> outputs,
        int energy,
        int time
) implements Recipe<RecipeInput> {

    @Override
    public boolean matches(RecipeInput input, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) {
        return outputs.isEmpty() ? ItemStack.EMPTY : outputs.get(0).copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return outputs.isEmpty() ? ItemStack.EMPTY : outputs.get(0).copy();
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return IeExtRegistration.PRECISION_ASSEMBLY_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return IeExtRegistration.PRECISION_ASSEMBLY_TYPE.get();
    }

    public static final class Serializer implements RecipeSerializer<PrecisionAssemblyRecipe> {
        public static final MapCodec<PrecisionAssemblyRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                Codec.STRING.optionalFieldOf("blueprint", "").forGetter(PrecisionAssemblyRecipe::blueprintCategory),
                IngredientWithSize.CODEC.listOf().fieldOf("inputs").forGetter(PrecisionAssemblyRecipe::inputs),
                SizedFluidIngredient.FLAT_CODEC.optionalFieldOf("fluid_input").forGetter(PrecisionAssemblyRecipe::fluidInput),
                ItemStack.STRICT_CODEC.listOf().fieldOf("outputs").forGetter(PrecisionAssemblyRecipe::outputs),
                Codec.INT.optionalFieldOf("energy", 8000).forGetter(PrecisionAssemblyRecipe::energy),
                Codec.INT.optionalFieldOf("time", 80).forGetter(PrecisionAssemblyRecipe::time)
        ).apply(inst, PrecisionAssemblyRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, PrecisionAssemblyRecipe> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.STRING_UTF8, PrecisionAssemblyRecipe::blueprintCategory,
                        IngredientWithSize.STREAM_CODEC.apply(ByteBufCodecs.list()), PrecisionAssemblyRecipe::inputs,
                        ByteBufCodecs.optional(SizedFluidIngredient.STREAM_CODEC), PrecisionAssemblyRecipe::fluidInput,
                        ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list()), PrecisionAssemblyRecipe::outputs,
                        ByteBufCodecs.VAR_INT, PrecisionAssemblyRecipe::energy,
                        ByteBufCodecs.VAR_INT, PrecisionAssemblyRecipe::time,
                        PrecisionAssemblyRecipe::new
                );

        @Override
        public MapCodec<PrecisionAssemblyRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PrecisionAssemblyRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
