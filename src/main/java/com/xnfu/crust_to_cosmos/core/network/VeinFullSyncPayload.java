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
 * S2C full sync of discovered veins for login or dimension change.
 */
public record VeinFullSyncPayload(List<DiscoveredVein> veins) implements CustomPacketPayload {
    public static final Type<VeinFullSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "vein_full_sync"));

    private static final int MAX_SYNC_COUNT = 20_000;

    public static final StreamCodec<ByteBuf, VeinFullSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public VeinFullSyncPayload decode(ByteBuf buf) {
            int size = Math.min(MAX_SYNC_COUNT, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
            List<DiscoveredVein> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                list.add(DiscoveredVein.STREAM_CODEC.decode(buf));
            }
            return new VeinFullSyncPayload(List.copyOf(list));
        }

        @Override
        public void encode(ByteBuf buf, VeinFullSyncPayload value) {
            List<DiscoveredVein> list = value.veins();
            int size = Math.min(MAX_SYNC_COUNT, list.size());
            ByteBufCodecs.VAR_INT.encode(buf, size);
            for (int i = 0; i < size; i++) {
                DiscoveredVein.STREAM_CODEC.encode(buf, list.get(i));
            }
        }
    };

    public VeinFullSyncPayload {
        veins = veins == null ? List.of() : List.copyOf(veins);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
