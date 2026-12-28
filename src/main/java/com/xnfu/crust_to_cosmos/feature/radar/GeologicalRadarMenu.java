package com.xnfu.crust_to_cosmos.feature.radar;

import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Container menu for {@link GeologicalRadarBlock}, syncing energy, progress, counts,
 * and mode via {@link ContainerData}, plus 3 action buttons (mode, rescan, sync to Xaero map).
 */
public class GeologicalRadarMenu extends AbstractContainerMenu {
    public static final int DATA_ENERGY = 0;
    public static final int DATA_CAPACITY = 1;
    public static final int DATA_PROGRESS = 2;
    public static final int DATA_IDLE = 3;
    public static final int DATA_SWEEPING = 4;
    public static final int DATA_IE_COUNT = 5;
    public static final int DATA_IP_COUNT = 6;
    public static final int DATA_MODE = 7;
    public static final int DATA_SIZE = 8;

    public static final int BUTTON_CYCLE_MODE = 0;
    public static final int BUTTON_RESCAN = 1;
    public static final int BUTTON_SYNC_MAP = 2;

    private final ContainerData data;
    @Nullable
    private final GeologicalRadarBlockEntity radar;
    private final BlockPos pos;

    public GeologicalRadarMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    private GeologicalRadarMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        this(containerId, playerInventory, findRadar(playerInventory.player.level(), pos), pos, new SimpleContainerData(DATA_SIZE));
    }

    public GeologicalRadarMenu(int containerId, Inventory playerInventory, GeologicalRadarBlockEntity radar) {
        this(containerId, playerInventory, radar, radar.getBlockPos(), createServerData(radar));
    }

    private GeologicalRadarMenu(
            int containerId,
            Inventory playerInventory,
            @Nullable GeologicalRadarBlockEntity radar,
            BlockPos pos,
            ContainerData data
    ) {
        super(ModRegistry.GEOLOGICAL_RADAR_MENU.get(), containerId);
        this.radar = radar;
        this.pos = pos;
        this.data = data;

        this.addDataSlots(data);

        // Standard player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        // Hotbar (1x9)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 142));
        }
    }

    private static ContainerData createServerData(GeologicalRadarBlockEntity radar) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_ENERGY -> radar.getEnergyStored();
                    case DATA_CAPACITY -> GeologicalRadarBlockEntity.ENERGY_CAPACITY;
                    case DATA_PROGRESS -> radar.getProgress();
                    case DATA_IDLE -> radar.isIdle() ? 1 : 0;
                    case DATA_SWEEPING -> radar.isSweeping() ? 1 : 0;
                    case DATA_IE_COUNT -> radar.getIeCount();
                    case DATA_IP_COUNT -> radar.getIpCount();
                    case DATA_MODE -> radar.getDisplayMode();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                // Server-authoritative
            }

            @Override
            public int getCount() {
                return DATA_SIZE;
            }
        };
    }

    @Nullable
    private static GeologicalRadarBlockEntity findRadar(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof GeologicalRadarBlockEntity radar ? radar : null;
    }

    @Nullable
    public GeologicalRadarBlockEntity getRadar() {
        return radar;
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    public int getEnergyStored() {
        return data.get(DATA_ENERGY);
    }

    public int getEnergyCapacity() {
        int cap = data.get(DATA_CAPACITY);
        return cap > 0 ? cap : GeologicalRadarBlockEntity.ENERGY_CAPACITY;
    }

    public int getProgress() {
        return data.get(DATA_PROGRESS);
    }

    public boolean isIdle() {
        return data.get(DATA_IDLE) != 0;
    }

    public boolean isSweeping() {
        return data.get(DATA_SWEEPING) != 0;
    }

    public int getIeCount() {
        return data.get(DATA_IE_COUNT);
    }

    public int getIpCount() {
        return data.get(DATA_IP_COUNT);
    }

    public int getDisplayMode() {
        return data.get(DATA_MODE);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (radar == null || player.level().isClientSide) {
            return false;
        }
        return switch (id) {
            case BUTTON_CYCLE_MODE -> {
                radar.cycleDisplayMode();
                yield true;
            }
            case BUTTON_RESCAN -> {
                radar.triggerRescan();
                yield true;
            }
            case BUTTON_SYNC_MAP -> {
                if (player instanceof ServerPlayer serverPlayer) {
                    int synced = radar.syncToPlayer(serverPlayer);
                    serverPlayer.displayClientMessage(
                            Component.translatable(
                                    synced > 0
                                            ? "message.crust_to_cosmos.radar.synced"
                                            : "message.crust_to_cosmos.radar.sync_none",
                                    synced
                            ),
                            true
                    );
                }
                yield true;
            }
            default -> false;
        };
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            if (index < 27) {
                if (!this.moveItemStackTo(stack, 27, 36, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(stack, 0, 27, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        if (radar == null || radar.isRemoved()) {
            return false;
        }
        return player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D;
    }
}
