package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedAssembly.message;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedComponentBlock.*;
import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedPartBlock.FACING;

/** Shared rules for the guide, projection, survival builder, assembly and in-place exchanges. */
public final class AdvancedSocket {
    private AdvancedSocket() {}

    public static List<BlockPos> bays(AdvancedMachine.Layout layout) {
        return layout.bays;
    }

    public static boolean isBay(AdvancedMachine.Layout layout, BlockPos pos) {
        return pos.getY() == 1 && Math.abs(pos.getX() - layout.sizeX() / 2) == 1
                && (pos.getZ() == 0 || pos.getZ() == layout.sizeZ() - 1);
    }

    static Direction facing(AdvancedMachine.Layout layout, BlockPos local) {
        if (isBay(layout, local)) return local.getZ() == 0 ? Direction.NORTH : Direction.SOUTH;
        return layout.getVisualFacing(local);
    }

    static String id(BlockState state) {
        return state.getBlock() instanceof AdvancedComponentBlock b ? b.id : "";
    }

    /** Fusion sees the display controller even when a formed master occupies this position. */
    public static BlockState surfaceState(BlockGetter level, BlockPos pos, BlockState display) {
        if (display.getBlock() instanceof AdvancedControllerBlock) {
            var actual = level.getBlockState(pos);
            if (actual.getBlock() instanceof AdvancedPartBlock && actual.hasProperty(AdvancedPartBlock.PROXY))
                return actual;
        }
        return display;
    }

    /** Old proxies store their material in the template and their assembly in the proxy type. */
    public static BlockState proxyDisplay(AdvancedBlockEntity be) {
        var display = be.displayState();
        return display != null && display.getBlock() instanceof AdvancedComponentBlock
                ? display.setValue(ASSEMBLY, Assembly.of(be.machine())) : display;
    }

    private static Assembly casing(BlockState state) {
        if (state.getBlock() instanceof AdvancedComponentBlock component)
            return (component.id.equals("flux_port") || allowed(component.id)) ? state.getValue(ASSEMBLY) : null;
        if (state.getBlock() instanceof AdvancedControllerBlock) return Assembly.NONE;
        if (state.getBlock() instanceof AdvancedPartBlock part && !isSavedProxy(state))
            return Assembly.of(part.machine());
        return null;
    }

    private static boolean plainCasing(BlockState state) {
        return id(state).equals("advanced_casing") && state.getValue(DETAIL) == Detail.PLAIN;
    }

    public static boolean continuesSurface(BlockState state, BlockState other) {
        var assembly = casing(state);
        // Loose controls, ports and modules keep all four edges, even against an identical item.
        // Check both faces so a neighbouring loose casing keeps its own edge as well.
        if (assembly != null) return assembly == casing(other)
                && (assembly != Assembly.NONE || plainCasing(state) && plainCasing(other));
        return state.getBlock() instanceof AdvancedComponentBlock && other.is(state.getBlock())
                && state.getValue(DETAIL) == Detail.PLAIN && other.getValue(DETAIL) == Detail.PLAIN
                && other.getValue(ASSEMBLY) == state.getValue(ASSEMBLY);
    }

    public static boolean isSavedProxy(BlockState state) {
        return state.getBlock() instanceof AdvancedPartBlock
                && state.hasProperty(AdvancedPartBlock.PROXY) && state.getValue(AdvancedPartBlock.PROXY);
    }

    private static boolean allowed(String id) {
        return switch (id) {
            case "advanced_casing", "item_inlet", "item_outlet", "fluid_inlet", "energy_inlet",
                    "parallel_module", "speed_module", "efficiency_module" -> true;
            default -> false;
        };
    }

    public static boolean accepts(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item
                && item.getBlock() instanceof AdvancedComponentBlock block && allowed(block.id);
    }

    public static boolean fits(AdvancedMachine.Layout layout, BlockPos local, BlockState actual) {
        return fits(layout, local, actual, layout.getTemplateState(local));
    }

    static boolean fits(AdvancedMachine.Layout layout, BlockPos local, BlockState actual, BlockState expected) {
        if (expected.isAir()) return actual.isAir();
        if (actual.getBlock() instanceof AdvancedComponentBlock) {
            if (actual.getValue(ASSEMBLY) != Assembly.NONE) return false;
            if (isBay(layout, local)) return allowed(id(actual));
        }
        return actual.is(expected.getBlock());
    }

