package com.xnfu.crust_to_cosmos.feature.multiblock;

import blusunrize.immersiveengineering.api.IETags;
import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import blusunrize.immersiveengineering.api.multiblocks.blocks.component.RedstoneControl;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.multiblocks.blocks.util.RelativeBlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.List;

/**
 * Shared inventory, fluid tank, coordinate face, recipe-batching, NBT, and Engineer's Hammer utilities
 * for all five Crust to Cosmos IE multiblocks.
 */
public final class MultiblockInventoryUtils {
    private static final ResourceLocation HAMMER_ID =
            ResourceLocation.fromNamespaceAndPath("immersiveengineering", "hammer");

    private MultiblockInventoryUtils() {
    }

    /**
     * IE unrotated TemplateMultiblock coordinate convention:
     * When a player stands outside at z = SIZE_Z and hammers the SOUTH face of the trigger block,
     * TemplateMultiblock uses Rotation.NONE and MultiblockOrientation.front() == NORTH.
     * In that orientation, RelativeBlockFace.forFront(orient) maps:
     * - BACK  -> SOUTH (+Z, hammered front wall at z = SIZE_Z - 1)
     * - FRONT -> NORTH (-Z, rear wall at z = 0)
     * - RIGHT -> WEST  (-X, x = 0)
     * - LEFT  -> EAST  (+X, x = SIZE_X - 1)
     */
    public static final class Faces {
        public static final RelativeBlockFace FRONT = RelativeBlockFace.BACK;        // SOUTH (z = SIZE_Z - 1)
        public static final RelativeBlockFace BACK = RelativeBlockFace.FRONT;        // NORTH (z = 0)
        public static final RelativeBlockFace WEST_X0 = RelativeBlockFace.RIGHT;     // WEST  (x = 0)
        public static final RelativeBlockFace EAST_XMAX = RelativeBlockFace.LEFT;    // EAST  (x = SIZE_X - 1)
        public static final RelativeBlockFace UP = RelativeBlockFace.UP;             // UP    (y = SIZE_Y - 1)
        public static final RelativeBlockFace DOWN = RelativeBlockFace.DOWN;         // DOWN  (y = 0)

        private Faces() {
        }
    }

    public static boolean isHammer(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.is(IETags.hammers) || BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(HAMMER_ID);
    }

    /**
     * Triggers an immediate client-side ModelData + chunk-mesh refresh for every formed part
     * of a multiblock (both Vanilla and Sodium), ensuring dummy/master blocks visibly transform
     * right after hammering or chunk load.
     *
     * @return {@code true} once every occupied blueprint part has synced its master context.
     */
    public static boolean refreshFormedModels(IMultiblockContext<?> context, CtcMultiblockStructure structure) {
        Level rawLevel = context.getLevel().getRawLevel();
        if (!rawLevel.isClientSide) {
            return false;
        }
        boolean allReady = true;
        for (BlockPos localPos : structure.getBlueprint().keySet()) {
            BlockPos worldPos = context.getLevel().toAbsolute(localPos);
            BlockEntity be = rawLevel.getBlockEntity(worldPos);
            if (be instanceof IMultiblockBE<?> mbBe
                    && mbBe.getHelper() != null
                    && mbBe.getHelper().getContext() != null) {
                be.requestModelDataUpdate();
                BlockState bs = rawLevel.getBlockState(worldPos);
                rawLevel.sendBlockUpdated(worldPos, bs, bs, 8);
            } else {
                allReady = false;
            }
        }
        return allReady;
    }

    public static boolean isRedstoneInverted(RedstoneControl.RSState rsState, HolderLookup.Provider registries) {
        CompoundTag probe = new CompoundTag();
        rsState.writeSaveNBT(probe, registries);
        return probe.getBoolean("rsEnablesMachine");
    }

    public static FluidStack readFluidTankFromNbt(HolderLookup.Provider registries, CompoundTag tankTag, int capacity) {
        if (tankTag == null || tankTag.isEmpty()) {
            return FluidStack.EMPTY;
        }
        FluidTank tmp = new FluidTank(Math.max(1, capacity));
        tmp.readFromNBT(registries, tankTag);
        return tmp.getFluid().copy();
    }

