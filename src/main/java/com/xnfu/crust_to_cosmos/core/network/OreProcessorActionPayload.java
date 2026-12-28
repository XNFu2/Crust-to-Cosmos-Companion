package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S UI action payload for the Integrated Ore Processing Plant.
 */
public record OreProcessorActionPayload(BlockPos masterPos, Action action, int index) implements CustomPacketPayload {
    public static final Type<OreProcessorActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OreProcessorActionPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public OreProcessorActionPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    Action action = Action.byOrdinal(buf.readVarInt());
                    int index = buf.readVarInt();
                    return new OreProcessorActionPayload(pos, action, index);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, OreProcessorActionPayload payload) {
                    buf.writeBlockPos(payload.masterPos);
                    buf.writeVarInt(payload.action.ordinal());
                    buf.writeVarInt(payload.index);
                }
            };

    public enum Action {
        CYCLE_ROUTE_PREV,
        CYCLE_ROUTE_NEXT,
        TOGGLE_LOCK_ROUTE,
        TOGGLE_AUTO_EXPORT,
        TOGGLE_VOID_WASTE_FLUID,
        TOGGLE_VOID_OVERFLOW_ITEM,
        CLEAR_INPUT_TANK,
        TOGGLE_REDSTONE_MODE;

        public static Action byOrdinal(int ord) {
            Action[] vals = values();
            return (ord < 0 || ord >= vals.length) ? TOGGLE_AUTO_EXPORT : vals[ord];
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
