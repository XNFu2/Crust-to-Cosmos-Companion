package com.xnfu.crust_to_cosmos.feature.oreprocessor.menu;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockMenu;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.core.network.OreProcessorActionPayload;
import com.xnfu.crust_to_cosmos.core.network.OreProcessorSyncPayload;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Container menu for the 230x238 Integrated Ore Processing Plant GUI.
 * Exposes 19 partitioned machine slots + 36 player inventory slots.
 */
public class OreProcessorMenu extends CtcMultiblockMenu {
    private final Player player;
    private final IMultiblockContext<OreProcessorState> serverContext;
    private final OreProcessorState serverState;

    // Client-side synchronized display state
    public long energy = 0L;
    public long energyCapacity = 100_000_000L;
    public int progress = 0;
    public int totalTicks = 0;
    public int parallel = 0;
    public OreProcessorState.Status status = OreProcessorState.Status.IDLE;
    public ResourceLocation activeRouteId = null;
    public ResourceLocation lockedRouteId = null;
    public boolean routeLocked = false;
    public boolean autoExport = true;
    public boolean voidWasteFluids = true;
    public boolean voidOverflowByproducts = false;
    public boolean rsInverted = false;
    public final List<FluidStack> inputFluids = new ArrayList<>();
    public final List<FluidStack> outputFluids = new ArrayList<>();

    private int syncCooldown = 0;
    private int lastSentStateVersion = -1;
    private long lastSentEnergy = -1L;
    private int lastSentProgress = -1;
    private int lastSentStatus = -1;

    @Override
    protected double maxValidDistanceSqr() {
        return 400.0;
    }

