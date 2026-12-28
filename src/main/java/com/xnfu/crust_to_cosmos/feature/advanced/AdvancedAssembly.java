package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedPartBlock.FACING;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedPartBlock.PROXY;

/** Complete preflight, then mutate. Expensive blueprint walks only occur on assembly or dismantling. */
final class AdvancedAssembly {
    private AdvancedAssembly() {}

    record Cell(BlockPos pos, BlockPos local, BlockState original) {}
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

    private static boolean canChange(Level level, Player player, BlockPos pos, Direction face) {
        return player.mayBuild() && !player.isSpectator() && level.mayInteract(player, pos)
                && player.mayUseItemAt(pos, face, player.getMainHandItem());
    }

    // Partial construction and final formation must agree on orientation, clearance and permissions.
    static boolean inspect(Level level, AdvancedMachine machine, BlockPos anchor, Direction front, Player player,
                           boolean allowMissing, List<Cell> cells) {
        var layout = machine.layout;
        Rotation rotation = rotation(front);
        if (!loaded(level, layout, anchor, rotation)) return message(player, "unloaded");
        for (BlockPos cursor : BlockPos.betweenClosed(0, 0, 0, layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1)) {
            var pos = layout.world(anchor, cursor, rotation);
            if (!level.isInWorldBounds(pos)) return message(player, "unloaded");
            var original = level.getBlockState(pos);
            if (!layout.getBlueprint().containsKey(cursor)) {
                if (!original.isAir()) return message(player, "obstructed", pos.toShortString());
                continue;
            }
            var expected = layout.getTemplateState(cursor);
            if (allowMissing && original.isAir() && !expected.isAir()) {
                if (!level.isUnobstructed(expected, pos, CollisionContext.of(player))) {
                    return message(player, "blocked", pos.toShortString());
                }
            } else if (!original.is(expected.getBlock()) || original.isAir()) {
                if (!original.isAir()) return message(player, "wrong", pos.toShortString(), expected.getBlock().getName());
                return message(player, "missing", expected.getBlock().getName(), pos.toShortString());
            }
            if (original.hasBlockEntity()) return message(player, "occupied", pos.toShortString());
            if (player != null && !canChange(level, player, pos, front)) {
                return message(player, "denied", pos.toShortString());
            }
            cells.add(new Cell(pos, cursor.immutable(), original));
        }
        return true;
    }

    static boolean form(Level level, AdvancedMachine machine, BlockPos anchor, Direction front, Player player) {
        var layout = machine.layout;
        Rotation rotation = rotation(front);
        List<Cell> cells = new ArrayList<>(layout.getBlueprint().size());
        if (!inspect(level, machine, anchor, front, player, false, cells)) return false;

        var base = machine.block().defaultBlockState().setValue(FACING, front);
        List<AdvancedBlockEntity> placed = new ArrayList<>(cells.size());
        List<BlockSnapshot> snapshots = new ArrayList<>(cells.size());
        boolean committed = false;
        try {
            for (var cell : cells) {
                if (level.getBlockState(cell.pos) != cell.original) return message(player, "obstructed", cell.pos.toShortString());
                if (player != null) snapshots.add(BlockSnapshot.create(level.dimension(), level, cell.pos, REPLACE));
                BlockState formed = base.setValue(PROXY, !anchor.equals(cell.pos));
                if (!level.setBlock(cell.pos, formed, REPLACE)) return message(player, "obstructed", cell.pos.toShortString());
                if (!(level.getBlockEntity(cell.pos) instanceof AdvancedBlockEntity part)) {
                    if (level.getBlockState(cell.pos) == formed) level.setBlock(cell.pos, cell.original, REPLACE);
                    return message(player, "obstructed", cell.pos.toShortString());
                }
                // No inventory access or recursive teardown while the structure is provisional.
                part.detached = true;
                placed.add(part);
                part.attach(cell.local);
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

        for (var part : placed) part.detached = false;
        for (var port : layout.ports()) {
            BlockPos target = layout.world(anchor, port, rotation);
            level.invalidateCapabilities(target);
            level.updateNeighborsAt(target, machine.block());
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
        for (var local : layout.getBlueprint().keySet()) {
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
        var restored = new ArrayList<BlockSnapshot>(parts.size());
        boolean committed = false;
        try {
            for (var part : parts) part.detached = true;
            for (var part : parts) {
                var pos = part.getBlockPos();
                if (!present(level, part)) return message(player, "obstructed", pos.toShortString());
                var snapshot = BlockSnapshot.create(level.dimension(), level, pos, REPLACE);
                if (!level.setBlock(pos, part.original(), REPLACE)) return message(player, "obstructed", pos.toShortString());
                restored.add(snapshot);
            }
            committed = true;
        } finally {
            if (!committed) {
                for (int i = 0; i < restored.size(); i++) {
                    var snapshot = restored.get(i);
                    if (snapshot.getCurrentState() == parts.get(i).original()) snapshot.restore();
                }
                for (var part : parts) if (present(level, part)) part.detached = false;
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
            if (level.getBlockState(pos).is(part.machine().block()) && level.getBlockEntity(pos) == part) {
                level.setBlock(pos, part.original(), Block.UPDATE_ALL);
            }
        }
    }
}
