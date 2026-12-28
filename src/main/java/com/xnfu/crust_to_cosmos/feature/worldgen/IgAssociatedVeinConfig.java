package com.xnfu.crust_to_cosmos.feature.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.PrimitiveCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import java.util.function.BiConsumer;

// Keep IG classes out of this configuration so the dump command can inspect it in any installation.
public record IgAssociatedVeinConfig(ResourceLocation dimension, String pattern, int size, int halfHeight,
                                     double density, VeinPalette<Block> hosts) implements FeatureConfiguration {
    private static final Codec<ResourceLocation> DIMENSION = Codec.STRING.comapFlatMap(name ->
            name.indexOf(':') > 0 && !name.endsWith(":")
                    ? ResourceLocation.read(name)
                    : DataResult.error(() -> "Expected a namespaced dimension ID, got " + name),
            ResourceLocation::toString);

    private static final Codec<String> PATTERN = Codec.STRING.validate(name -> switch (name) {
        case "DEFAULT", "BANDED", "TUBE" -> DataResult.success(name);
        default -> DataResult.error(() -> "Unknown associated vein pattern " + name);
    });

    // Codec.INT would silently truncate fractional weights and wrap oversized numbers.
    private static final Codec<Integer> INTEGER = new PrimitiveCodec<>() {
        @Override
        public <T> DataResult<Integer> read(DynamicOps<T> ops, T input) {
            return ops.getNumberValue(input).flatMap(n -> n.doubleValue() == n.intValue()
                    ? DataResult.success(n.intValue()) : DataResult.error(() -> "Expected an integer, got " + n));
        }

        @Override
        public <T> T write(DynamicOps<T> ops, Integer value) {
            return ops.createInt(value);
        }
    };

    private static final Codec<Block> BLOCK = BuiltInRegistries.BLOCK.byNameCodec().validate(block -> {
        var state = block.defaultBlockState();
        return state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                ? DataResult.error(() -> "Invalid associated vein block " + block)
                : DataResult.success(block);
    });

    private static final Codec<VeinPalette.Ore<Block>> ORE = RecordCodecBuilder.create(instance -> instance.group(
            BLOCK.fieldOf("block").forGetter(VeinPalette.Ore::block),
            INTEGER.fieldOf("weight").forGetter(VeinPalette.Ore::weight)
    ).apply(instance, VeinPalette.Ore::new));

    private static final Codec<VeinPalette.Host<Block>> HOST = RecordCodecBuilder.create(instance -> instance.group(
            BLOCK.fieldOf("host").forGetter(VeinPalette.Host::host),
            ORE.listOf().fieldOf("ores").forGetter(VeinPalette.Host::ores)
    ).apply(instance, VeinPalette.Host::new));

    private static final Codec<VeinPalette<Block>> HOSTS = HOST.listOf().comapFlatMap(hosts -> {
        try {
            return DataResult.success(new VeinPalette<>(hosts));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, VeinPalette::hosts);

    static final Codec<IgAssociatedVeinConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            DIMENSION.fieldOf("dimension").forGetter(IgAssociatedVeinConfig::dimension),
            PATTERN.fieldOf("pattern").forGetter(IgAssociatedVeinConfig::pattern),
            INTEGER.validate(Codec.checkRange(4, 24)).fieldOf("size").forGetter(IgAssociatedVeinConfig::size),
            INTEGER.validate(Codec.checkRange(1, 16)).fieldOf("half_height").forGetter(IgAssociatedVeinConfig::halfHeight),
            Codec.DOUBLE.validate(d -> d > 0 && d <= 1
                    ? DataResult.success(d) : DataResult.error(() -> "Expected density in (0, 1]"))
                    .fieldOf("density").forGetter(IgAssociatedVeinConfig::density),
            HOSTS.fieldOf("hosts").forGetter(IgAssociatedVeinConfig::hosts)
    ).apply(instance, IgAssociatedVeinConfig::new));

    public void forEachTarget(BiConsumer<Block, Block> consumer) {
        for (var host : hosts.hosts()) {
            for (var ore : host.ores()) consumer.accept(host.host(), ore.block());
        }
    }
}
