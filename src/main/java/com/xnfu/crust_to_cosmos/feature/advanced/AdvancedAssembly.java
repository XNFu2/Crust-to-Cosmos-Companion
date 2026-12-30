package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static com.xnfu.crust_to_cosmos.CrustToCosmosCompanion.LOGGER;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedPartBlock.FACING;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedPartBlock.PROXY;

/** Complete preflight, then mutate. Expensive blueprint walks only occur on assembly or dismantling. */
final class AdvancedAssembly {
    private AdvancedAssembly() {}

    private record Slot(BlockPos local, BlockPos offset, BlockState expected, BlockState formed) {}
    record Cell(BlockPos pos, Slot slot, BlockState original) {
        BlockPos local() { return slot.local; }
    }

    // At most three component layouts per machine, four rotations each. Compile only
    // on first use after registration. No level, world position, player or inventory.
    private static final Map<AdvancedMachine.Layout, EnumMap<Rotation, List<Slot>>> PLANS = new IdentityHashMap<>();

    private static synchronized List<Slot> plan(AdvancedMachine machine, AdvancedMachine.Layout layout, Rotation rotation) {
        var rotations = PLANS.computeIfAbsent(layout, key -> new EnumMap<>(Rotation.class));
        var cached = rotations.get(rotation);
        if (cached != null) return cached;
        var slots = new ArrayList<Slot>(machine.volume.size());
        var controller = machine.block().defaultBlockState().setValue(FACING, rotation.rotate(Direction.SOUTH))
                .setValue(PROXY, false);
        for (var local : machine.volume) {
            var offset = local.subtract(layout.masterPos()).rotate(rotation);
            // A null expected state means required air. Do not treat missing registry entries as free cells.
            var expected = layout.getBlueprint().containsKey(local) ? layout.getTemplateState(local) : null;
            BlockState formed = null;
            if (expected != null && !expected.isAir()) {
                formed = local.equals(layout.masterPos()) ? controller
                        : AdvancedSocket.formed(machine, layout, local, expected, rotation);
            }
            slots.add(new Slot(local, offset, expected, formed));
        }
        var result = List.copyOf(slots);
        rotations.put(rotation, result);
        return result;
    }

    private static final int REPLACE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static Rotation rotation(Direction front) {
        return switch (front) {
            case NORTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.CLOCKWISE_90;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            case SOUTH -> Rotation.NONE;
            default -> throw new IllegalArgumentException("Vertical machine front");
        };
    }

    static boolean message(Player player, String key, Object... args) {
        if (player != null) player.displayClientMessage(Component.translatable(
                "message.crust_to_cosmos.advanced." + key, args), true);
        return false;
    }

