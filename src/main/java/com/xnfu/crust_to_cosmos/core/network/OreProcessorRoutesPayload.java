package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * S2C full compiled ore route table snapshot (pushed on login, /reload, or /ctc oreprocessor recompile).
 */
public record OreProcessorRoutesPayload(List<CompiledOreRoute> routes) implements CustomPacketPayload {
    public static final Type<OreProcessorRoutesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor_routes"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OreProcessorRoutesPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public OreProcessorRoutesPayload decode(RegistryFriendlyByteBuf buf) {
                    return new OreProcessorRoutesPayload(CompiledOreRoute.LIST_STREAM_CODEC.decode(buf));
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, OreProcessorRoutesPayload payload) {
                    CompiledOreRoute.LIST_STREAM_CODEC.encode(buf, payload.routes);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
