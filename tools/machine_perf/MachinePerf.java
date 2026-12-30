package com.xnfu.crust_to_cosmos.feature.advanced;

import com.mojang.logging.LogUtils;
import com.sun.management.ThreadMXBean;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * JDK 21, isolated_gametest.gradle with -Pctc.perf=true -Pctc.advancedOnly=true.
 * Each row reports nearest-rank percentiles of batch averages per operation.
 * Current server thread only. Excludes async work, network traffic and fixture setup.
 * One complete cycle per game tick. Tick loops simulate scheduler calls, not elapsed game time.
 */
@EventBusSubscriber(modid = CrustToCosmosCompanion.MODID)
@GameTestHolder("ctc_perf")
@PrefixGameTestTemplate(false)
public final class MachinePerf {
    private static final int WARMUP = 48, SAMPLES = 81, CALLS = 512;
    private static boolean pinned;

    // GameTestServer randomly chooses the test grid AFTER the first server tick.
    // Pin just that placement in this dedicated test process, never in a player world.
    @SubscribeEvent
    public static void pinGrid(ServerTickEvent.Post event) {
        if (!pinned && event.getServer() instanceof GameTestServer server) {
            server.overworld().random.setSeed(621603L);
            pinned = true;
        }
    }

    @GameTest(template = "gametest_empty_16x18x16", batch = "ctc_perf_separator", timeoutTicks = 300)
    public static void perf_separator(GameTestHelper helper) {
        new Probe(helper, AdvancedMachine.SEPARATOR).start();
    }

    @GameTest(template = "gametest_empty_16x18x16", batch = "ctc_perf_tower", timeoutTicks = 300)
    public static void perf_tower(GameTestHelper helper) {
        new Probe(helper, AdvancedMachine.TOWER).start();
    }

    private static final class Probe {
        final GameTestHelper helper;
        final ServerLevel level;
        final AdvancedMachine machine;
        final Player player;
        final BlockPos anchor;
        final ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final List<AdvancedRecipe> recipes;
        final Metric old = new Metric("projection_v061", 4), inspect = new Metric("inspect", 1),
                form = new Metric("form", 1), dismantle = new Metric("dismantle", 1),
                idle = new Metric("idle", CALLS), match = new Metric("match", 1),
                running = new Metric("running", CALLS), wired = new Metric("wired", CALLS);