    private static boolean loaded(Level level, AdvancedMachine.Layout layout, BlockPos anchor, Rotation rotation) {
        // Neighbor updates at the outer wall must not pull in an adjacent, unloaded chunk.
        var a = layout.world(anchor, new BlockPos(-1, 0, -1), rotation);
        var b = layout.world(anchor, new BlockPos(layout.sizeX(), 0, layout.sizeZ()), rotation);
        for (int x = Math.min(a.getX(), b.getX()) >> 4; x <= (Math.max(a.getX(), b.getX()) >> 4); x++) {
            for (int z = Math.min(a.getZ(), b.getZ()) >> 4; z <= (Math.max(a.getZ(), b.getZ()) >> 4); z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    static boolean canChange(Level level, Player player, BlockPos pos, Direction face) {
        return player.mayBuild() && !player.isSpectator() && level.mayInteract(player, pos)
                && player.mayUseItemAt(pos, face, player.getMainHandItem());
    }

    // Partial construction and final formation must agree on orientation, clearance and permissions.
    static boolean inspect(Level level, AdvancedMachine machine, BlockPos anchor, Direction front, Player player,
                           List<Cell> cells) {
        return accessible(level, machine.layout, anchor, rotation(front), player)
                && inspectCells(level, machine, machine.layout, anchor, front, player, true, cells)
                && (AdvancedSocket.count(machine.layout, cells).valid() || message(player, "module_limit"));
    }

    private static boolean accessible(Level level, AdvancedMachine.Layout layout, BlockPos anchor,
                                      Rotation rotation, Player player) {
        if (!loaded(level, layout, anchor, rotation)
                || !level.isInWorldBounds(layout.world(anchor, BlockPos.ZERO, rotation))
                || !level.isInWorldBounds(layout.world(anchor,
                        new BlockPos(layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1), rotation))) {
            return message(player, "unloaded");
        }
        return true;
    }

    private static boolean inspectCells(Level level, AdvancedMachine machine, AdvancedMachine.Layout layout, BlockPos anchor,
                                        Direction front, Player player, boolean allowMissing, List<Cell> cells) {
        Rotation rotation = rotation(front);
        var target = new BlockPos.MutableBlockPos();
        for (var slot : plan(machine, layout, rotation)) {
            var original = level.getBlockState(target.setWithOffset(anchor, slot.offset));
            var expected = slot.expected;
            if (expected == null) {
                if (!original.isAir()) return message(player, "obstructed", target.toShortString());
                continue;
            }
            if (expected.isAir()) return message(player, "obstructed", target.toShortString());
            var pos = target.immutable();
            if (allowMissing && original.isAir()) {
                if (!level.isUnobstructed(expected, pos, CollisionContext.of(player))) {
                    return message(player, "blocked", pos.toShortString());
                }
            } else if (!AdvancedSocket.fits(layout, slot.local, original, expected)) {
                if (!original.isAir()) return message(player, "wrong", pos.toShortString(), expected.getBlock().getName());
                return message(player, "missing", expected.getBlock().getName(), pos.toShortString());
            }
            if (original.hasBlockEntity() && level.getBlockEntity(pos) != null) return message(player, "occupied", pos.toShortString());
            if (player != null && !canChange(level, player, pos, front)) {
                return message(player, "denied", pos.toShortString());
            }
            cells.add(new Cell(pos, slot, original));
        }
        return true;
    }

    static boolean form(Level level, AdvancedMachine machine, BlockPos anchor, Direction front, Player player) {
        Rotation rotation = rotation(front);
        if (!accessible(level, machine.layout, anchor, rotation, player)) return false;
        var layout = AdvancedSocket.projectionLayout(machine, level, anchor, rotation);
        List<Cell> cells = new ArrayList<>(layout.getBlueprint().size());
        if (!inspectCells(level, machine, layout, anchor, front, player, false, cells)) return false;
        var upgrades = AdvancedSocket.count(layout, cells);
        if (!upgrades.valid()) return message(player, "module_limit");

        List<AdvancedBlockEntity> placed = new ArrayList<>(cells.size());
        List<BlockSnapshot> snapshots = new ArrayList<>(cells.size());
        boolean committed = false;
        try {
            for (var cell : cells) {
                if (level.getBlockState(cell.pos) != cell.original) return message(player, "obstructed", cell.pos.toShortString());
                if (player != null) snapshots.add(BlockSnapshot.create(level.dimension(), level, cell.pos, REPLACE));
                // Only the exact template state can use its cached result. Resolve swapped bays live.
                BlockState formed = cell.original == cell.slot.expected || anchor.equals(cell.pos) ? cell.slot.formed
                        : AdvancedSocket.formed(machine, layout, cell.local(), cell.original, rotation);
                if (!level.setBlock(cell.pos, formed, REPLACE)) return message(player, "obstructed", cell.pos.toShortString());
                if (!(level.getBlockEntity(cell.pos) instanceof AdvancedBlockEntity part)) {
                    if (level.getBlockState(cell.pos) == formed) level.setBlock(cell.pos, cell.original, REPLACE);
                    return message(player, "obstructed", cell.pos.toShortString());
                }
                // No inventory access or recursive teardown while the structure is provisional.
                part.detached = true;
                placed.add(part);
                if (part.isMaster()) part.fieldChamber = layout == machine.layout;
                part.attach(cell.local());
            }
            // The place event reads the actual resulting state. A single multi-place event only
            // exposes its first position to listeners that inspect the usual getPos() property.
            for (var snapshot : snapshots) {
                if (EventHooks.onBlockPlace(player, snapshot, front)) {
                    return message(player, "denied", snapshot.getPos().toShortString());
                }
            }
            for (var part : placed) {
                if (!present(level, part)) return message(player, "obstructed", part.getBlockPos().toShortString());
            }
            committed = true;
        } finally {
            if (!committed) {
                for (int i = 0; i < placed.size(); i++) {
                    var prior = cells.get(i);
                    if (present(level, placed.get(i))) level.setBlock(prior.pos, prior.original, REPLACE);
                }
            }
        }

        for (var part : placed) {
            if (part.isMaster()) upgrades.apply(part.state());
            part.detached = false;
        }
        for (var port : layout.ports()) {
            BlockPos target = layout.world(anchor, port, rotation);
            level.invalidateCapabilities(target);
            level.updateNeighborsAt(target, level.getBlockState(target).getBlock());
        }
        message(player, "formed");
        return true;
    }

    private static boolean present(Level level, AdvancedBlockEntity part) {
        return !part.isRemoved() && level.getBlockEntity(part.getBlockPos()) == part
                && level.getBlockState(part.getBlockPos()) == part.getBlockState();
    }

    private static List<AdvancedBlockEntity> members(Level level, AdvancedBlockEntity broken) {
        var layout = broken.layout();
        var rotation = broken.rotation();
        var anchor = broken.anchor();
        List<AdvancedBlockEntity> parts = new ArrayList<>(layout.getBlueprint().size());
        // A real break can span chunk boundaries. Resolve that bounded footprint just once.
        // Always verify membership so overlapping builds and replacement blocks are left alone.
        var positions = layout == broken.machine().layout
                ? broken.machine().componentPositions : layout.getBlueprint().keySet();
        for (var local : positions) {
            var pos = layout.world(anchor, local, rotation);
            if (pos.equals(broken.getBlockPos())) {
                parts.add(broken);
            } else if (level.getBlockEntity(pos) instanceof AdvancedBlockEntity part && !part.detached
                    && part.layout() == layout && part.rotation() == rotation && local.equals(part.localPos())) {
                parts.add(part);
            }
        }
        return parts;
    }

    // Rollback is local to this level and this exact position. Save the part's
    // payload (including NeoForge persistent data and attachments) before removal.
    // No dimension, type, xyz metadata or component codec for empty component maps.
    private record RestorePart(BlockState formed, CompoundTag data) {
        static RestorePart capture(Level level, AdvancedBlockEntity part) {
            var registries = level.registryAccess();
            return new RestorePart(part.getBlockState(), part.components().isEmpty()
                    ? part.saveCustomOnly(registries) : part.saveWithoutMetadata(registries));
        }

        boolean restore(Level level, AdvancedBlockEntity part) {
            var pos = part.getBlockPos();
            if (level.getBlockState(pos) != part.original() || !level.setBlock(pos, formed, REPLACE)) return false;
            if (level.getBlockEntity(pos) instanceof AdvancedBlockEntity recreated && recreated.getType() == part.getType()) {
                recreated.loadWithComponents(data, level.registryAccess());
                recreated.setChanged();
                level.sendBlockUpdated(pos, formed, formed, REPLACE);
                return true;
            }
            return false;
        }
    }

    /** A player's dismantle request is still cancellable, unlike an already broken block. */
    static boolean dismantle(Level level, AdvancedBlockEntity master, Player player) {
        if (!master.isMaster() || master.detached || !player.getMainHandItem().isEmpty()) return false;
        var anchor = master.getBlockPos();
        if (!loaded(level, master.layout(), anchor, master.rotation()) || !present(level, master)) {
            return message(player, "unloaded");
        }
        var parts = members(level, master);
        var front = master.rotation().rotate(Direction.SOUTH);
        for (var part : parts) {
            var pos = part.getBlockPos();
            if (!canChange(level, player, pos, front)) return message(player, "protected", pos.toShortString());
        }
        for (var part : parts) {
            var pos = part.getBlockPos();
            if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, part.getBlockState(), player)).isCanceled()) {
                return message(player, "protected", pos.toShortString());
            }
        }
        // Finish all cancellable checks before disconnecting storage. Replace the master last,
        // so a failed proxy write never has to reconstruct a running job or a legacy tank.
        parts.remove(master);
        parts.add(master);
        var restored = new ArrayList<RestorePart>(parts.size());
        boolean committed = false;
        try {
            for (var part : parts) part.detached = true;
            for (var part : parts) {
                var pos = part.getBlockPos();
                if (!present(level, part)) return message(player, "obstructed", pos.toShortString());
                var snapshot = part == master ? null : RestorePart.capture(level, part);
                if (!level.setBlock(pos, part.original(), REPLACE)) return message(player, "obstructed", pos.toShortString());
                if (snapshot != null) restored.add(snapshot);
            }
            committed = true;
        } finally {
            if (!committed) {
                try {
                    for (int i = 0; i < restored.size(); i++) {
                        var part = parts.get(i);
                        try {
                            if (!restored.get(i).restore(level, part))
                                LOGGER.warn("Could not restore dismantled component at {}", part.getBlockPos());
                        } catch (RuntimeException error) {
                            LOGGER.error("Dismantle rollback failed at {}", part.getBlockPos(), error);
                        }
                    }
                } finally {
                    for (var part : parts) if (present(level, part)) part.detached = false;
                }
            }
        }
        master.machine().logic.dropExtraItems(master.state(), stack -> Block.popResource(level, anchor, stack));
        for (var part : parts) {
            var pos = part.getBlockPos();
            level.updateNeighborsAt(pos, part.machine().block());
            part.original().updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    static void dismantle(Level level, AdvancedBlockEntity broken) {
        if (broken.detached) return;
        var parts = members(level, broken);
        for (var part : parts) part.detached = true;
        for (var part : parts) {
            var pos = part.getBlockPos();
            if (part.isMaster()) {
                part.machine().logic.dropExtraItems(part.state(), stack -> Block.popResource(level, pos, stack));
            }
            // On a physical break onRemove runs after replacement. Vanilla drops handle that single part.
            if (present(level, part)) {
                level.setBlock(pos, part.original(), Block.UPDATE_ALL);
            }
        }
    }
}