    /**
     * Computes the maximum feasible parallel count for a list of {@link IngredientWithSize}
     * using greedy slot-pool subtraction, preventing overlapping ingredients from double-counting
     * items in the same slot.
     */
    public static int computeMaxItemParallel(
            ItemStackHandler inv,
            int start,
            int end,
            List<IngredientWithSize> reqs,
            int maxP
    ) {
        if (maxP <= 0) {
            return 0;
        }
        if (reqs == null || reqs.isEmpty()) {
            return maxP;
        }
        int slots = end - start;
        long available = 0;
        for (int slot = start; slot < end; slot++) {
            available += inv.getStackInSlot(slot).getCount();
        }
        if (available == 0) {
            return 0;
        }
        long perBatch = 0;
        for (IngredientWithSize ing : reqs) {
            perBatch += Math.max(1, ing.getCount());
        }
        int upper = (int) Math.min(maxP, available / perBatch);
        if (upper == 0) {
            return 0;
        }

        // Keep consumeItemInputs' ingredient and slot order. Larger batches can only
        // leave fewer items in each slot, so the feasible counts form a prefix.
        int[] remaining = new int[slots];
        int lower = 0;
        int candidate = upper;
        while (lower < upper) {
            for (int i = 0; i < slots; i++) {
                remaining[i] = inv.getStackInSlot(start + i).getCount();
            }
            boolean fits = true;
            for (IngredientWithSize ing : reqs) {
                long need = (long) Math.max(1, ing.getCount()) * candidate;
                for (int i = 0; i < slots && need > 0; i++) {
                    if (remaining[i] > 0 && ing.testIgnoringSize(inv.getStackInSlot(start + i))) {
                        int take = (int) Math.min(remaining[i], need);
                        remaining[i] -= take;
                        need -= take;
                    }
                }
                if (need > 0) {
                    fits = false;
                    break;
                }
            }
            if (fits) {
                lower = candidate;
            } else {
                upper = candidate - 1;
            }
            candidate = upper - (upper - lower) / 2;
        }
        return lower;
    }

    public static void consumeItemInputs(
            ItemStackHandler inv,
            int start,
            int end,
            List<IngredientWithSize> reqs,
            int parallel
    ) {
        if (reqs == null || parallel <= 0) {
            return;
        }
        for (IngredientWithSize ing : reqs) {
            long rem = (long) Math.max(1, ing.getCount()) * parallel;
            for (int s = start; s < end && rem > 0; s++) {
                ItemStack stack = inv.getStackInSlot(s);
                if (!stack.isEmpty() && ing.testIgnoringSize(stack)) {
                    rem -= inv.extractItem(s, (int) Math.min(rem, stack.getCount()), false).getCount();
                }
            }
        }
    }

    public static void splitStacks(List<ItemStack> out, ItemStack proto, int totalCount) {
        if (proto.isEmpty() || totalCount <= 0) {
            return;
        }
        int max = Math.max(1, proto.getMaxStackSize());
        int rem = totalCount;
        while (rem > 0) {
            int take = Math.min(max, rem);
            out.add(proto.copyWithCount(take));
            rem -= take;
        }
    }

