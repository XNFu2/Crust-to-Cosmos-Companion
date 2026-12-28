package com.xnfu.crust_to_cosmos.compat.ip;

import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.feature.veinmap.InspectedDeposit;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import flaxbeard.immersivepetroleum.api.reservoir.Reservoir;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirBoundingBox;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirHandler;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirType;
import flaxbeard.immersivepetroleum.common.datastorage.reservoir.RegionData;
import flaxbeard.immersivepetroleum.common.datastorage.reservoir.RegionPos;
import flaxbeard.immersivepetroleum.common.datastorage.reservoir.ReservoirRegionDataStorage;
import flaxbeard.immersivepetroleum.common.items.SurveyResultItem;
import flaxbeard.immersivepetroleum.common.util.survey.ISurveyInfo;
import flaxbeard.immersivepetroleum.common.util.survey.ReservoirInfo;
import flaxbeard.immersivepetroleum.common.util.survey.SurveyScan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Direct Immersive Petroleum underground fluid reservoir inspector.
 * Only loaded when {@code immersivepetroleum} is present.
 */
final class IpReservoirInspector {
    private static final Map<String, ItemStack> ICON_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Integer> COLOR_CACHE = new ConcurrentHashMap<>();

    private IpReservoirInspector() {
    }

    static List<InspectedDeposit> scanReservoirs(ServerLevel level, ChunkPos centerChunk, int chunkRadius) {
        ReservoirRegionDataStorage storage = ReservoirRegionDataStorage.get();
        if (storage == null) {
            return List.of();
        }
        int r = Math.max(0, Math.min(32, chunkRadius));
        int minX = (centerChunk.x - r) << 4;
        int maxX = ((centerChunk.x + r) << 4) + 15;
        int minZ = (centerChunk.z - r) << 4;
        int maxZ = ((centerChunk.z + r) << 4) + 15;

        int minRegionX = minX >> 9;
        int maxRegionX = maxX >> 9;
        int minRegionZ = minZ >> 9;
        int maxRegionZ = maxZ >> 9;

        ResourceKey<Level> dimKey = level.dimension();
        Set<Reservoir> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<InspectedDeposit> results = new ArrayList<>();

        for (int rx = minRegionX; rx <= maxRegionX; rx++) {
            for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                RegionData regionData = storage.getRegionData(new RegionPos(rx, rz));
                if (regionData == null) {
                    continue;
                }
                Collection<Reservoir> dimReservoirs = regionData.getReservoirList().get(dimKey);
                if (dimReservoirs == null || dimReservoirs.isEmpty()) {
                    continue;
                }
                List<Reservoir> snapshot = new ArrayList<>(dimReservoirs);
                for (Reservoir reservoir : snapshot) {
                    if (reservoir == null || !seen.add(reservoir)) {
                        continue;
                    }
                    ReservoirBoundingBox box = reservoir.getBoundingBox();
                    if (box == null) {
                        continue;
                    }
                    boolean intersects = box.xMax() >= minX && box.xMin() <= maxX
                            && box.zMax() >= minZ && box.zMin() <= maxZ;
                    if (!intersects) {
                        continue;
                    }
                    InspectedDeposit deposit = toInspectedDeposit(level, reservoir);
                    if (deposit != null) {
                        results.add(deposit);
                    }
                }
            }
        }
        return results;
    }

    static boolean isSurveyResultItem(ItemStack stack) {
        return stack.getItem() instanceof SurveyResultItem;
    }

    static List<InspectedDeposit> extractSurveyResultReservoirs(ServerLevel level, ItemStack stack) {
        if (!(stack.getItem() instanceof SurveyResultItem)) {
            return List.of();
        }
        ISurveyInfo info = ISurveyInfo.from(stack);
        if (info == null) {
            return List.of();
        }
        if (info instanceof ReservoirInfo rInfo) {
            Reservoir reservoir = ReservoirHandler.getReservoir(level, new BlockPos(rInfo.getX(), 0, rInfo.getZ()));
            if (reservoir != null) {
                InspectedDeposit deposit = toInspectedDeposit(level, reservoir);
                return deposit != null ? List.of(deposit) : List.of();
            }
            Fluid fluid = rInfo.getFluid();
            if (fluid != null && fluid != Fluids.EMPTY) {
                ResourceLocation fluidId = BuiltInRegistries.FLUID.getKey(fluid);
                long amount = Math.max(0L, rInfo.amount());
                return List.of(new InspectedDeposit(
                        VeinCategory.IP_RESERVOIR,
                        fluidId.toString(),
                        rInfo.getX() >> 4,
                        rInfo.getZ() >> 4,
                        new BlockPos(rInfo.getX(), level.getSeaLevel(), rInfo.getZ()),
                        2,
                        fluidId.toString(),
                        List.of(),
                        amount > 0L ? VeinGrade.NORMAL : VeinGrade.DEPLETED,
                        0,
                        amount,
                        Math.max(amount, 1L),
                        amount <= 0L
                ));
            }
            return List.of();
        }
        if (info instanceof SurveyScan scan) {
            return scanReservoirs(level, new ChunkPos(scan.getX() >> 4, scan.getZ() >> 4), 2);
        }
        return List.of();
    }

    private static InspectedDeposit toInspectedDeposit(ServerLevel level, Reservoir reservoir) {
        RecipeHolder<ReservoirType> holder = reservoir.getType();
        if (holder == null || holder.value() == null) {
            return null;
        }
        ReservoirBoundingBox box = reservoir.getBoundingBox();
        if (box == null) {
            return null;
        }
        ReservoirType type = holder.value();
        ResourceLocation fluidLoc = type.fluidLocation;
        String fluidId = fluidLoc != null ? fluidLoc.toString() : "";
        if (fluidId.isEmpty()) {
            Fluid fluid = reservoir.getFluid();
            if (fluid != null && fluid != Fluids.EMPTY) {
                fluidId = BuiltInRegistries.FLUID.getKey(fluid).toString();
            }
        }

        BlockPos rawCenter = box.getCenter();
        int centerX = rawCenter.getX();
        int centerZ = rawCenter.getZ();
        int chunkX = centerX >> 4;
        int chunkZ = centerZ >> 4;
        BlockPos centerPos = new BlockPos(centerX, level.getSeaLevel(), centerZ);

        int halfSpan = Math.max(box.xMax() - box.xMin(), box.zMax() - box.zMin()) / 2;
        int footprintRadius = Math.max(1, Math.min(3, (halfSpan + 8) / 16));

        boolean infinite = reservoir.isInfinite();
        long amount = Math.max(0L, reservoir.getAmount());
        long capacity = infinite ? -1L : Math.max(1L, reservoir.getCapacity());
        boolean depleted = !infinite && reservoir.isEmpty();

        VeinGrade grade;
        if (infinite) {
            grade = VeinGrade.RICH;
        } else if (depleted || amount <= 0L) {
            grade = VeinGrade.DEPLETED;
        } else {
            double ratio = (double) amount / (double) capacity;
            if (ratio >= 0.70D) {
                grade = VeinGrade.RICH;
            } else if (ratio >= 0.35D) {
                grade = VeinGrade.NORMAL;
            } else {
                grade = VeinGrade.POOR;
            }
        }

        return new InspectedDeposit(
                VeinCategory.IP_RESERVOIR,
                holder.id().toString(),
                chunkX,
                chunkZ,
                centerPos,
                footprintRadius,
                fluidId,
                List.of(),
                grade,
                0,
                amount,
                capacity,
                depleted
        );
    }

    static Component getDisplayName(String reservoirId, String fluidId) {
        if (reservoirId != null && !reservoirId.isBlank()) {
            ResourceLocation rl = ResourceLocation.tryParse(reservoirId);
            if (rl != null) {
                String key = "reservoir." + rl.getNamespace() + "." + rl.getPath();
                if (Language.getInstance().has(key)) {
                    return Component.translatable(key);
                }
            }
        }
        Component fluidName = getFluidDisplayName(fluidId);
        return Component.translatable("veinmap.crust_to_cosmos.reservoir_name_fmt", fluidName);
    }

    static Component getFluidDisplayName(String fluidId) {
        if (fluidId != null && !fluidId.isBlank()) {
            ResourceLocation rl = ResourceLocation.tryParse(fluidId);
            if (rl != null && BuiltInRegistries.FLUID.containsKey(rl)) {
                Fluid fluid = BuiltInRegistries.FLUID.get(rl);
                if (fluid != Fluids.EMPTY) {
                    return fluid.getFluidType().getDescription();
                }
            }
            String path = rl != null ? rl.getPath() : fluidId;
            return Component.literal(IgCompat.formatFallbackName(path));
        }
        return Component.literal("Unknown Fluid");
    }

    static ItemStack getCachedIcon(String fluidId) {
        String key = fluidId == null ? "" : fluidId;
        return ICON_CACHE.computeIfAbsent(key, IpReservoirInspector::resolveIcon);
    }

    private static ItemStack resolveIcon(String fluidId) {
        if (fluidId != null && !fluidId.isBlank()) {
            ResourceLocation rl = ResourceLocation.tryParse(fluidId);
            if (rl != null && BuiltInRegistries.FLUID.containsKey(rl)) {
                Fluid fluid = BuiltInRegistries.FLUID.get(rl);
                if (fluid != Fluids.EMPTY) {
                    Item bucket = fluid.getBucket();
                    if (bucket != Items.AIR) {
                        return new ItemStack(bucket);
                    }
                }
            }
        }
        return new ItemStack(Items.BUCKET);
    }

    static int getCachedThemeColor(String fluidId) {
        String key = fluidId == null ? "" : fluidId.toLowerCase(Locale.ROOT);
        return COLOR_CACHE.computeIfAbsent(key, IpReservoirInspector::resolveThemeColor);
    }

    private static int resolveThemeColor(String lowerId) {
        if (lowerId.contains("crudeoil") || lowerId.contains("crude_oil") || lowerId.contains("oil")) {
            return 0xD9822B;
        }
        if (lowerId.contains("water") || lowerId.contains("aquifer") || lowerId.contains("brine")) {
            return 0x2998FF;
        }
        if (lowerId.contains("lava") || lowerId.contains("magma")) {
            return 0xFF5A1F;
        }
        if (lowerId.contains("diesel") || lowerId.contains("gasoline") || lowerId.contains("naphtha") || lowerId.contains("fuel")) {
            return 0xE0B43A;
        }
        if (FMLEnvironment.dist == Dist.CLIENT && !lowerId.isEmpty()) {
            int tinted = ClientOnly.lookupFluidTint(lowerId);
            if (tinted != -1) {
                return tinted;
            }
        }
        int hash = lowerId.hashCode();
        int r = 60 + Math.abs((hash >> 16) & 0x6F);
        int g = 130 + Math.abs((hash >> 8) & 0x6F);
        int b = 175 + Math.abs(hash & 0x4F);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    private static final class ClientOnly {
        private static int lookupFluidTint(String fluidId) {
            try {
                ResourceLocation rl = ResourceLocation.tryParse(fluidId);
                if (rl == null || !BuiltInRegistries.FLUID.containsKey(rl)) {
                    return -1;
                }
                Fluid fluid = BuiltInRegistries.FLUID.get(rl);
                if (fluid == Fluids.EMPTY) {
                    return -1;
                }
                int tint = IClientFluidTypeExtensions.of(fluid).getTintColor() & 0xFFFFFF;
                if (tint != 0x000000 && tint != 0xFFFFFF) {
                    return tint;
                }
            } catch (Throwable ignored) {
            }
            return -1;
        }
    }
}