    /** The caller has checked the bounding box is loaded. Only a complete old frame
     * may use the previous plan. Partial builds always target the current layout. */
    public static AdvancedMachine.Layout projectionLayout(AdvancedMachine machine, BlockGetter level,
                                                           BlockPos anchor, Rotation rotation) {
        var old = machine.v061;
        boolean v061 = true, v060 = true;
        var cursor = new BlockPos.MutableBlockPos();
        for (var local : machine.oldChecks) {
            var actual = level.getBlockState(old.world(anchor, local, rotation, cursor));
            v061 = v061 && fits(old, local, actual);
            v060 = v060 && fits(machine.v060, local, actual);
            if (!v061 && !v060) return machine.layout;
        }
        return v061 ? old : machine.v060;
    }

    public static BlockState preview(AdvancedMachine.Layout layout, BlockPos local, Rotation rotation) {
        return decorate(layout, local, layout.getTemplateState(local), rotation);
    }

    /** Model lookup only. Projected components share a virtual assembly, never a real loose neighbour. */
    public static BlockState projected(AdvancedMachine machine, BlockState display) {
        return display.getBlock() instanceof AdvancedComponentBlock
                ? display.setValue(ASSEMBLY, Assembly.of(machine)) : display;
    }

    static BlockState decorate(AdvancedMachine.Layout layout, BlockPos local, BlockState original, Rotation rotation) {
        if (!(original.getBlock() instanceof AdvancedComponentBlock)) return original;
        Detail detail = switch (layout.getVisualRole(local)) {
            case PORT_INPUT_ITEM -> Detail.FEED;
            case PORT_OUTPUT_ITEM -> Detail.EJECT;
            case PORT_INPUT_FLUID -> Detail.FLUID;
            case PORT_ENERGY_HV -> Detail.POWER;
            case REDSTONE_SWITCH -> Detail.SWITCH;
            case COMPARATOR_GAUGE -> Detail.GAUGE;
            default -> {
                if (isBay(layout, local) && id(original).equals("advanced_casing")) yield Detail.BAY;
                // The pole faces and the opposing injector tips light the working gap.
                int x = Math.abs(local.getX() - layout.sizeX() / 2);
                int z = Math.abs(local.getZ() - layout.sizeZ() / 2);
                int y = local.getY();
                if (layout == AdvancedMachine.SEPARATOR.layout)
                    yield id(original).equals("field_winding") && (x == 3 && z == 4 || x == 1 && z == 1 || x == 4 && z == 0)
                            ? Detail.CORE : Detail.PLAIN;
                if (layout == AdvancedMachine.TOWER.layout)
                    yield id(original).equals("torch_insulator") && (x == 0 && z == 0 && y >= 5 && y <= 8
                            || x + z == 1 && (y == 4 || y == 9)) ? Detail.CORE : Detail.PLAIN;
                // 0.5.1 proxies and complete 0.6.0/1 frames retain their original lights.
                boolean shaft = x == 0 && z == 0;
                if (id(original).equals("field_winding") && (shaft
                        || x == z && x == layout.sizeX() / 2 - 1 && local.getY() == layout.sizeY() / 2))
                    yield Detail.CORE;
                if (id(original).equals("torch_insulator") && (shaft
                        || Math.min(x, z) == 0 && Math.max(x, z) == layout.sizeX() / 2))
                    yield Detail.CORE;
                yield Detail.PLAIN;
            }
        };
        return original.setValue(FACING, rotation.rotate(Direction.SOUTH)).setValue(DETAIL, detail);
    }

    static BlockState formed(AdvancedMachine machine, AdvancedMachine.Layout layout, BlockPos local,
                             BlockState original, Rotation rotation) {
        return decorate(layout, local, original, rotation).setValue(ASSEMBLY, Assembly.of(machine));
    }

    record Upgrades(int parallel, int speed, int efficiency) {
        private static final Upgrades EMPTY = new Upgrades(0, 0, 0);

        Upgrades plus(String id) {
            return switch (id) {
                case "parallel_module" -> new Upgrades(parallel + 1, speed, efficiency);
                case "speed_module" -> new Upgrades(parallel, speed + 1, efficiency);
                case "efficiency_module" -> new Upgrades(parallel, speed, efficiency + 1);
                default -> this;
            };
        }

        boolean valid() { return BatchSchedule.validUpgrades(parallel, speed, efficiency); }

        void apply(AdvancedState state) { state.setUpgrades(parallel, speed, efficiency); }
    }

