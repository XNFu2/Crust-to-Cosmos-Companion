package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C incremental upsert of one or more discovered veins.
 */
public record VeinUpsertPayload(List<DiscoveredVein> veins) implements CustomPacketPayload {
    public static final Type<VeinUpsertPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "vein_upsert"));

    private static final int MAX_BATCH_SIZE = 4096;

    public static final StreamCodec<ByteBuf, VeinUpsertPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public VeinUpsertPayload decode(ByteBuf buf) {
            int size = Math.min(MAX_BATCH_SIZE, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
            List<DiscoveredVein> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                list.add(DiscoveredVein.STREAM_CODEC.decode(buf));
            }
            return new VeinUpsertPayload(List.copyOf(list));
        }

        @Override
        public void encode(ByteBuf buf, VeinUpsertPayload value) {
            List<DiscoveredVein> list = value.veins();
            int size = Math.min(MAX_BATCH_SIZE, list.size());
            ByteBufCodecs.VAR_INT.encode(buf, size);
            for (int i = 0; i < size; i++) {
                DiscoveredVein.STREAM_CODEC.encode(buf, list.get(i));
            }
        }
    };

    public VeinUpsertPayload {
        veins = veins == null ? List.of() : List.copyOf(veins);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