    public static boolean canInsertAll(ItemStackHandler inv, List<ItemStack> stacks, int start, int end) {
        if (stacks.isEmpty()) {
            return true;
        }
        int slots = end - start;
        // Stack references are read-only. Only the simulated counts change.
        ItemStack[] types = new ItemStack[slots];
        int[] counts = new int[slots];
        for (int i = 0; i < slots; i++) {
            types[i] = inv.getStackInSlot(start + i);
            counts[i] = types[i].getCount();
        }
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            int left = stack.getCount();
            int max = stack.getMaxStackSize();
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int i = 0; i < slots && left > 0; i++) {
                    boolean empty = counts[i] == 0;
                    if (empty != (pass == 1) || (!empty && !ItemStack.isSameItemSameComponents(types[i], stack))
                            || !inv.isItemValid(start + i, stack)) {
                        continue;
                    }
                    int space = Math.min(max, inv.getSlotLimit(start + i)) - counts[i];
                    if (space > 0) {
                        int moved = Math.min(space, left);
                        types[i] = stack;
                        counts[i] += moved;
                        left -= moved;
                    }
                }
            }
            if (left > 0) {
                return false;
            }
        }
        return true;
    }

    public static void insertRange(ItemStackHandler inv, ItemStack stack, int start, int end) {
        // Match canInsertAll: reserve empty slots for distinct products.
        ItemStack rem = stack;
        for (int pass = 0; pass < 2 && !rem.isEmpty(); pass++) {
            for (int i = start; i < end && !rem.isEmpty(); i++) {
                if (inv.getStackInSlot(i).isEmpty() == (pass == 1)) {
                    rem = inv.insertItem(i, rem, false);
                }
            }
        }
    }

    public static void pushRangeToNeighbor(
            Level level,
            BlockPos neighborPos,
            Direction accessSide,
            ItemStackHandler inv,
            int start,
            int end
    ) {
        // The usual idle path must not query a neighbouring block or load a chunk.
        while (start < end && inv.getStackInSlot(start).isEmpty()) start++;
        if (start == end || !level.hasChunkAt(neighborPos)) return;
        IItemHandler target = level.getCapability(Capabilities.ItemHandler.BLOCK, neighborPos, accessSide);
        if (target == null) {
            return;
        }
        for (int i = start; i < end; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) {
                continue;
            }
            ItemStack sim = s.copy();
            for (int t = 0; t < target.getSlots() && !sim.isEmpty(); t++) {
                ItemStack left = target.insertItem(t, sim, false);
                int moved = sim.getCount() - left.getCount();
                if (moved > 0) {
                    inv.extractItem(i, moved, false);
                }
                sim = left;
            }
        }
    }

    public static void pushFluidToNeighbor(
            Level level,
            BlockPos neighborPos,
            Direction accessSide,
            FluidTank tank
    ) {
        if (tank.isEmpty()) {
            return;
        }
        IFluidHandler target = level.getCapability(Capabilities.FluidHandler.BLOCK, neighborPos, accessSide);
        if (target == null) {
            return;
        }
        FluidStack toPush = tank.getFluid().copy();
        int accepted = target.fill(toPush, IFluidHandler.FluidAction.EXECUTE);
        if (accepted > 0) {
            tank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    public static final class RangeItemView implements IItemHandler {
        private final ItemStackHandler backing;
        private final int start;
        private final int end;
        private final boolean allowInsert;
        private final boolean allowExtract;

        public RangeItemView(ItemStackHandler backing, int start, int end, boolean allowInsert, boolean allowExtract) {
            this.backing = backing;
            this.start = start;
            this.end = end;
            this.allowInsert = allowInsert;
            this.allowExtract = allowExtract;
        }

        @Override
        public int getSlots() {
            return end - start;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return backing.getStackInSlot(start + slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return allowInsert ? backing.insertItem(start + slot, stack, simulate) : stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return allowExtract ? backing.extractItem(start + slot, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return backing.getSlotLimit(start + slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return allowInsert && backing.isItemValid(start + slot, stack);
        }
    }

    public static final class SmartMultiInputFluidHandler implements IFluidHandler {
        private final FluidTank[] tanks;

        public SmartMultiInputFluidHandler(FluidTank[] tanks) {
            this.tanks = tanks;
        }

        @Override
        public int getTanks() {
            return tanks.length;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return tanks[tank].getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return tanks[tank].getCapacity();
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return tanks[tank].isFluidValid(stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) {
                return 0;
            }
            for (FluidTank t : tanks) {
                if (!t.isEmpty() && FluidStack.isSameFluidSameComponents(t.getFluid(), resource)) {
                    return t.fill(resource, action);
                }
            }
            for (FluidTank t : tanks) {
                if (t.isEmpty()) {
                    return t.fill(resource, action);
                }
            }
            return 0;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    }

    public static final class InputOnlyTankView implements IFluidHandler {
        private final FluidTank tank;

        public InputOnlyTankView(FluidTank tank) {
            this.tank = tank;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int t) {
            return tank.getFluid();
        }

        @Override
        public int getTankCapacity(int t) {
            return tank.getCapacity();
        }

        @Override
        public boolean isFluidValid(int t, FluidStack stack) {
            return tank.isFluidValid(stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return tank.fill(resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    }

    public static final class ExtractOnlyTankView implements IFluidHandler {
        private final FluidTank tank;

        public ExtractOnlyTankView(FluidTank tank) {
            this.tank = tank;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int t) {
            return tank.getFluid();
        }

        @Override
        public int getTankCapacity(int t) {
            return tank.getCapacity();
        }

        @Override
        public boolean isFluidValid(int t, FluidStack stack) {
            return false;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return 0;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return tank.drain(resource, action);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return tank.drain(maxDrain, action);
        }
    }
}