        Probe(GameTestHelper helper, AdvancedMachine machine) {
            this.helper = helper;
            this.machine = machine;
            level = helper.getLevel();
            var layout = machine.layout;
            anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos()
                    .subtract(new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2)));
            player = helper.makeMockPlayer(GameType.SURVIVAL);
            GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
            player.setPos(anchor.relative(Direction.SOUTH, 2).below().getCenter());
            // 15 misses then one hit at the last input slot. Exactly 1 FE per step.
            var list = new ArrayList<AdvancedRecipe>();
            for (int i = 0; i < 16; i++) {
                var ingredient = Ingredient.of(i == 15 ? Items.RAW_IRON : Items.RAW_GOLD);
                list.add(new AdvancedRecipe(machine, false, List.of(new SizedIngredient(ingredient, 1)),
                        Optional.empty(), List.of(new ItemStack(Items.IRON_INGOT)), 4096, 4096));
            }
            recipes = List.copyOf(list);
        }

        void start() {
            helper.assertTrue(bean.isThreadAllocatedMemorySupported(), "No ThreadMXBean allocation accounting");
            if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
            place(machine.v061, false);
            helper.runAfterDelay(1, () -> legacy(-WARMUP));
        }

        void place(AdvancedMachine.Layout layout, boolean clear) {
            layout.getBlueprint().forEach((local, id) -> level.setBlock(layout.world(anchor, local, Rotation.NONE),
                    clear ? Blocks.AIR.defaultBlockState() : layout.getTemplateState(local), Block.UPDATE_CLIENTS));
        }

        void legacy(int index) {
            old.measure(index, () -> helper.assertTrue(
                    AdvancedSocket.projectionLayout(machine, level, anchor, Rotation.NONE) == machine.v061,
                    "Wrong old layout"));
            if (index + 1 < SAMPLES) {
                helper.runAfterDelay(1, () -> legacy(index + 1));
                return;
            }
            place(machine.v061, true);
            place(machine.layout, false);
            helper.runAfterDelay(1, () -> cycle(-WARMUP));
        }

        void cycle(int index) {
            var layout = machine.layout;
            var cells = new ArrayList<AdvancedAssembly.Cell>(layout.getBlueprint().size());
            inspect.measure(index, () -> helper.assertTrue(
                    AdvancedAssembly.inspect(level, machine, anchor, Direction.SOUTH, player, cells), "Inspect failed"));
            helper.assertTrue(!cells.isEmpty() && cells.size() == layout.getBlueprint().size()
                    && cells.stream().noneMatch(c -> c.original().isAir()), "Incomplete fixture");
            form.measure(index, () -> helper.assertTrue(
                    AdvancedAssembly.form(level, machine, anchor, Direction.SOUTH, player), "Formation failed"));
            var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
            helper.assertTrue(master != null && master.isMaster() && master.hasFieldChamber(), "Wrong master");
            var state = master.state();
            Runnable step = () -> machine.logic.tickServer(level, master);
            step.run();
            int before = state.tick;
            idle.measure(index, step);
            helper.assertTrue(state.status == AdvancedState.Status.IDLE && state.job == null
                    && state.tick == before + CALLS, "Not idle");

            state.energy.load(AdvancedState.CAPACITY);
            state.inventory.setStackInSlot(AdvancedState.BANK - 1, new ItemStack(Items.RAW_IRON));
            match.measure(index, () -> AdvancedBatch.tick(state, recipes, true));
            var job = state.job;
            helper.assertTrue(job != null && job.progress == 1 && job.schedule.parallel() == 1
                    && job.reserved.getFirst().is(Items.RAW_IRON) && job.results.getFirst().is(Items.IRON_INGOT)
                    && state.inventory.getStackInSlot(AdvancedState.BANK - 1).isEmpty(), "No valid match");
            step.run(); // Return to the level recipe list before sampling.
            running.measure(index, step);
            helper.assertTrue(state.job == job && state.status == AdvancedState.Status.RUNNING
                    && job.progress == CALLS + 2 && state.energy.getEnergyStored() == AdvancedState.CAPACITY - CALLS - 2,
                    "No continuous powered work");
            // Exercise the full signal query as well as an open, unpowered service face.
            var supply = layout.world(anchor, layout.redstonePos(), Rotation.NONE).south();
            helper.assertTrue(level.getBlockState(supply).isAir(), "Blocked switch");
            level.setBlock(supply, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            state.inverted = true;
            try {
                wired.measure(index, step);
                helper.assertTrue(state.job == job && state.status == AdvancedState.Status.RUNNING
                        && job.progress == CALLS * 2 + 2 && state.energy.getEnergyStored() == AdvancedState.CAPACITY - CALLS * 2 - 2,
                        "Did not run on redstone");
            } finally {
                state.inverted = false;
                level.setBlock(supply, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }

            // Test-only reset outside timing. Dismantle empty storage without spawning drops.
            state.job = null;
            state.energy.load(0);
            step.run();
            dismantle.measure(index, () -> helper.assertTrue(
                    AdvancedAssembly.dismantle(level, master, player), "Dismantle failed"));
            for (var cell : cells) {
                helper.assertTrue(level.getBlockState(cell.pos()) == cell.original()
                        && level.getBlockEntity(cell.pos()) == null, "Incomplete restoration");
            }
            if (index + 1 < SAMPLES) {
                helper.runAfterDelay(1, () -> cycle(index + 1));
                return;
            }
            for (var metric : List.of(old, inspect, form, dismantle, idle, match, running, wired)) metric.report();
            helper.succeed();
        }

        final class Metric {
            final String name;
            final int calls;
            final long[] nanos = new long[SAMPLES], bytes = new long[SAMPLES];

            Metric(String name, int calls) {
                this.name = name;
                this.calls = calls;
            }

            void measure(int index, Runnable operation) {
                long initial = bean.getCurrentThreadAllocatedBytes();
                long begin = System.nanoTime();
                for (int i = 0; i < calls; i++) operation.run();
                long elapsed = System.nanoTime() - begin;
                long end = bean.getCurrentThreadAllocatedBytes();
                helper.assertTrue(initial >= 0 && end >= initial && elapsed > 0, "Invalid counters");
                if (index >= 0) {
                    nanos[index] = elapsed;
                    bytes[index] = end - initial;
                }
            }

            void report() {
                Arrays.sort(nanos);
                Arrays.sort(bytes);
                int m = SAMPLES / 2, p = (95 * SAMPLES + 99) / 100 - 1;
                LogUtils.getLogger().info("CTC_PERF machine={} metric={} warmup={} samples={} calls={} "
                                + "ns_p50={} ns_p95={} bytes_p50={} bytes_p95={} anchor={},{},{}",
                        machine.name(), name, WARMUP, SAMPLES, calls, (double) nanos[m] / calls,
                        (double) nanos[p] / calls, (double) bytes[m] / calls, (double) bytes[p] / calls,
                        anchor.getX(), anchor.getY(), anchor.getZ());
            }
        }
    }
}