    /** Client constructor invoked by {@code IMenuTypeExtension}. */
    public OreProcessorMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, null, extraData.readBlockPos());
    }

    /** Server constructor. */
    public OreProcessorMenu(
            int containerId,
            Inventory playerInv,
            IMultiblockContext<OreProcessorState> context,
            BlockPos masterPos
    ) {
        super(OreProcessorRegistration.MENU_TYPE.get(), containerId, masterPos, context);
        this.player = playerInv.player;
        this.serverContext = context;
        this.serverState = context != null ? context.getState() : null;

        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
            inputFluids.add(FluidStack.EMPTY);
        }
        for (int i = 0; i < OreProcessorState.OUTPUT_TANK_COUNT; i++) {
            outputFluids.add(FluidStack.EMPTY);
        }

        IItemHandler itemHandler = serverState != null
                ? serverState.inventory
                : new ItemStackHandler(OreProcessorState.TOTAL_SLOTS);

        // --- Primary Ore Input Slots (0..3, 2x2) ---
        addGridSlots(itemHandler, OreProcessorState.SLOT_PRIMARY_IN_START, 2, 2, 11, 28, false);
        // --- Solid Additive Slots (4..7, 2x2) ---
        addGridSlots(itemHandler, OreProcessorState.SLOT_ADDITIVE_START, 2, 2, 11, 71, false);
        // --- Non-consumed Mold / Catalyst Slot (8) ---
        this.addSlot(new SlotItemHandler(itemHandler, OreProcessorState.SLOT_MOLD, 58, 36) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return serverState == null
                        ? isMoldLikeClient(stack)
                        : OreProcessorRecipeCache.getMoldRegistry().isSupportedMold(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        // --- Primary Output Slots (9..12, 2x2) ---
        addGridSlots(itemHandler, OreProcessorState.SLOT_PRIMARY_OUT_START, 2, 2, 142, 28, true);
        // --- Byproduct Output Slots (13..18, 3x2) ---
        addGridSlots(itemHandler, OreProcessorState.SLOT_BYPRODUCT_START, 3, 2, 134, 71, true);

        // --- Player Inventory (3x9) ---
        int invLeft = 35;
        int invTop = 156;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, invLeft + col * 18, invTop + row * 18));
            }
        }
        // --- Player Hotbar (1x9) ---
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, invLeft + col * 18, invTop + 58));
        }

        if (serverState != null && player instanceof ServerPlayer sp) {
            pushSync(sp, true);
        }
    }

    private void addGridSlots(IItemHandler handler, int startIndex, int cols, int rows, int x, int y, boolean outputOnly) {
        int idx = startIndex;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                final int slotIdx = idx++;
                this.addSlot(new SlotItemHandler(handler, slotIdx, x + c * 18, y + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return !outputOnly;
                    }
                });
            }
        }
    }

    private static boolean isMoldLikeClient(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return "immersivegeology".equals(id.getNamespace()) && id.getPath().startsWith("mold_");
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (serverState == null || !(player instanceof ServerPlayer sp)) {
            return;
        }
        syncCooldown++;
        int curProg = serverState.activeJob != null ? serverState.activeJob.progress : 0;
        boolean changed = serverState.stateVersion != lastSentStateVersion
                || serverState.energy.getLongEnergyStored() != lastSentEnergy
                || curProg != lastSentProgress
                || serverState.status.ordinal() != lastSentStatus;
        if (changed && syncCooldown >= 2) {
            pushSync(sp, false);
            syncCooldown = 0;
        }
    }

    public void pushSync(ServerPlayer sp, boolean force) {
        if (serverState == null) {
            return;
        }
        int prog = serverState.activeJob != null ? serverState.activeJob.progress : 0;
        int tot = serverState.activeJob != null ? serverState.activeJob.totalTicks : 0;
        int par = serverState.activeJob != null ? serverState.activeJob.parallelCount : 0;
        ResourceLocation actRoute = serverState.activeJob != null
                ? serverState.activeJob.routeId : serverState.lastMatchedRouteId;

        List<FluidStack> inList = new ArrayList<>(OreProcessorState.INPUT_TANK_COUNT);
        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
            inList.add(serverState.inputTanks[i].getFluid().copy());
        }
        List<FluidStack> outList = new ArrayList<>(OreProcessorState.OUTPUT_TANK_COUNT);
        for (int i = 0; i < OreProcessorState.OUTPUT_TANK_COUNT; i++) {
            outList.add(serverState.outputTanks[i].getFluid().copy());
        }

        lastSentStateVersion = serverState.stateVersion;
        lastSentEnergy = serverState.energy.getLongEnergyStored();
        lastSentProgress = prog;
        lastSentStatus = serverState.status.ordinal();

        ModNetwork.sendOreProcessorSync(sp, new OreProcessorSyncPayload(
                masterPos,
                serverState.energy.getLongEnergyStored(),
                serverState.getEnergyCapacity(),
                prog, tot, par,
                serverState.status.ordinal(),
                Optional.ofNullable(actRoute),
                Optional.ofNullable(serverState.lockedRouteId),
                serverState.routeLocked,
                serverState.autoExport,
                serverState.voidWasteFluids,
                serverState.voidOverflowByproducts,
                serverState.isRedstoneInverted(sp.registryAccess()),
                inList, outList
        ));
    }

    public void applySyncPayload(OreProcessorSyncPayload payload) {
        if (!this.masterPos.equals(payload.masterPos())) {
            return;
        }
        this.energy = payload.energy();
        this.energyCapacity = Math.max(1L, payload.energyCapacity());
        this.progress = payload.progress();
        this.totalTicks = payload.totalTicks();
        this.parallel = payload.parallel();
        this.status = OreProcessorState.Status.byOrdinal(payload.statusOrdinal());
        this.activeRouteId = payload.activeRouteId().orElse(null);
        this.lockedRouteId = payload.lockedRouteId().orElse(null);
        this.routeLocked = payload.routeLocked();
        this.autoExport = payload.autoExport();
        this.voidWasteFluids = payload.voidWasteFluids();
        this.voidOverflowByproducts = payload.voidOverflowByproducts();
        this.rsInverted = payload.rsInverted();

        for (int i = 0; i < Math.min(OreProcessorState.INPUT_TANK_COUNT, payload.inputFluids().size()); i++) {
            this.inputFluids.set(i, payload.inputFluids().get(i));
        }
        for (int i = 0; i < Math.min(OreProcessorState.OUTPUT_TANK_COUNT, payload.outputFluids().size()); i++) {
            this.outputFluids.set(i, payload.outputFluids().get(i));
        }
    }

    public void handleAction(ServerPlayer sender, OreProcessorActionPayload.Action action, int index) {
        if (serverState == null || serverContext == null) {
            return;
        }
        switch (action) {
            case CYCLE_ROUTE_PREV -> cycleRoute(serverState, -1);
            case CYCLE_ROUTE_NEXT -> cycleRoute(serverState, +1);
            case TOGGLE_LOCK_ROUTE -> {
                serverState.routeLocked = !serverState.routeLocked;
                if (serverState.routeLocked && serverState.lockedRouteId == null) {
                    serverState.lockedRouteId = serverState.activeJob != null
                            ? serverState.activeJob.routeId
                            : findFirstAvailableRouteId(serverState);
                }
            }
            case TOGGLE_AUTO_EXPORT -> serverState.autoExport = !serverState.autoExport;
            case TOGGLE_VOID_WASTE_FLUID -> serverState.voidWasteFluids = !serverState.voidWasteFluids;
            case TOGGLE_VOID_OVERFLOW_ITEM -> serverState.voidOverflowByproducts = !serverState.voidOverflowByproducts;
            case CLEAR_INPUT_TANK -> {
                if (index >= 0 && index < OreProcessorState.INPUT_TANK_COUNT) {
                    serverState.inputTanks[index].drain(OreProcessorState.TANK_CAPACITY_MB, IFluidHandler.FluidAction.EXECUTE);
                }
            }
            case TOGGLE_REDSTONE_MODE -> {
                // Redstone mode toggled cleanly via Engineer's Hammer on (4,1,0) or future extension
            }
        }
        serverState.notifyChanged();
        serverContext.markDirtyAndSync();
        pushSync(sender, true);
    }

    private static ResourceLocation findFirstAvailableRouteId(OreProcessorState state) {
        for (int i = OreProcessorState.SLOT_PRIMARY_IN_START; i < OreProcessorState.SLOT_PRIMARY_IN_END; i++) {
            ItemStack s = state.inventory.getStackInSlot(i);
            if (!s.isEmpty()) {
                List<CompiledOreRoute> list = OreProcessorRecipeCache.getRoutesForInput(s.getItem());
                if (!list.isEmpty()) {
                    return list.get(0).routeId();
                }
            }
        }
        return state.lastMatchedRouteId;
    }

    private static void cycleRoute(OreProcessorState state, int delta) {
        List<CompiledOreRoute> pool = List.of();
        for (int i = OreProcessorState.SLOT_PRIMARY_IN_START; i < OreProcessorState.SLOT_PRIMARY_IN_END; i++) {
            ItemStack s = state.inventory.getStackInSlot(i);
            if (!s.isEmpty()) {
                List<CompiledOreRoute> list = OreProcessorRecipeCache.getRoutesForInput(s.getItem());
                if (!list.isEmpty()) {
                    pool = list;
                    break;
                }
            }
        }
        if (pool.isEmpty()) {
            return;
        }
        int curIdx = 0;
        ResourceLocation curId = state.lockedRouteId != null ? state.lockedRouteId : state.lastMatchedRouteId;
        if (curId != null) {
            for (int i = 0; i < pool.size(); i++) {
                if (pool.get(i).routeId().equals(curId)) {
                    curIdx = i;
                    break;
                }
            }
        }
        int nextIdx = Math.floorMod(curIdx + delta, pool.size());
        state.lockedRouteId = pool.get(nextIdx).routeId();
        state.routeLocked = true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        int machineEnd = OreProcessorState.TOTAL_SLOTS;
        int playerEnd = this.slots.size();

        if (index < machineEnd) {
            if (!this.moveItemStackTo(stack, machineEnd, playerEnd, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // Smart routing: mold -> slot 8, primary ore -> 0..3, additive -> 4..7
            boolean isMold = serverState == null
                    ? isMoldLikeClient(stack)
                    : OreProcessorRecipeCache.getMoldRegistry().isSupportedMold(stack);
            if (isMold) {
                if (!this.moveItemStackTo(stack, OreProcessorState.SLOT_MOLD, OreProcessorState.SLOT_MOLD + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (serverState != null && OreProcessorRecipeCache.isValidPrimaryInput(stack)) {
                if (!this.moveItemStackTo(stack, OreProcessorState.SLOT_PRIMARY_IN_START, OreProcessorState.SLOT_PRIMARY_IN_END, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (serverState != null && OreProcessorRecipeCache.isKnownAdditive(stack)) {
                if (!this.moveItemStackTo(stack, OreProcessorState.SLOT_ADDITIVE_START, OreProcessorState.SLOT_ADDITIVE_END, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                // Fallback try primary then additive
                if (!this.moveItemStackTo(stack, OreProcessorState.SLOT_PRIMARY_IN_START, OreProcessorState.SLOT_PRIMARY_IN_END, false)
                        && !this.moveItemStackTo(stack, OreProcessorState.SLOT_ADDITIVE_START, OreProcessorState.SLOT_ADDITIVE_END, false)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
