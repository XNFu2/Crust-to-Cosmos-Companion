package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S request to mark/unmark a discovered vein as depleted.
 * Validated server-side against the sender's owner/team record before broadcasting.
 */
public record VeinSetDepletedPayload(VeinKey key, boolean depleted) implements CustomPacketPayload {
    public static final Type<VeinSetDepletedPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "vein_set_depleted"));

    public static final StreamCodec<ByteBuf, VeinSetDepletedPayload> STREAM_CODEC = StreamCodec.composite(
            VeinKey.STREAM_CODEC, VeinSetDepletedPayload::key,
            ByteBufCodecs.BOOL, VeinSetDepletedPayload::depleted,
            VeinSetDepletedPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
