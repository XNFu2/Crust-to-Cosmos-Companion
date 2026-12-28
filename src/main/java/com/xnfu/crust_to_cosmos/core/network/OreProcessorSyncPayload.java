package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S2C incremental state sync for an open Ore Processor GUI.
 */
public record OreProcessorSyncPayload(
        BlockPos masterPos,
        long energy,
        long energyCapacity,
        int progress,
        int totalTicks,
        int parallel,
        int statusOrdinal,
        Optional<ResourceLocation> activeRouteId,
        Optional<ResourceLocation> lockedRouteId,
        boolean routeLocked,
        boolean autoExport,
        boolean voidWasteFluids,
        boolean voidOverflowByproducts,
        boolean rsInverted,
        List<FluidStack> inputFluids,
        List<FluidStack> outputFluids
) implements CustomPacketPayload {
    public static final Type<OreProcessorSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OreProcessorSyncPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public OreProcessorSyncPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    long energy = buf.readVarLong();
                    long cap = buf.readVarLong();
                    int progress = buf.readVarInt();
                    int total = buf.readVarInt();
                    int parallel = buf.readVarInt();
                    int status = buf.readVarInt();
                    Optional<ResourceLocation> activeId = buf.readBoolean()
                            ? Optional.of(buf.readResourceLocation()) : Optional.empty();
                    Optional<ResourceLocation> lockedId = buf.readBoolean()
                            ? Optional.of(buf.readResourceLocation()) : Optional.empty();
                    int flags = buf.readUnsignedByte();
                    boolean routeLocked = (flags & 1) != 0;
                    boolean autoExport = (flags & 2) != 0;
                    boolean voidWaste = (flags & 4) != 0;
                    boolean voidByp = (flags & 8) != 0;
                    boolean rsInv = (flags & 16) != 0;

                    int inCount = buf.readVarInt();
                    List<FluidStack> inFluids = new ArrayList<>(inCount);
                    for (int i = 0; i < inCount; i++) {
                        inFluids.add(FluidStack.OPTIONAL_STREAM_CODEC.decode(buf));
                    }
                    int outCount = buf.readVarInt();
                    List<FluidStack> outFluids = new ArrayList<>(outCount);
                    for (int i = 0; i < outCount; i++) {
                        outFluids.add(FluidStack.OPTIONAL_STREAM_CODEC.decode(buf));
                    }
                    return new OreProcessorSyncPayload(
                            pos, energy, cap, progress, total, parallel, status,
                            activeId, lockedId, routeLocked, autoExport, voidWaste, voidByp, rsInv,
                            List.copyOf(inFluids), List.copyOf(outFluids)
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, OreProcessorSyncPayload p) {
                    buf.writeBlockPos(p.masterPos);
                    buf.writeVarLong(p.energy);
                    buf.writeVarLong(p.energyCapacity);
                    buf.writeVarInt(p.progress);
                    buf.writeVarInt(p.totalTicks);
                    buf.writeVarInt(p.parallel);
                    buf.writeVarInt(p.statusOrdinal);
                    if (p.activeRouteId.isPresent()) {
                        buf.writeBoolean(true);
                        buf.writeResourceLocation(p.activeRouteId.get());
                    } else {
                        buf.writeBoolean(false);
                    }
                    if (p.lockedRouteId.isPresent()) {
                        buf.writeBoolean(true);
                        buf.writeResourceLocation(p.lockedRouteId.get());
                    } else {
                        buf.writeBoolean(false);
                    }
                    int flags = (p.routeLocked ? 1 : 0)
                            | (p.autoExport ? 2 : 0)
                            | (p.voidWasteFluids ? 4 : 0)
                            | (p.voidOverflowByproducts ? 8 : 0)
                            | (p.rsInverted ? 16 : 0);
                    buf.writeByte(flags);

                    buf.writeVarInt(p.inputFluids.size());
                    for (FluidStack f : p.inputFluids) {
                        FluidStack.OPTIONAL_STREAM_CODEC.encode(buf, f);
                    }
                    buf.writeVarInt(p.outputFluids.size());
                    for (FluidStack f : p.outputFluids) {
                        FluidStack.OPTIONAL_STREAM_CODEC.encode(buf, f);
                    }
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
