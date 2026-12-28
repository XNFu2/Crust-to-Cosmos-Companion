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
import net.minecraft.world.level.block.Rotation;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class AdvancedPartBlock extends Block implements EntityBlock {
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty PROXY = BooleanProperty.create("multiblockslave");
    private static final Map<Direction, VoxelShape> INLETS = Map.of(
            Direction.WEST, box(.25, 0, 0, 16, 16, 16),
            Direction.EAST, box(0, 0, 0, 15.75, 16, 16),
            Direction.NORTH, box(0, 0, .25, 16, 16, 16),
            Direction.SOUTH, box(0, 0, 0, 16, 16, 15.75));
    private final Map<Rotation, Map<BlockPos, VoxelShape>> shapes = new EnumMap<>(Rotation.class);
    private final AdvancedMachine machine;

    AdvancedPartBlock(AdvancedMachine machine) {
        super(AdvancedMachine.metal().noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK)
                .isViewBlocking((state, level, pos) -> false));
        this.machine = machine;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(PROXY, false));
        for (Rotation r : Rotation.values()) shapes.put(r, new ConcurrentHashMap<>());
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
        if (state.getValue(PROXY) || type != machine.blockEntityType()) return null;
        return (world, pos, current, entity) -> ((AdvancedBlockEntity) entity).tick();
    }

    private VoxelShape rotatedShape(BlockPos local, Rotation r) {
        var shape = machine.layout.getShape(local);
        if (r == Rotation.NONE || shape == Shapes.block()) return shape;
        VoxelShape result = Shapes.empty();
        for (var b : shape.toAabbs()) {
            var next = switch (r) {
                case CLOCKWISE_90 -> Shapes.box(1-b.maxZ, b.minY, b.minX, 1-b.minZ, b.maxY, b.maxX);
                case COUNTERCLOCKWISE_90 -> Shapes.box(b.minZ, b.minY, 1-b.maxX, b.maxZ, b.maxY, 1-b.minX);
                case CLOCKWISE_180 -> Shapes.box(1-b.maxX, b.minY, 1-b.maxZ, 1-b.minX, b.maxY, 1-b.minZ);
                default -> shape;
            };
            result = Shapes.or(result, next);
        }
        return result;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part) || part.isLegacy()) return Shapes.block();
        var rotation = part.rotation();
        return shapes.get(rotation).computeIfAbsent(part.localPos(), p -> rotatedShape(p, rotation));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext collision && collision.getEntity() instanceof ItemEntity
                && level.getBlockEntity(pos) instanceof AdvancedBlockEntity part
                && machine.layout.input.equals(part.localPos())) {
            return INLETS.get(part.rotation().rotate(machine.layout.getVisualFacing(part.localPos())));
        }
        return getShape(state, level, pos, context);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ItemEntity item) || !item.isAlive()
                || !(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)) return;
        var storage = part.port(null, machine.layout.input);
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
        var storage = part.port(null, machine.layout.comparatorPos());
        return storage == null ? 0 : level.isClientSide ? storage.clientSignal : storage.signal();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.isEmpty() && level.getBlockEntity(pos) instanceof AdvancedBlockEntity part
                && (part.layout().fluid.equals(part.localPos()) || part.isLegacy() && part.isMaster())) {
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
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof AdvancedBlockEntity part)
                || !(player instanceof ServerPlayer server)) return InteractionResult.PASS;
        var master = part.master();
        if (master == null) AdvancedAssembly.message(player, "unloaded");
        else if ((part.isMaster() || part.isLegacy()) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            AdvancedAssembly.dismantle(level, master, player);
        } else if (part.isLegacy()) {
            AdvancedAssembly.message(player, "legacy", master.getBlockPos().toShortString(), master.state().tank.getFluidAmount());
        } else if (part.localPos().equals(machine.layout.redstonePos()) && player.getMainHandItem().isEmpty()) {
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
        var old = !level.isClientSide && !replacement.is(this) ? level.getBlockEntity(pos) : null;
        super.onRemove(state, level, pos, replacement, moving);
        if (old instanceof AdvancedBlockEntity part) AdvancedAssembly.dismantle(level, part);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof AdvancedBlockEntity part) {
            var component = part.original().getBlock().asItem().getDefaultInstance();
            if (!component.isEmpty()) return List.of(component);
        }
        return List.of();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        return machine.controller().getDefaultInstance();
    }
}
