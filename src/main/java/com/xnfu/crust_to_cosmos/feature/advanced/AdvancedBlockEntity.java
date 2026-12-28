package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Proxies persist only their local position. Only the controller allocates storage and ticks. */
public final class AdvancedBlockEntity extends BlockEntity {
    private final AdvancedMachine machine;
    private final AdvancedState state;
    private BlockPos local;
    private boolean legacy, initialized, unloaded;
    boolean detached;

    AdvancedBlockEntity(AdvancedMachine machine, boolean main, BlockPos pos, BlockState block) {
        super(main ? machine.blockEntityType() : machine.proxyType(), pos, block);
        this.machine = machine;
        local = main ? machine.layout.masterPos() : BlockPos.ZERO;
        state = main ? new AdvancedState(this::dirty, () -> level == null ? Long.MIN_VALUE : level.getGameTime(),
                () -> !legacy && !unloaded && !detached && !isRemoved()) : null;
    }

    public AdvancedMachine machine() { return machine; }
    public AdvancedState state() { return state; }
    public BlockPos localPos() { return local; }
    public boolean isMaster() { return state != null; }
    public boolean isLegacy() { return legacy; }
    AdvancedMachine.Layout layout() { return legacy ? machine.legacy : machine.layout; }

    public Rotation rotation() {
        var front = getBlockState().getValue(AdvancedPartBlock.FACING);
        // 0.2.0 saved a direction pointing into the machine.
        return AdvancedAssembly.rotation(legacy ? front.getOpposite() : front);
    }

    BlockPos anchor() {
        return isMaster() ? worldPosition : worldPosition.offset(layout().masterPos().subtract(local).rotate(rotation()));
    }

    BlockState original() { return layout().getTemplateState(local).rotate(rotation()); }

    private void dirty() {
        // Avoid notifying comparators at the controller for every FE transfer. The gauge has its own signal update.
        if (level != null && !isRemoved()) level.blockEntityChanged(worldPosition);
    }

    void attach(BlockPos localPos) {
        local = localPos;
        dirty();
    }

    AdvancedBlockEntity master() {
        if (detached || isRemoved() || level == null) return null;
        if (isMaster()) return this;
        var pos = anchor();
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                && level.getBlockEntity(pos) instanceof AdvancedBlockEntity other
                && other.isMaster() && !other.detached && !other.isRemoved()
                && layout() == other.layout() && other.rotation() == rotation()) return other;
        return null;
    }

    AdvancedState port(Direction face, BlockPos expected) {
        if (legacy || !expected.equals(local) || face != null && rotation().rotate(layout().getVisualFacing(local)) != face) {
            return null;
        }
        var owner = master();
        return owner == null ? null : owner.state;
    }

    /** The old controller can be drained before teardown, even when less than a bucket remains. */
    IFluidHandler legacyDrain() {
        return legacy && isMaster() && !detached && !isRemoved() ? new RecoveryOutlet(this) : null;
    }

    private record RecoveryOutlet(AdvancedBlockEntity owner) implements IFluidHandler {
        private boolean attached() {
            var level = owner.getLevel();
            var pos = owner.getBlockPos();
            return owner.isLegacy() && !owner.unloaded && !owner.detached && !owner.isRemoved()
                    && level != null && level.hasChunkAt(pos) && level.getBlockEntity(pos) == owner;
        }

        @Override public int getTanks() { return 1; }
        @Override public int getTankCapacity(int index) { return AdvancedState.TANK_CAPACITY; }
        @Override public FluidStack getFluidInTank(int index) {
            return attached() ? owner.state.tank.getFluid().copy() : FluidStack.EMPTY;
        }
        @Override public boolean isFluidValid(int index, FluidStack stack) { return false; }
        @Override public int fill(FluidStack resource, FluidAction action) { return 0; }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) {
            return attached() ? owner.state.tank.drain(resource, action) : FluidStack.EMPTY;
        }
        @Override public FluidStack drain(int amount, FluidAction action) {
            return amount > 0 && attached() ? owner.state.tank.drain(amount, action) : FluidStack.EMPTY;
        }
    }

    private void invalidatePorts() {
        if (level == null || level.isClientSide || !isMaster() || legacy) return;
        for (var port : layout().ports()) level.invalidateCapabilities(layout().world(worldPosition, port, rotation()));
    }

    @Override public void onLoad() {
        unloaded = false;
        super.onLoad();
        invalidatePorts();
    }

    @Override public void onChunkUnloaded() {
        unloaded = true;
        invalidatePorts();
        super.onChunkUnloaded();
    }

    void tick() {
        if (legacy || detached || !isMaster() || level == null) return;
        if (!level.isClientSide) machine.logic.tickServer(level, this);
        else {
            state.previousPhase = state.phase;
            if (state.running) state.phase = (state.phase + 0.025f) % 1f;
        }
    }

    void sync() {
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private void writePart(CompoundTag tag) {
        tag.putBoolean("ctcAssembly", !legacy);
        if (!isMaster()) tag.put("posInMB", NbtUtils.writeBlockPos(local));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        writePart(tag);
        if (isMaster()) state.writeSaveNBT(tag, provider);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        boolean initial = !initialized;
        initialized = true;
        legacy = !tag.getBoolean("ctcAssembly");
        local = isMaster() ? layout().masterPos() : NbtUtils.readBlockPos(tag, "posInMB").orElse(BlockPos.ZERO);
        if (tag.getBoolean("panelSync")) {
            if (isMaster()) state.readSyncNBT(tag, provider);
            if (initial && level != null && level.isClientSide) {
                requestModelDataUpdate();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
            }
        } else if (isMaster()) state.readSaveNBT(tag, provider);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        var tag = new CompoundTag();
        writePart(tag);
        tag.putBoolean("panelSync", true);
        if (isMaster()) state.writeSyncNBT(tag, provider);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
