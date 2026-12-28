package com.xnfu.crust_to_cosmos.feature.veinmap;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * Unified discovered deposit record supporting IG ore veins, IE virtual mineral veins,
 * and IP underground fluid reservoirs.
 *
 * <p>{@code capacity} semantics:
 * <ul>
 *   <li>{@code capacity < 0}: infinite reservoir (IP infinite)</li>
 *   <li>{@code capacity == 0}: block-count deposit (IG physical ore vein)</li>
 *   <li>{@code capacity > 0}: finite yield/volume deposit (IE excavator yield or IP mB)</li>
 * </ul>
 */
public record DiscoveredVein(
        VeinKey key,
        BlockPos centerPos,
        String primaryMineral,
        List<String> associates,
        VeinGrade grade,
        int oreCount,
        int footprintRadius,
        long amount,
        long capacity,
        boolean depleted,
        DiscoverySource source,
        long discoveredTick,
        long lastUpdatedTick
) {
    public static final int MAX_ASSOCIATES = 16;

    public static final StreamCodec<ByteBuf, DiscoveredVein> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DiscoveredVein decode(ByteBuf buf) {
            VeinKey key = VeinKey.STREAM_CODEC.decode(buf);
            BlockPos centerPos = BlockPos.STREAM_CODEC.decode(buf);
            String primaryMineral = ByteBufCodecs.stringUtf8(VeinKey.MAX_MINERAL_ID_LENGTH).decode(buf);
            int assocCount = Math.min(MAX_ASSOCIATES, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
            List<String> associates = new ArrayList<>(assocCount);
            for (int i = 0; i < assocCount; i++) {
                associates.add(ByteBufCodecs.stringUtf8(VeinKey.MAX_MINERAL_ID_LENGTH).decode(buf));
            }
            VeinGrade grade = VeinGrade.STREAM_CODEC.decode(buf);
            int oreCount = ByteBufCodecs.VAR_INT.decode(buf);
            int footprintRadius = Math.max(1, Math.min(4, ByteBufCodecs.VAR_INT.decode(buf)));
            long amount = buf.readLong();
            long capacity = buf.readLong();
            boolean depleted = ByteBufCodecs.BOOL.decode(buf);
            DiscoverySource source = DiscoverySource.STREAM_CODEC.decode(buf);
            long discoveredTick = ByteBufCodecs.VAR_LONG.decode(buf);
            long lastUpdatedTick = ByteBufCodecs.VAR_LONG.decode(buf);
            return new DiscoveredVein(
                    key, centerPos, primaryMineral, List.copyOf(associates),
                    grade, oreCount, footprintRadius, amount, capacity,
                    depleted, source, discoveredTick, lastUpdatedTick
            );
        }

        @Override
        public void encode(ByteBuf buf, DiscoveredVein value) {
            VeinKey.STREAM_CODEC.encode(buf, value.key());
            BlockPos.STREAM_CODEC.encode(buf, value.centerPos());
            ByteBufCodecs.stringUtf8(VeinKey.MAX_MINERAL_ID_LENGTH).encode(buf, value.primaryMineral());
            List<String> assoc = value.associates();
            int count = Math.min(MAX_ASSOCIATES, assoc.size());
            ByteBufCodecs.VAR_INT.encode(buf, count);
            for (int i = 0; i < count; i++) {
                ByteBufCodecs.stringUtf8(VeinKey.MAX_MINERAL_ID_LENGTH).encode(buf, assoc.get(i));
            }
            VeinGrade.STREAM_CODEC.encode(buf, value.grade());
            ByteBufCodecs.VAR_INT.encode(buf, value.oreCount());
            ByteBufCodecs.VAR_INT.encode(buf, value.footprintRadius());
            buf.writeLong(value.amount());
            buf.writeLong(value.capacity());
            ByteBufCodecs.BOOL.encode(buf, value.depleted());
            DiscoverySource.STREAM_CODEC.encode(buf, value.source());
            ByteBufCodecs.VAR_LONG.encode(buf, value.discoveredTick());
            ByteBufCodecs.VAR_LONG.encode(buf, value.lastUpdatedTick());
        }
    };

    public DiscoveredVein {
        primaryMineral = primaryMineral == null ? "" : primaryMineral;
        associates = associates == null ? List.of() : List.copyOf(associates);
        grade = grade == null ? VeinGrade.UNVERIFIED : grade;
        source = source == null ? DiscoverySource.MINING : source;
        oreCount = Math.max(0, oreCount);
        footprintRadius = Math.max(1, Math.min(4, footprintRadius));
        amount = Math.max(0L, amount);
    }

    public boolean isInfinite() {
        return capacity < 0L;
    }

    public DiscoveredVein withDepleted(boolean newDepleted, long gameTick) {
        return new DiscoveredVein(
                key,
                centerPos,
                primaryMineral,
                associates,
                grade,
                oreCount,
                footprintRadius,
                amount,
                capacity,
                newDepleted,
                source,
                discoveredTick,
                gameTick
        );
    }

    public DiscoveredVein mergeUpdate(
            BlockPos newCenterPos,
            String newPrimary,
            List<String> newAssociates,
            VeinGrade newGrade,
            int newOreCount,
            int newFootprintRadius,
            long newAmount,
            long newCapacity,
            boolean newDepleted,
            DiscoverySource newSource,
            long gameTick
    ) {
        VeinCategory category = this.key.category();
        boolean isVirtualOrFluid = category == VeinCategory.IE_MINERAL || category == VeinCategory.IP_RESERVOIR;

        BlockPos mergedCenter;
        if (isVirtualOrFluid) {
            mergedCenter = newCenterPos != null ? newCenterPos : this.centerPos;
        } else {
            // IG physical veins: only move centerPos when discovering a larger/more complete count so mining doesn't drift the icon
            mergedCenter = (newCenterPos != null && (newOreCount > this.oreCount || this.oreCount <= 0))
                    ? newCenterPos
                    : this.centerPos;
        }

        String mergedPrimary = (newPrimary != null && !newPrimary.isEmpty()) ? newPrimary : this.primaryMineral;
        List<String> mergedAssoc = (newAssociates != null && !newAssociates.isEmpty()) ? newAssociates : this.associates;
        VeinGrade mergedGrade = (newGrade != null && newGrade != VeinGrade.UNVERIFIED) ? newGrade : this.grade;
        int mergedCount = newOreCount >= 0 ? newOreCount : this.oreCount;
        int mergedRadius = isVirtualOrFluid
                ? Math.max(1, Math.min(4, newFootprintRadius))
                : this.footprintRadius;
        long mergedAmount = isVirtualOrFluid ? Math.max(0L, newAmount) : mergedCount;
        long mergedCapacity = isVirtualOrFluid ? newCapacity : this.capacity;

        boolean mergedDepleted;
        if (isVirtualOrFluid) {
            if (mergedCapacity > 0L && mergedAmount <= 0L) {
                mergedDepleted = true;
            } else if (newDepleted) {
                mergedDepleted = true;
            } else if (this.depleted && mergedAmount == this.amount) {
                mergedDepleted = true;
            } else {
                mergedDepleted = false;
            }
        } else {
            // Preserve manual depleted flag for IG veins unless explicitly changed by player
            mergedDepleted = this.depleted;
        }

        return new DiscoveredVein(
                this.key,
                mergedCenter,
                mergedPrimary,
                mergedAssoc,
                mergedGrade,
                mergedCount,
                mergedRadius,
                mergedAmount,
                mergedCapacity,
                mergedDepleted,
                this.source != null ? this.source : newSource,
                this.discoveredTick,
                gameTick
        );
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.put("key", key.toTag());
        tag.putInt("x", centerPos.getX());
        tag.putInt("y", centerPos.getY());
        tag.putInt("z", centerPos.getZ());
        tag.putString("primary", primaryMineral);
        ListTag assocList = new ListTag();
        for (String a : associates) {
            assocList.add(StringTag.valueOf(a));
        }
        tag.put("associates", assocList);
        tag.putString("grade", grade.name());
        tag.putInt("oreCount", oreCount);
        tag.putInt("footprintRadius", footprintRadius);
        tag.putLong("amount", amount);
        tag.putLong("capacity", capacity);
        tag.putBoolean("depleted", depleted);
        tag.putString("source", source.name());
        tag.putLong("discoveredTick", discoveredTick);
        tag.putLong("lastUpdatedTick", lastUpdatedTick);
        return tag;
    }

    public static DiscoveredVein fromTag(CompoundTag tag) {
        VeinKey key = VeinKey.fromTag(tag.getCompound("key"));
        if (key == null) {
            return null;
        }
        BlockPos pos = new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
        String primary = tag.getString("primary");
        List<String> associates = new ArrayList<>();
        ListTag assocList = tag.getList("associates", Tag.TAG_STRING);
        for (int i = 0; i < assocList.size() && i < MAX_ASSOCIATES; i++) {
            String entry = assocList.getString(i);
            if (!entry.isEmpty()) {
                associates.add(entry);
            }
        }
        VeinGrade grade = VeinGrade.byName(tag.getString("grade"));
        int oreCount = Math.max(0, tag.getInt("oreCount"));
        int footprintRadius = tag.contains("footprintRadius")
                ? Math.max(1, Math.min(4, tag.getInt("footprintRadius")))
                : 1;
        long amount = tag.contains("amount") ? Math.max(0L, tag.getLong("amount")) : oreCount;
        long capacity = tag.contains("capacity") ? tag.getLong("capacity") : 0L;
        boolean depleted = tag.getBoolean("depleted");
        DiscoverySource source = DiscoverySource.byName(tag.getString("source"));
        long discoveredTick = tag.getLong("discoveredTick");
        long lastUpdatedTick = tag.getLong("lastUpdatedTick");
        return new DiscoveredVein(
                key, pos, primary, associates, grade, oreCount, footprintRadius,
                amount, capacity, depleted, source, discoveredTick, lastUpdatedTick
        );
    }
}
