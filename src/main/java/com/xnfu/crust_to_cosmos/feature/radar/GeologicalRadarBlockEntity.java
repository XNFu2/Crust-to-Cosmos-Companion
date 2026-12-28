package com.xnfu.crust_to_cosmos.feature.radar;

import com.xnfu.crust_to_cosmos.compat.ie.IeCompat;
import com.xnfu.crust_to_cosmos.compat.ip.IpCompat;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoverySource;
import com.xnfu.crust_to_cosmos.feature.veinmap.InspectedDeposit;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinDiscoveryService;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Block entity for {@link GeologicalRadarBlock}: sweeps a 17x17 chunk area in a center-out spiral,
 * inspecting IE virtual mineral veins and IP underground fluid reservoirs directly from in-memory
 * world data (never forces chunk loads).
 */
public class GeologicalRadarBlockEntity extends BlockEntity implements MenuProvider {
    public static final int RADAR_RADIUS = 8;
    public static final int RADAR_SIZE = RADAR_RADIUS * 2 + 1;
    public static final int TOTAL_CELLS = RADAR_SIZE * RADAR_SIZE;

    public static final int ENERGY_CAPACITY = 32_000;
    public static final int ENERGY_MAX_INPUT = 256;
    public static final int ENERGY_PER_TICK = 16;
    public static final int ENERGY_PER_TICK_IDLE = 1;

    public static final int VERIFY_INTERVAL = 2;
    public static final int IDLE_RESCAN_INTERVAL = 6000;

    public static final int FLAG_IE = 1;
    public static final int FLAG_IP = 1 << 1;
    public static final int FLAG_DEPLETED = 1 << 2;

    public static final int MODE_ALL = 0;
    public static final int MODE_IE_ONLY = 1;
    public static final int MODE_IP_ONLY = 2;

    private static final int[] SPIRAL = buildSpiral();

    private final RadarEnergyStorage energyStorage = new RadarEnergyStorage();
    private final byte[] cellFlags = new byte[TOTAL_CELLS];
    private final List<RadarDeposit> deposits = new ArrayList<>();

    private boolean running = false;
    private boolean idle = false;
    private boolean lastRedstone = false;
    private int spiralCursor = 0;
    private int stepTimer = 0;
    private int idleTimer = 0;
    private int syncTimer = 0;
    private int displayMode = MODE_ALL;
    private int ieCount = 0;
    private int ipCount = 0;
    private int energySaveTick = 0;
    private boolean clientSyncDirty = false;

    public record RadarDeposit(
            VeinCategory category,
            String mineralId,
            int centerChunkX,
            int centerChunkZ,
            BlockPos centerPos,
            int footprintRadius,
            String primaryProduct,
            List<String> associates,
            VeinGrade grade,
            long amount,
            long capacity,
            boolean depleted
    ) {
        public InspectedDeposit toInspected() {
            return new InspectedDeposit(
                    category, mineralId, centerChunkX, centerChunkZ, centerPos,
                    footprintRadius, primaryProduct, associates, grade, 0, amount, capacity, depleted
            );
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putString("cat", category.name());
            tag.putString("id", mineralId);
            tag.putInt("cx", centerChunkX);
            tag.putInt("cz", centerChunkZ);
            tag.putInt("x", centerPos.getX());
            tag.putInt("y", centerPos.getY());
            tag.putInt("z", centerPos.getZ());
            tag.putInt("r", footprintRadius);
            tag.putString("primary", primaryProduct);
            ListTag assocTag = new ListTag();
            for (String a : associates) {
                assocTag.add(StringTag.valueOf(a));
            }
            tag.put("assoc", assocTag);
            tag.putString("grade", grade.name());
            tag.putLong("amt", amount);
            tag.putLong("cap", capacity);
            tag.putBoolean("dep", depleted);
            return tag;
        }

        public static RadarDeposit fromTag(CompoundTag tag) {
            VeinCategory cat = VeinCategory.byName(tag.getString("cat"));
            String id = tag.getString("id");
            if (id.isEmpty()) {
                return null;
            }
            List<String> assoc = new ArrayList<>();
            ListTag assocTag = tag.getList("assoc", Tag.TAG_STRING);
            for (int i = 0; i < assocTag.size() && i < 8; i++) {
                String s = assocTag.getString(i);
                if (!s.isEmpty()) {
                    assoc.add(s);
                }
            }
            return new RadarDeposit(
                    cat,
                    id,
                    tag.getInt("cx"),
                    tag.getInt("cz"),
                    new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")),
                    Math.max(1, Math.min(4, tag.getInt("r"))),
                    tag.getString("primary"),
                    List.copyOf(assoc),
                    VeinGrade.byName(tag.getString("grade")),
                    Math.max(0L, tag.getLong("amt")),
                    tag.getLong("cap"),
                    tag.getBoolean("dep")
            );
        }
    }

