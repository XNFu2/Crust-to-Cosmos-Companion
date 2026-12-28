package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S request to delete a discovered vein record.
 * Validated server-side against the sender's owner/team record before broadcasting.
 */
public record VeinDeletePayload(VeinKey key) implements CustomPacketPayload {
    public static final Type<VeinDeletePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "vein_delete"));

    public static final StreamCodec<ByteBuf, VeinDeletePayload> STREAM_CODEC = StreamCodec.composite(
            VeinKey.STREAM_CODEC, VeinDeletePayload::key,
            VeinDeletePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
