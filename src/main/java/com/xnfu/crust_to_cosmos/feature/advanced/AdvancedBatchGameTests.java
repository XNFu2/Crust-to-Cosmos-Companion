package com.xnfu.crust_to_cosmos.feature.advanced;

import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.mojang.serialization.JsonOps;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState.*;

/** Local fixtures only. These tests do not install recipes in the user's pack. */
@GameTestHolder(CrustToCosmosCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class AdvancedBatchGameTests {
    private AdvancedBatchGameTests() {}

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_separator_resumes_after_save_and_obstruction(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var recipe = new AdvancedRecipe(AdvancedMachine.SEPARATOR, true,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 8)),
                Optional.of(SizedFluidIngredient.of(Fluids.WATER, 1000)),
                List.of(new ItemStack(Items.IRON_NUGGET, 7), new ItemStack(Items.GOLD_NUGGET)), 101, 3);
        var ops = reg.createSerializationContext(JsonOps.INSTANCE);
        var data = AdvancedMachine.SEPARATOR.serializer().codec().codec().encodeStart(ops, recipe).getOrThrow();
        helper.assertTrue(AdvancedMachine.TOWER.serializer().codec().codec().parse(ops, data).error().isPresent(),
                "Tower accepted secondary mode");
        var list = List.of(AdvancedMachine.SEPARATOR.serializer().codec().codec().parse(ops, data).getOrThrow());
        var state = new AdvancedState(() -> {}, () -> 0L);
        for (int i = 0; i < 8; i++) state.input.insertItem(i, new ItemStack(Items.RAW_IRON, 64), false);
        state.fluid.fill(new FluidStack(Fluids.WATER, TANK_CAPACITY), IFluidHandler.FluidAction.EXECUTE);
        AdvancedBatch.tick(state, list, true);
        helper.assertTrue(state.job == null && state.tank.getFluidAmount() == TANK_CAPACITY, "Wrong mode consumed inputs");
        state.secondary = state.changed = true;
        for (int i = BANK; i < SLOTS; i++) state.inventory.setStackInSlot(i, new ItemStack(Items.STONE, 64));
        AdvancedBatch.tick(state, list, true);
        helper.assertTrue(state.status == Status.OUTPUT_FULL && state.input.getStackInSlot(0).getCount() == 64,
                "Output preflight consumed inputs");
        for (int i = 0; i < 8; i++) state.output.extractItem(i, 64, false);
        state.energy.receiveEnergy(2155, false);
        AdvancedBatch.tick(state, list, true);
        AdvancedBatch.tick(state, list, true);
        helper.assertTrue(state.status == Status.NO_ENERGY && state.job.progress == 1 && state.tank.getFluidAmount() == TANK_CAPACITY - 64_000
                && state.job.schedule.parallel() == 64, "Unexpected reservation or brownout");
        var saved = new CompoundTag();
        state.writeSaveNBT(saved, reg);
        var restored = new AdvancedState(() -> {}, () -> 1L);
        restored.readSaveNBT(saved, reg);
        restored.energy.receiveEnergy(4309, false);
        AdvancedBatch.tick(restored, List.of(), false);
        helper.assertTrue(restored.secondary && restored.job.progress == 1 && restored.energy.getEnergyStored() == 4309,
                "Redstone pause lost progress or energy");
        restored.inventory.setStackInSlot(BANK, new ItemStack(Items.STONE, 64));
        for (int i = 0; i < 5; i++) AdvancedBatch.tick(restored, List.of(), true);
        helper.assertTrue(restored.job != null && restored.status == Status.OUTPUT_FULL
                && restored.energy.getEnergyStored() == 0, "Missing pending batch or wrong FE total");
        restored.output.extractItem(0, 64, false);
        AdvancedBatch.tick(restored, List.of(), true);
        helper.assertTrue(restored.job == null && restored.output.getStackInSlot(7).is(Items.GOLD_NUGGET),
                "Lost secondary product");
        for (int i = 0; i < 8; i++) helper.assertTrue(restored.output.getStackInSlot(i).getCount() == 64,
                "Wrong output quantity at " + i);
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_tower_caps_parallel_and_refunds_once(GameTestHelper helper) {
        long[] clock = {0};
        var state = new AdvancedState(() -> {}, () -> clock[0]);
        var recipe = new AdvancedRecipe(AdvancedMachine.TOWER, false,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 1)),
                Optional.empty(), List.of(new ItemStack(Items.IRON_INGOT)), POWER_LIMIT, 4);
        state.input.insertItem(0, new ItemStack(Items.RAW_IRON, 64), false);
        state.energy.receiveEnergy(POWER_LIMIT, false);
        helper.assertTrue(state.energy.receiveEnergy(1, false) == 0, "Exceeded per-tick port limit");
        AdvancedBatch.tick(state, List.of(recipe), true);
        helper.assertTrue(state.job.schedule.parallel() == 4 && state.job.progress == 1, "Power clamp failed");
        helper.assertTrue(state.energy.receiveEnergy(1, false) == 0, "Master tick reset the port early");
        ++clock[0];
        helper.assertTrue(state.energy.receiveEnergy(POWER_LIMIT, true) == POWER_LIMIT
                        && state.energy.receiveEnergy(POWER_LIMIT, false) == POWER_LIMIT,
                "Failure to reset power on a new game tick or simulation changed the allowance");
        var drops = new java.util.ArrayList<ItemStack>();
        var logic = new AdvancedLogic();
        logic.dropExtraItems(state, drops::add);
        logic.dropExtraItems(state, drops::add);
        helper.assertTrue(drops.stream().allMatch(s -> s.is(Items.RAW_IRON))
                && drops.stream().mapToInt(ItemStack::getCount).sum() == 64, "Incorrect dismantle refund");
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16", timeoutTicks = 100)
    public static void form_electromagnetic_separator_all_rotations(GameTestHelper helper) {
        verifyAssembly(helper, AdvancedMachine.SEPARATOR);
    }

    @GameTest(template = "gametest_empty_16x18x16", timeoutTicks = 100)
    public static void form_plasma_refining_tower_all_rotations(GameTestHelper helper) {
        verifyAssembly(helper, AdvancedMachine.TOWER);
    }

    private static void verifyAssembly(GameTestHelper helper, AdvancedMachine machine) {
        var layout = machine.layout;
        var level = helper.getLevel();
        var formed = machine.block().defaultBlockState();
        helper.assertTrue(formed.is(Tags.Blocks.RELOCATION_NOT_SUPPORTED)
                && formed.is(TagKey.create(Registries.BLOCK, ResourceLocation.parse("carryon:block_blacklist")))
                && formed.is(TagKey.create(Registries.BLOCK, ResourceLocation.parse("adv_rocketry:rocket_blacklist"))),
                "An assembled part is missing relocation protection");
        helper.assertFalse(layout.getTemplateState(layout.masterPos()).is(Tags.Blocks.RELOCATION_NOT_SUPPORTED),
                "Relocation guard should apply to assembled parts only");
        var center = helper.absolutePos(new BlockPos(8, 1, 8));
        var base = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        for (var rot : Rotation.values()) {
            var anchor = center.offset(layout.masterPos().subtract(base).rotate(rot));
            var front = rot.rotate(Direction.SOUTH);
            layout.getBlueprint().forEach((local, id) ->
                    level.setBlock(layout.world(anchor, local, rot), layout.getTemplateState(local), Block.UPDATE_CLIENTS));
            var power = layout.world(anchor, layout.power, rot);
            level.setBlock(power, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            helper.assertFalse(AdvancedAssembly.form(level, machine, anchor, front, null), "Accepted wrong power port");
            helper.assertTrue(level.getBlockState(anchor).is(layout.getTemplateState(layout.masterPos()).getBlock()),
                    "Preflight changed controller");
            level.setBlock(power, layout.getTemplateState(layout.power), Block.UPDATE_CLIENTS);
            helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, front, null), "Assembly failed " + rot);
            var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
            helper.assertTrue(master != null && master.isMaster() && master.rotation() == rot, "Missing controller " + rot);
            for (var local : layout.getBlueprint().keySet()) {
                var pos = layout.world(anchor, local, rot);
                var part = (AdvancedBlockEntity) level.getBlockEntity(pos);
                helper.assertTrue(part != null && part.master() == master && part.localPos().equals(local),
                        "Wrong attachment " + local);
                var ticker = part.getBlockState().getTicker(level, part.getType());
                helper.assertTrue((ticker != null) == part.isMaster(), "Wrong ticker assignment " + pos);
            }
            var state = master.state();
            helper.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, anchor, front) == null,
                    "Recovery outlet exposed on a current controller");
            for (Direction side : Direction.values()) {
                var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, power, side);
                var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, layout.world(anchor, layout.fluid, rot), side);
                var inlet = level.getCapability(Capabilities.ItemHandler.BLOCK, layout.world(anchor, layout.input, rot), side);
                var outlet = level.getCapability(Capabilities.ItemHandler.BLOCK, layout.world(anchor, layout.output, rot), side);
                helper.assertTrue((energy != null) == (side == Direction.UP)
                        && (energy == null || energy.receiveEnergy(42, true) == 42), "Power side " + side);
                helper.assertTrue((fluid != null) == (side == rot.rotate(Direction.WEST))
                        && (fluid == null || fluid.fill(new FluidStack(Fluids.WATER, 250),
                        IFluidHandler.FluidAction.SIMULATE) == 250), "Tank side " + side);
                var sample = new ItemStack(Items.GOLD_INGOT);
                helper.assertTrue((inlet != null) == (side == rot.rotate(Direction.WEST))
                        && (inlet == null || inlet.insertItem(0, sample, true).isEmpty()), "Inlet side " + side);
                helper.assertTrue((outlet != null) == (side == rot.rotate(Direction.EAST))
                        && (outlet == null || !outlet.insertItem(0, sample, true).isEmpty()), "Outlet side " + side);
            }
            state.inverted = true;
            state.inventory.setStackInSlot(BANK, new ItemStack(Items.GOLD_INGOT, 2));
            var oldOutput = level.getCapability(Capabilities.ItemHandler.BLOCK,
                    layout.world(anchor, layout.output, rot), rot.rotate(Direction.EAST));
            state.energy.receiveEnergy(12345, false);
            var saved = master.saveWithFullMetadata(level.registryAccess());
            var restored = BlockEntity.loadStatic(anchor, master.getBlockState(), saved, level.registryAccess());
            helper.assertTrue(restored instanceof AdvancedBlockEntity reloaded && !reloaded.isLegacy()
                    && reloaded.state().inverted && reloaded.state().energy.getEnergyStored() == 12345,
                    "Lost saved assembly");
            level.removeBlockEntity(anchor);
            master = (AdvancedBlockEntity) restored;
            level.setBlockEntity(master);
            var live = master.state();
            helper.assertTrue(oldOutput.extractItem(0, 2, false).isEmpty()
                    && state.energy.receiveEnergy(1, false) == 0
                    && state.fluid.fill(new FluidStack(Fluids.WATER, 250), IFluidHandler.FluidAction.EXECUTE) == 0
                    && live.output.extractItem(0, 1, false).getCount() == 1
                    && live.output.getStackInSlot(0).getCount() == 1, "Stale ports remained active after reload");
            master.tick();
            helper.assertTrue(live.status == Status.REDSTONE_DISABLED, "Redstone inversion not honored");

            boolean breakPort = rot == Rotation.CLOCKWISE_90;
            if (breakPort) level.setBlock(power, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            else AdvancedAssembly.dismantle(level, master);
            helper.assertTrue(live.output.extractItem(0, 1, false).isEmpty()
                    && live.input.insertItem(0, new ItemStack(Items.GOLD_INGOT), false).getCount() == 1
                    && live.energy.receiveEnergy(1, false) == 0, "Stale access after teardown");
            for (var local : layout.getBlueprint().keySet()) {
                var pos = layout.world(anchor, local, rot);
                var expected = breakPort && pos.equals(power) ? Blocks.GOLD_BLOCK : layout.getTemplateState(local).getBlock();
                helper.assertTrue(level.getBlockState(pos).is(expected), "Bad restoration " + pos + " " + rot);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_legacy_tank_only_drains_saved_contents(GameTestHelper helper) {
        var level = helper.getLevel();
        var reg = level.registryAccess();
        var anchor = helper.absolutePos(new BlockPos(8, 2, 8));
        var execute = IFluidHandler.FluidAction.EXECUTE;
        var simulate = IFluidHandler.FluidAction.SIMULATE;
        for (var machine : AdvancedMachine.values()) {
            var oldState = machine.block().defaultBlockState().setValue(AdvancedPartBlock.FACING, Direction.NORTH);
            level.setBlock(anchor, oldState, Block.UPDATE_CLIENTS);
            var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
            // Recreate the root-level 0.2.0 tank without a new-format marker.
            var saved = new CompoundTag();
            var tank = new CompoundTag();
            tank.put("Fluid", new FluidStack(Fluids.WATER, 1375).save(reg));
            saved.put("tank", tank);
            master.loadCustomOnly(saved, reg);
            var outlet = level.getCapability(Capabilities.FluidHandler.BLOCK, anchor, Direction.SOUTH);
            var water = new FluidStack(Fluids.WATER, 1000);
            helper.assertTrue(outlet != null && !outlet.isFluidValid(0, water)
                    && outlet.fill(water, execute) == 0 && outlet.fill(water, simulate) == 0,
                    "Old controller accepted a refill");
            outlet.getFluidInTank(0).setAmount(5000);
            helper.assertTrue(outlet.drain(new FluidStack(Fluids.LAVA, 1000), execute).isEmpty()
                    && outlet.drain(4000, simulate).getAmount() == 1375 && master.state().tank.getFluidAmount() == 1375,
                    "Simulation or an exposed stack changed the stored amount");
            var bucket = new ItemStack(Items.BUCKET);
            var first = FluidUtil.tryFillContainer(bucket, outlet, 1000, null, true);
            helper.assertTrue(first.isSuccess() && first.getResult().is(Items.WATER_BUCKET)
                    && !FluidUtil.tryFillContainer(bucket, outlet, 1000, null, true).isSuccess()
                    && master.state().tank.getFluidAmount() == 375, "Partial bucket was consumed or duplicated");

            var data = master.saveWithFullMetadata(reg);
            level.removeBlockEntity(anchor);
            var restored = (AdvancedBlockEntity) BlockEntity.loadStatic(anchor, oldState, data, reg);
            level.setBlockEntity(restored);
            var pipe = level.getCapability(Capabilities.FluidHandler.BLOCK, anchor, Direction.WEST);
            helper.assertTrue(restored.isLegacy() && pipe != null && outlet.drain(375, execute).isEmpty(),
                    "Stale connection could drain a second copy after reload");
            helper.assertTrue(pipe.drain(new FluidStack(Fluids.WATER, 125), execute).getAmount() == 125
                    && pipe.drain(1000, execute).getAmount() == 250 && pipe.drain(1, execute).isEmpty()
                    && pipe.fill(water, execute) == 0 && restored.state().tank.isEmpty(),
                    "Sub-bucket recovery lost or created fluid");
            // A second old save is broken without draining. No remainder may escape through the cached handler.
            restored.loadCustomOnly(saved, reg);
            helper.assertTrue(pipe.drain(1000, simulate).getAmount() == 1000, "Unemptied old save unavailable");
            level.removeBlock(anchor, false);
            helper.assertTrue(pipe.drain(1000, execute).isEmpty(), "Outlet remained attached after dismantling");
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_legacy_parts_restore_original_offsets(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var anchor = helper.absolutePos(new BlockPos(8, 2, 8));
        for (var machine : AdvancedMachine.values()) {
            var layout = machine.legacy;
            var oldState = machine.block().defaultBlockState().setValue(AdvancedPartBlock.FACING, Direction.EAST);
            var master = new AdvancedBlockEntity(machine, true, anchor, oldState);
            var saved = new CompoundTag();
            saved.putInt("energy", 654321);
            master.loadCustomOnly(saved, reg);
            helper.assertTrue(master.isLegacy() && master.localPos().equals(layout.masterPos())
                    && master.state().energy.getEnergyStored() == 654321, "Legacy controller was reset");
            var part = new AdvancedBlockEntity(machine, false,
                    layout.world(anchor, layout.input, Rotation.CLOCKWISE_90), oldState.setValue(AdvancedPartBlock.PROXY, true));
            var proxySave = new CompoundTag();
            proxySave.put("posInMB", NbtUtils.writeBlockPos(layout.input));
            part.loadCustomOnly(proxySave, reg);
            helper.assertTrue(part.isLegacy() && part.anchor().equals(anchor)
                    && part.layout() == master.layout(), "Legacy proxy offset changed");
        }
        helper.succeed();
    }
}