    public GeologicalRadarBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.GEOLOGICAL_RADAR_BE.get(), pos, state);
    }

    public IEnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    public int getEnergyStored() {
        return energyStorage.getEnergyStored();
    }

    public void setEnergyStored(int energy) {
        energyStorage.setEnergy(energy);
        setChanged();
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isIdle() {
        return idle;
    }

    public boolean isSweeping() {
        return running && !idle;
    }

    public int getProgress() {
        return Math.min(100, Math.round(spiralCursor * 100.0F / (float) TOTAL_CELLS));
    }

    public int getIeCount() {
        return ieCount;
    }

    public int getIpCount() {
        return ipCount;
    }

    public int getDisplayMode() {
        return displayMode;
    }

    public void cycleDisplayMode() {
        this.displayMode = (this.displayMode + 1) % 3;
        markForSync();
    }

    public byte getCellFlags(int gridX, int gridZ) {
        if (gridX < 0 || gridX >= RADAR_SIZE || gridZ < 0 || gridZ >= RADAR_SIZE) {
            return 0;
        }
        return cellFlags[gridZ * RADAR_SIZE + gridX];
    }

    public List<RadarDeposit> getDeposits() {
        return deposits;
    }

    public List<RadarDeposit> getDepositsAtGrid(int gridX, int gridZ) {
        if (gridX < 0 || gridX >= RADAR_SIZE || gridZ < 0 || gridZ >= RADAR_SIZE) {
            return List.of();
        }
        ChunkPos origin = new ChunkPos(this.worldPosition);
        int targetCx = origin.x + (gridX - RADAR_RADIUS);
        int targetCz = origin.z + (gridZ - RADAR_RADIUS);
        List<RadarDeposit> matches = new ArrayList<>();
        for (RadarDeposit d : deposits) {
            int r = d.footprintRadius();
            if (Math.abs(d.centerChunkX() - targetCx) <= r && Math.abs(d.centerChunkZ() - targetCz) <= r) {
                if (displayMode == MODE_IE_ONLY && d.category() != VeinCategory.IE_MINERAL) {
                    continue;
                }
                if (displayMode == MODE_IP_ONLY && d.category() != VeinCategory.IP_RESERVOIR) {
                    continue;
                }
                matches.add(d);
            }
        }
        return matches;
    }

    public int getComparatorOutput() {
        int total = ieCount + ipCount;
        if (total <= 0) {
            return 0;
        }
        return Math.min(15, 1 + (total * 14) / 16);
    }

    public void triggerRescan() {
        this.spiralCursor = 0;
        this.stepTimer = 0;
        this.idleTimer = 0;
        this.idle = false;
        this.deposits.clear();
        java.util.Arrays.fill(this.cellFlags, (byte) 0);
        this.ieCount = 0;
        this.ipCount = 0;
        markForSync();
    }

    public int syncToPlayer(ServerPlayer player) {
        if (!(this.level instanceof ServerLevel serverLevel) || this.deposits.isEmpty()) {
            return 0;
        }
        List<InspectedDeposit> payload = new ArrayList<>(this.deposits.size());
        for (RadarDeposit deposit : this.deposits) {
            if (displayMode == MODE_IE_ONLY && deposit.category() != VeinCategory.IE_MINERAL) {
                continue;
            }
            if (displayMode == MODE_IP_ONLY && deposit.category() != VeinCategory.IP_RESERVOIR) {
                continue;
            }
            payload.add(deposit.toInspected());
        }
        if (payload.isEmpty()) {
            return 0;
        }
        return VeinDiscoveryService.recordDeposits(player, serverLevel, payload, DiscoverySource.GEOLOGICAL_RADAR);
    }

    public void tickServer() {
        if (!(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (getBlockState().getValue(GeologicalRadarBlock.HALF) != DoubleBlockHalf.LOWER) {
            return;
        }

        // Rising-edge redstone pulse triggers a full rescan
        boolean redstone = serverLevel.hasNeighborSignal(this.worldPosition);
        if (redstone && !this.lastRedstone) {
            triggerRescan();
        }
        this.lastRedstone = redstone;

        int cost = this.idle ? ENERGY_PER_TICK_IDLE : ENERGY_PER_TICK;
        if (energyStorage.getEnergyStored() < cost) {
            if (this.running) {
                this.running = false;
                markForSync();
            }
            flushSyncIfDirty();
            return;
        }

        energyStorage.consume(cost);
        if (++this.energySaveTick >= 20) {
            this.energySaveTick = 0;
            setChanged();
        }
        if (!this.running) {
            this.running = true;
            setChanged();
        }

        if (this.idle) {
            this.idleTimer++;
            if (this.idleTimer >= IDLE_RESCAN_INTERVAL) {
                triggerRescan();
            }
        } else {
            this.stepTimer++;
            if (this.stepTimer >= VERIFY_INTERVAL) {
                this.stepTimer = 0;
                if (this.spiralCursor < TOTAL_CELLS) {
                    scanCell(serverLevel, SPIRAL[this.spiralCursor]);
                    this.spiralCursor++;
                    if (this.spiralCursor >= TOTAL_CELLS) {
                        this.idle = true;
                        this.idleTimer = 0;
                        serverLevel.updateNeighbourForOutputSignal(this.worldPosition, getBlockState().getBlock());
                        markForSync();
                    }
                }
            }
        }

        flushSyncIfDirty();
    }

    private void scanCell(ServerLevel level, int cellIndex) {
        int gx = cellIndex % RADAR_SIZE;
        int gz = cellIndex / RADAR_SIZE;
        ChunkPos origin = new ChunkPos(this.worldPosition);
        ChunkPos targetChunk = new ChunkPos(origin.x + (gx - RADAR_RADIUS), origin.z + (gz - RADAR_RADIUS));

        boolean changed = false;
        if (IeCompat.isLoaded()) {
            for (InspectedDeposit d : IeCompat.scanVirtualVeins(level, targetChunk, 0)) {
                changed |= upsertDeposit(d);
            }
        }
        if (IpCompat.isLoaded()) {
            for (InspectedDeposit d : IpCompat.scanReservoirs(level, targetChunk, 0)) {
                changed |= upsertDeposit(d);
            }
        }
        if (changed) {
            markForSync();
        }
    }

    private static RadarDeposit snapshot(InspectedDeposit d) {
        return new RadarDeposit(d.category(), d.mineralId(), d.centerChunkX(), d.centerChunkZ(),
                d.centerPos(), d.footprintRadius(), d.primaryProduct(), d.associates(), d.grade(),
                d.amount(), d.capacity(), d.depleted());
    }

    private boolean upsertDeposit(InspectedDeposit d) {
        for (int i = 0; i < deposits.size(); i++) {
            RadarDeposit existing = deposits.get(i);
            if (existing.category() == d.category() && existing.mineralId().equals(d.mineralId())
                    && existing.centerChunkX() == d.centerChunkX() && existing.centerChunkZ() == d.centerChunkZ()) {
                boolean footprintChanged = existing.depleted() != d.depleted()
                        || existing.footprintRadius() != d.footprintRadius();
                if (!footprintChanged && existing.amount() == d.amount() && existing.capacity() == d.capacity()) {
                    return false;
                }
                deposits.set(i, snapshot(d));
                // Old flags may be shared with overlapping deposits.
                if (footprintChanged) {
                    recomputeCellFlagsAndCounts();
                }
                return true;
            }
        }
        RadarDeposit added = snapshot(d);
        deposits.add(added);
        indexDeposit(added);
        return true;
    }

    private void recomputeCellFlagsAndCounts() {
        java.util.Arrays.fill(cellFlags, (byte) 0);
        ieCount = ipCount = 0;
        for (RadarDeposit d : deposits) {
            indexDeposit(d);
        }
    }

    private void indexDeposit(RadarDeposit d) {
        int flags = d.depleted() ? FLAG_DEPLETED : 0;
        if (d.category() == VeinCategory.IE_MINERAL) {
            ieCount++;
            flags |= FLAG_IE;
        } else if (d.category() == VeinCategory.IP_RESERVOIR) {
            ipCount++;
            flags |= FLAG_IP;
        }
        int r = d.footprintRadius();
        int x = d.centerChunkX() - (worldPosition.getX() >> 4) + RADAR_RADIUS;
        int z = d.centerChunkZ() - (worldPosition.getZ() >> 4) + RADAR_RADIUS;
        int maxX = Math.min(RADAR_SIZE - 1, x + r);
        int maxZ = Math.min(RADAR_SIZE - 1, z + r);
        for (int gz = Math.max(0, z - r); gz <= maxZ; gz++) {
            for (int gx = Math.max(0, x - r); gx <= maxX; gx++) {
                cellFlags[gz * RADAR_SIZE + gx] |= (byte) flags;
            }
        }
    }

    private void markForSync() {
        setChanged();
        this.clientSyncDirty = true;
    }

    private void flushSyncIfDirty() {
        if (!this.clientSyncDirty) {
            return;
        }
        this.syncTimer++;
        if (this.syncTimer >= 10) {
            this.syncTimer = 0;
            this.clientSyncDirty = false;
            if (this.level != null) {
                BlockState state = getBlockState();
                this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static int[] buildSpiral() {
        List<Integer> indices = new ArrayList<>(TOTAL_CELLS);
        for (int i = 0; i < TOTAL_CELLS; i++) {
            indices.add(i);
        }
        indices.sort(Comparator.comparingInt((Integer i) -> {
            int dx = (i % RADAR_SIZE) - RADAR_RADIUS;
            int dz = (i / RADAR_SIZE) - RADAR_RADIUS;
            return Math.max(Math.abs(dx), Math.abs(dz));
        }).thenComparingInt(i -> {
            int dx = (i % RADAR_SIZE) - RADAR_RADIUS;
            int dz = (i / RADAR_SIZE) - RADAR_RADIUS;
            return dx * dx + dz * dz;
        }));
        return indices.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        int energy = energyStorage.getEnergyStored();
        if (energy > 0) {
            components.set(ModRegistry.RADAR_ENERGY.get(), energy);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        Integer energy = componentInput.get(ModRegistry.RADAR_ENERGY.get());
        if (energy != null && energy > 0) {
            energyStorage.setEnergy(energy);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energyStorage.getEnergyStored());
        tag.putBoolean("running", running);
        tag.putBoolean("idle", idle);
        tag.putBoolean("lastRedstone", lastRedstone);
        tag.putInt("cursor", spiralCursor);
        tag.putInt("idleTimer", idleTimer);
        tag.putInt("mode", displayMode);
        ListTag list = new ListTag();
        for (RadarDeposit d : deposits) {
            list.add(d.toTag());
        }
        tag.put("deposits", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energyStorage.setEnergy(tag.getInt("energy"));
        running = tag.getBoolean("running");
        idle = tag.getBoolean("idle");
        lastRedstone = tag.getBoolean("lastRedstone");
        spiralCursor = Math.max(0, Math.min(TOTAL_CELLS, tag.getInt("cursor")));
        idleTimer = Math.max(0, tag.getInt("idleTimer"));
        displayMode = Math.max(0, Math.min(2, tag.getInt("mode")));
        deposits.clear();
        ListTag list = tag.getList("deposits", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            RadarDeposit d = RadarDeposit.fromTag(list.getCompound(i));
            if (d != null) {
                deposits.add(d);
            }
        }
        recomputeCellFlagsAndCounts();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.crust_to_cosmos.geological_radar");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new GeologicalRadarMenu(containerId, playerInventory, this);
    }

    private final class RadarEnergyStorage implements IEnergyStorage {
        private int energy;

        void setEnergy(int value) {
            this.energy = Math.max(0, Math.min(ENERGY_CAPACITY, value));
        }

        void consume(int amount) {
            if (amount > 0) {
                this.energy = Math.max(0, this.energy - amount);
            }
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (toReceive <= 0) {
                return 0;
            }
            int accepted = Math.min(ENERGY_CAPACITY - energy, Math.min(ENERGY_MAX_INPUT, toReceive));
            if (!simulate && accepted > 0) {
                energy += accepted;
                setChanged();
            }
            return accepted;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return energy;
        }

        @Override
        public int getMaxEnergyStored() {
            return ENERGY_CAPACITY;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }
}