    public static boolean fitsModules(List<BlockState> placed, BlockState candidate) {
        var result = Upgrades.EMPTY;
        for (var state : placed) result = result.plus(id(state));
        return result.plus(id(candidate)).valid();
    }

    static Upgrades count(AdvancedMachine.Layout layout, List<AdvancedAssembly.Cell> cells) {
        var result = Upgrades.EMPTY;
        for (var cell : cells) if (isBay(layout, cell.local())) result = result.plus(id(cell.original()));
        return result;
    }

    /** Read at most four cells and never infer a missing bay's contents from a stale client. */
    private static Upgrades afterSwap(AdvancedBlockEntity master, AdvancedBlockEntity part, BlockState replacement) {
        var level = master.getLevel();
        var layout = master.layout();
        var result = Upgrades.EMPTY;
        for (var local : bays(layout)) {
            var pos = layout.world(master.getBlockPos(), local, master.rotation());
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                    || !(level.getBlockEntity(pos) instanceof AdvancedBlockEntity other)
                    || !local.equals(other.localPos()) || other.master() != master) return null;
            result = result.plus(id(other == part ? replacement : other.original()));
        }
        return result;
    }

    static boolean swap(AdvancedBlockEntity part, Player player, InteractionHand hand) {
        var level = part.getLevel();
        if (level == null || level.isClientSide || level != player.level() || part.isLegacy()
                || !isBay(part.layout(), part.localPos()) || level.captureBlockSnapshots
                || level.restoringBlockSnapshots || hand != InteractionHand.MAIN_HAND) return false;
        var master = part.master();
        var pos = part.getBlockPos();
        var face = part.portFace();
        if (master == null || level.getBlockEntity(pos) != part) return message(player, "unloaded");
        var stack = player.getItemInHand(hand);
        if (!accepts(stack)) return false;
        var next = ((BlockItem) stack.getItem()).getBlock().defaultBlockState();
        var old = part.original();
        if (next.is(old.getBlock())) return false;
        if (!ItemStack.isSameItemSameComponents(stack, new ItemStack(next.getBlock()))) return message(player, "custom_part");

        var counts = afterSwap(master, part, next);
        if (counts == null) return message(player, "unloaded");
        if (!counts.valid()) return message(player, "module_limit");
        var before = part.getBlockState();
        if (!AdvancedAssembly.canChange(level, player, pos, face)
                || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, before, player)).isCanceled())
            return message(player, "denied", pos.toShortString());
        if (part.master() != master || level.getBlockEntity(pos) != part || level.getBlockState(pos) != before)
            return message(player, "obstructed", pos.toShortString());

        // Don't detach the whole assembly or expose the new port before protection checks commit.
        var formed = formed(part.machine(), part.layout(), part.localPos(), next, part.rotation());
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos, flags);
        boolean accepted = false;
        part.detached = true;
        try {
            if (!level.setBlock(pos, formed, flags)
                    || !(level.getBlockEntity(pos) instanceof AdvancedBlockEntity installed))
                return message(player, "obstructed", pos.toShortString());
            installed.detached = true;
            installed.attachLike(part);
            if (EventHooks.onBlockPlace(player, snapshot, face) || installed.isRemoved()
                    || level.getBlockEntity(pos) != installed || level.getBlockState(pos) != formed)
                return message(player, "denied", pos.toShortString());
            var held = player.getItemInHand(hand);
            if (!ItemStack.isSameItemSameComponents(held, new ItemStack(next.getBlock())) || held.isEmpty())
                return message(player, "denied", pos.toShortString());
            installed.detached = false;
            if (!counts.equals(afterSwap(master, installed, next))) {
                installed.detached = true;
                return message(player, "unloaded");
            }
            counts.apply(master.state());
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
                player.getInventory().placeItemBackInInventory(new ItemStack(old.getBlock()));
                player.getInventory().setChanged();
            }
            accepted = true;
            master.sync();
            message(player, "installed", next.getBlock().getName(), AdvancedState.parallelLimit(counts.parallel()),
                    counts.speed() * 15, counts.efficiency() * 10);
            return true;
        } finally {
            if (!accepted) {
                if (level.getBlockState(pos) == formed) {
                    // A synchronous placement listener may have torn down the rest of the assembly.
                    // In that case even the previous proxy no longer has a controller to attach to.
                    if (master.detached || master.isRemoved()) level.setBlock(pos, old, flags);
                    else snapshot.restore();
                }
                if (level.getBlockEntity(pos) == part) part.detached = false;
            }
            level.invalidateCapabilities(pos);
            level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
        }
    }
}
