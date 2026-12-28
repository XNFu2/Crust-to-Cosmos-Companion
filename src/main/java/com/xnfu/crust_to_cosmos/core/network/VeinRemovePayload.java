package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * S2C packet to remove either a single vein key or clear all veins in a dimension.
 */
public record VeinRemovePayload(
        Optional<VeinKey> key,
        Optional<ResourceLocation> clearDimension
) implements CustomPacketPayload {
    public static final Type<VeinRemovePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "vein_remove"));

    public static final StreamCodec<ByteBuf, VeinRemovePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(VeinKey.STREAM_CODEC), VeinRemovePayload::key,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), VeinRemovePayload::clearDimension,
            VeinRemovePayload::new
    );

    public static VeinRemovePayload single(VeinKey key) {
        return new VeinRemovePayload(Optional.of(key), Optional.empty());
    }

    public static VeinRemovePayload clearDimension(ResourceLocation dimension) {
        return new VeinRemovePayload(Optional.empty(), Optional.of(dimension));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
