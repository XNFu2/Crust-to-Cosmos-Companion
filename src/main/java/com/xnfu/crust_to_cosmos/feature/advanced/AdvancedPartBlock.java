package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.List;
import java.util.Map;

class AdvancedPartBlock extends Block implements EntityBlock {
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty PROXY = BooleanProperty.create("multiblockslave");
    private static final Map<Direction, VoxelShape> INLETS = Map.of(
            Direction.WEST, box(.25, 0, 0, 16, 16, 16),
            Direction.EAST, box(0, 0, 0, 15.75, 16, 16),
            Direction.NORTH, box(0, 0, .25, 16, 16, 16),
            Direction.SOUTH, box(0, 0, 0, 16, 16, 15.75));
    private final AdvancedMachine machine;

    AdvancedMachine machine() { return machine; }

    AdvancedPartBlock(AdvancedMachine machine) {
        super(AdvancedMachine.metal().noOcclusion().pushReaction(PushReaction.BLOCK));
        this.machine = machine;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(PROXY, false));
    }

    AdvancedPartBlock(Properties properties) {
        super(properties);
        machine = null; // loose material, or a proxy whose type is selected by its assembly state
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROXY);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return (state.getValue(PROXY) ? machine.proxyType() : machine.blockEntityType()).create(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || machine == null || state.getValue(PROXY) || type != machine.blockEntityType()) return null;
        return (world, pos, current, entity) -> ((AdvancedBlockEntity) entity).tick();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext collision && collision.getEntity() instanceof ItemEntity
                && level.getBlockEntity(pos) instanceof AdvancedBlockEntity part
                && part.hasPort(part.layout().input)) {
            return INLETS.get(part.portFace());
        }
        return super.getCollisionShape(state, level, pos, context);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ItemEntity item) || !item.isAlive()
                || !(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)) return;
        var storage = part.port(null, part.layout().input);
        if (storage == null) return;
        var left = ItemHandlerHelper.insertItemStacked(storage.input, item.getItem().copy(), false);
        if (left.isEmpty()) item.discard();
        else if (left.getCount() != item.getItem().getCount()) item.setItem(left);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)) return 0;
        var storage = part.port(null, part.layout().comparatorPos());
        return storage == null ? 0 : level.isClientSide ? storage.clientSignal : storage.signal();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || !(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!part.isLegacy() && AdvancedSocket.isBay(part.layout(), part.localPos())
                && AdvancedSocket.accepts(stack)) {
            if (!level.isClientSide) AdvancedSocket.swap(part, player, hand);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (part.hasPort(part.layout().fluid) || part.isLegacy() && part.isMaster()) {
            var owner = part.master();
            if (owner != null) {
                var target = owner.isLegacy() ? owner.legacyDrain() : owner.state().tank;
                if (target != null && (level.isClientSide || FluidUtil.interactWithFluidHandler(player, hand, target))) {
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                BlockHitResult hit) {
        if (state.hasProperty(AdvancedComponentBlock.ASSEMBLY)
                && state.getValue(AdvancedComponentBlock.ASSEMBLY) == AdvancedComponentBlock.Assembly.NONE)
            return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)
                || !(player instanceof ServerPlayer server)) return InteractionResult.PASS;
        var machine = part.machine();
        var master = part.master();
        if (master == null) AdvancedAssembly.message(player, "unloaded");
        else if ((part.isMaster() || part.isLegacy()) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            AdvancedAssembly.dismantle(level, master, player);
        } else if (part.isLegacy()) {
            AdvancedAssembly.message(player, "legacy", master.getBlockPos().toShortString(), master.state().tank.getFluidAmount());
        } else if (part.localPos().equals(part.layout().redstonePos()) && player.getMainHandItem().isEmpty()) {
            var storage = master.state();
            storage.inverted = !storage.inverted;
            storage.markDirty.run();
            master.sync();
            AdvancedAssembly.message(player, storage.inverted ? "enabled" : "disabled");
        } else {
            var anchor = master.getBlockPos();
            server.openMenu(new SimpleMenuProvider((id, inv, p) ->
                    new AdvancedMenu(machine, id, inv, master.state(), anchor, pos), machine.title()),
                    buf -> buf.writeBlockPos(anchor).writeBlockPos(pos));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        boolean attached = machine != null || state.getValue(AdvancedComponentBlock.ASSEMBLY) != AdvancedComponentBlock.Assembly.NONE;
        var old = !level.isClientSide && attached && !replacement.is(this) ? level.getBlockEntity(pos) : null;
        super.onRemove(state, level, pos, replacement, moving);
        if (old instanceof AdvancedBlockEntity part) AdvancedAssembly.dismantle(level, part);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (machine == null) return super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof AdvancedBlockEntity part) {
            var component = part.original().getBlock().asItem().getDefaultInstance();
            if (!component.isEmpty()) return List.of(component);
        }
        return List.of();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        if (machine == null) return asItem().getDefaultInstance();
        if (level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)
            return part.original().getBlock().asItem().getDefaultInstance();
        return machine.controller().getDefaultInstance();
    }
}
