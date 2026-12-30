package com.xnfu.crust_to_cosmos.feature.advanced;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@GameTestHolder(CrustToCosmosCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class AdvancedUpgradeGameTests {
    private AdvancedUpgradeGameTests() {}

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_full_feed_and_tank_survive_a_reload(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var inputs = List.of(Items.RAW_IRON, Items.RAW_COPPER, Items.RAW_GOLD, Items.COAL);
        var recipe = new AdvancedRecipe(AdvancedMachine.SEPARATOR, false,
                inputs.stream().map(item -> new SizedIngredient(Ingredient.of(item), 4)).toList(),
                Optional.of(SizedFluidIngredient.of(Fluids.WATER, 1000)),
                List.of(new ItemStack(Items.IRON_INGOT, 8), new ItemStack(Items.GOLD_INGOT, 4)), 101, 20);
        var state = new AdvancedState(() -> {}, () -> 0L);
        state.setUpgrades(2, 1, 1);
        for (int i = 0; i < 24; i++) {
            var item = new ItemStack(inputs.get(i % 4), 64);
            helper.assertTrue(state.input.insertItem(i, item, false).isEmpty(), "Rejected stack " + i);
        }
        state.fluid.fill(new FluidStack(Fluids.WATER, 96_000), IFluidHandler.FluidAction.EXECUTE);
        state.energy.receiveEnergy(96 * 91, false);
        AdvancedBatch.tick(state, List.of(recipe), true);
        helper.assertTrue(state.job != null && state.job.schedule.equals(new BatchSchedule(96, 17, 96 * 91))
                && state.job.reserved.size() == 24 && state.tank.isEmpty(), "Full batch was truncated");
        var save = new CompoundTag();
        state.writeSaveNBT(save, registry);
        var live = new AdvancedState(() -> {}, () -> 1L);
        live.readSaveNBT(save, registry);
        for (int i = 1; i < 17; i++) AdvancedBatch.tick(live, List.of(recipe), true);
        helper.assertTrue(live.job == null && live.tank.isEmpty() && live.energy.getEnergyStored() == 0,
                "Full order did not finish on its original bill");
        for (int i = 0; i < 24; i++) {
            var stack = live.output.getStackInSlot(i);
            helper.assertTrue(live.input.getStackInSlot(i).isEmpty() && (i >= 18 ? stack.isEmpty()
                    : stack.is(i < 12 ? Items.IRON_INGOT : Items.GOLD_INGOT) && stack.getCount() == 64),
                    "Full order lost or duplicated stock at " + i);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_power_limited_upgrade_combinations(GameTestHelper helper) {
        // A local 12,000 FE/t fixture with the refining billet's power profile.
        var recipe = new AdvancedRecipe(AdvancedMachine.TOWER, false,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 1)), Optional.empty(),
                List.of(new ItemStack(Items.IRON_INGOT)), 1_920_000, 160);
        var recipes = List.of(recipe);
        int[] caps = {96, 82, 61};
        for (int speed = 0; speed <= 2; speed++) {
            long[] clock = {0L};
            var state = new AdvancedState(() -> {}, () -> clock[0]);
            state.setUpgrades(2, speed, 2 - speed);
            state.input.insertItem(0, new ItemStack(Items.RAW_IRON, 64), false);
            state.input.insertItem(1, new ItemStack(Items.RAW_IRON, 32), false);
            int count = caps[speed], duration = 160 - speed * 24;
            long total = count * (1_536_000L + 192_000L * speed);
            var bill = new BatchSchedule(count, duration, total);
            for (int i = 0; i < duration; i++, clock[0]++) {
                int power = bill.charge(i);
                helper.assertTrue(state.energy.receiveEnergy(power, false) == power, "Exceeded input power");
                AdvancedBatch.tick(state, recipes, true);
                if (i == 0) helper.assertTrue(state.job != null && state.job.schedule.equals(bill),
                        "Unexpected power-limited batch for speed " + speed);
            }
            helper.assertTrue(state.job == null && state.energy.getEnergyStored() == 0
                    && state.output.getStackInSlot(0).getCount() + state.output.getStackInSlot(1).getCount() == count
                    && state.input.getStackInSlot(0).getCount() + state.input.getStackInSlot(1).getCount() == 96 - count,
                    "Power-limited charge or stock mismatch");
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_migrates_both_banks_once(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var old = new ItemStackHandler(32);
        for (int i = 0; i < 32; i++)
            old.setStackInSlot(i, new ItemStack(i < 16 ? Items.RAW_IRON : Items.IRON_INGOT, i + 1));
        var tag = new CompoundTag();
        tag.put("inventory", old.serializeNBT(reg));
        for (int pass = 0; pass < 2; pass++) {
            var state = new AdvancedState(() -> {}, () -> 0L);
            state.readSaveNBT(tag, reg);
            helper.assertTrue(state.inventory.getSlots() == 48 && state.input.getSlots() == 24
                    && state.output.getSlots() == 24, "Wrong bank size");
            for (int i = 0; i < 16; i++) {
                helper.assertTrue(ItemStack.matches(old.getStackInSlot(i), state.input.getStackInSlot(i))
                        && ItemStack.matches(old.getStackInSlot(i + 16), state.output.getStackInSlot(i)),
                        "Moved inventory twice or lost slot " + i);
            }
            for (int i = 16; i < 24; i++)
                helper.assertTrue(state.input.getStackInSlot(i).isEmpty() && state.output.getStackInSlot(i).isEmpty(),
                        "Duplicated legacy stock in slot " + i);
            tag = new CompoundTag();
            state.writeSaveNBT(tag, reg);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_upgrades_apply_to_next_bill_only(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var recipes = List.of(new AdvancedRecipe(AdvancedMachine.TOWER, false,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 1)), Optional.empty(),
                List.of(new ItemStack(Items.IRON_INGOT)), 100, 20));
        for (int n = 0; n <= 2; n++) {
            int count = 64 + 16 * n;
            var state = new AdvancedState(() -> {}, () -> 0L);
            state.setUpgrades(n, 0, 0);
            state.energy.receiveEnergy(50_000, false);
            for (int i = 20; i < 24; i++)
                state.input.insertItem(i, new ItemStack(Items.RAW_IRON, 64), false);
            AdvancedBatch.tick(state, recipes, true);
            var bill = new BatchSchedule(count, 20, 100L * count);
            helper.assertTrue(state.job != null && bill.equals(state.job.schedule), "Wrong parallel cap " + n);
            state.setUpgrades(0, n, n);
            var tag = new CompoundTag();
            state.writeSaveNBT(tag, reg);
            var live = new AdvancedState(() -> {}, () -> 1L);
            live.readSaveNBT(tag, reg);
            helper.assertTrue(live.job != null && live.job.progress == 1 && bill.equals(live.job.schedule),
                    "Reload repriced active batch");
            for (int i = 1; i < 20; i++) AdvancedBatch.tick(live, recipes, true);
            helper.assertTrue(live.job == null && live.energy.getEnergyStored() == 50_000 - bill.energy()
                    && live.output.getStackInSlot(0).getCount() + live.output.getStackInSlot(1).getCount() == count,
                    "Wrong active bill or output");
            AdvancedBatch.tick(live, recipes, true);
            helper.assertTrue(live.job != null && live.job.schedule.equals(
                    new BatchSchedule(64, 20 - 3 * n, 64L * (100 - 10 * n))), "Wrong next bill " + n);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_separator_socket_changes(GameTestHelper helper) {
        sockets(helper, AdvancedMachine.SEPARATOR, Rotation.CLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_tower_socket_changes(GameTestHelper helper) {
        sockets(helper, AdvancedMachine.TOWER, Rotation.COUNTERCLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_v060_separator_round_trip(GameTestHelper helper) {
        v060(helper, AdvancedMachine.SEPARATOR, 16);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_v060_tower_round_trip(GameTestHelper helper) {
        v060(helper, AdvancedMachine.TOWER, 48);
    }

    private static void v060(GameTestHelper helper, AdvancedMachine machine, int changes) {
        var level = helper.getLevel();
        var old = machine.v060;
        var layout = machine.v061;
        var locals = old.getBlueprint().keySet();
        helper.assertTrue(old.sizeX() == layout.sizeX() && old.sizeY() == layout.sizeY()
                        && old.sizeZ() == layout.sizeZ() && locals.equals(layout.getBlueprint().keySet())
                        && old.ports().equals(layout.ports()) && old.masterPos().equals(layout.masterPos()),
                "0.6.0 footprint or ports changed");
        helper.assertTrue(old.getBlueprint().values().stream().sorted().toList()
                        .equals(layout.getBlueprint().values().stream().sorted().toList()),
                "0.6.0 material counts changed");
        var rotation = Rotation.COUNTERCLOCKWISE_90;
        var front = rotation.rotate(Direction.SOUTH);
        var center = new BlockPos(old.sizeX() / 2, 0, old.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(old.masterPos().subtract(center).rotate(rotation));
        var changed = new ArrayList<BlockPos>();
        for (var local : locals) {
            helper.assertTrue(old.getVisualRole(local) == layout.getVisualRole(local)
                            && old.getVisualFacing(local) == layout.getVisualFacing(local),
                    "0.6.0 role or facing changed at " + local);
            var original = old.getTemplateState(local);
            var current = layout.getTemplateState(local);
            if (!original.is(current.getBlock())) {
                changed.add(local);
                helper.assertTrue(!old.ports().contains(local) && !local.equals(old.masterPos())
                                && !local.equals(old.redstonePos()) && !local.equals(old.comparatorPos()),
                        "0.6.0 functional material changed at " + local);
            }
            var world = old.world(anchor, local, rotation);
            helper.assertTrue(AdvancedSocket.preview(old, local, rotation).getLightEmission(level, world)
                            == AdvancedSocket.preview(layout, local, rotation).getLightEmission(level, world),
                    "0.6.0 lighting changed at " + local);
            level.setBlock(world, original, Block.UPDATE_CLIENTS);
        }
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == old,
                "Complete 0.6.0 frame marked wrong in preview");
        helper.assertTrue(changed.size() == changes, "Unexpected material moves " + changed.size());
        var first = changed.getFirst();
        var pos = old.world(anchor, first, rotation);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == machine.layout,
                "Incomplete frame diverted the preview to 0.6.0");
        helper.assertTrue(!AdvancedAssembly.form(level, machine, anchor, front, null), "Accepted missing component");
        // Move one of each exchanged material so even a mixed build has the correct totals.
        var moved = new HashSet<Block>();
        for (var local : changed) {
            if (moved.add(old.getTemplateState(local).getBlock())) {
                level.setBlock(old.world(anchor, local, rotation), layout.getTemplateState(local), Block.UPDATE_CLIENTS);
            }
        }
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == machine.layout,
                "Mixed frame diverted the preview to 0.6.0");
        helper.assertTrue(!AdvancedAssembly.form(level, machine, anchor, front, null), "Accepted mixed layouts");
        for (var local : changed) {
            level.setBlock(old.world(anchor, local, rotation), old.getTemplateState(local), Block.UPDATE_CLIENTS);
        }
        componentRoundTrip(helper, machine, old, rotation);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_v061_separator_round_trip(GameTestHelper helper) {
        componentRoundTrip(helper, AdvancedMachine.SEPARATOR, AdvancedMachine.SEPARATOR.v061, Rotation.CLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_v061_tower_round_trip(GameTestHelper helper) {
        componentRoundTrip(helper, AdvancedMachine.TOWER, AdvancedMachine.TOWER.v061, Rotation.CLOCKWISE_90);
    }

    private static void componentRoundTrip(GameTestHelper helper, AdvancedMachine machine,
                                           AdvancedMachine.Layout old, Rotation rotation) {
        var level = helper.getLevel();
        var layout = machine.layout;
        var locals = old.getBlueprint().keySet();
        var current = layout.getBlueprint().keySet();
        helper.assertTrue(old.sizeX() == layout.sizeX() && old.sizeY() == layout.sizeY()
                        && old.sizeZ() == layout.sizeZ() && old.masterPos().equals(layout.masterPos())
                        && old.ports().equals(layout.ports()) && old.redstonePos().equals(layout.redstonePos())
                        && old.comparatorPos().equals(layout.comparatorPos()),
                "Component assembly bounds or functional positions changed");
        helper.assertTrue(old.getBlueprint().values().stream().sorted().toList()
                        .equals(layout.getBlueprint().values().stream().sorted().toList()),
                "Component bill changed");
        var fixed = new ArrayList<>(old.ports());
        fixed.addAll(List.of(old.masterPos(), old.redstonePos(), old.comparatorPos()));
        for (var local : fixed) {
            helper.assertTrue(old.getTemplateState(local) == layout.getTemplateState(local)
                            && old.getVisualRole(local) == layout.getVisualRole(local)
                            && old.getVisualFacing(local) == layout.getVisualFacing(local),
                    "Functional cell changed at " + local);
        }
        var front = rotation.rotate(Direction.SOUTH);
        var center = new BlockPos(old.sizeX() / 2, 0, old.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(old.masterPos().subtract(center).rotate(rotation));
        for (var local : locals) {
            level.setBlock(old.world(anchor, local, rotation), old.getTemplateState(local), Block.UPDATE_CLIENTS);
        }
        var removed = locals.stream().filter(p -> !current.contains(p)).findFirst().orElseThrow();
        var added = current.stream().filter(p -> !locals.contains(p)).findFirst().orElseThrow();
        var from = old.world(anchor, removed, rotation);
        var to = layout.world(anchor, added, rotation);
        var material = level.getBlockState(from);
        level.setBlock(from, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == layout
                        && !AdvancedAssembly.form(level, machine, anchor, front, null), "Accepted missing old cell");
        level.setBlock(to, material, Block.UPDATE_CLIENTS);
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == layout
                        && !AdvancedAssembly.form(level, machine, anchor, front, null), "Accepted mixed footprint");
        level.setBlock(from, material, Block.UPDATE_CLIENTS);
        helper.assertTrue(!AdvancedAssembly.form(level, machine, anchor, front, null), "Ignored required old air");
        level.setBlock(to, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(AdvancedSocket.projectionLayout(machine, level, anchor, rotation) == old,
                "Complete component frame marked wrong in preview");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        helper.assertTrue(!AdvancedAssembly.inspect(level, machine, anchor, front, player, new ArrayList<>()),
                "Builder accepted obsolete layout");
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, front, null), "Rejected complete component frame");
        helper.assertFalse(((AdvancedBlockEntity) level.getBlockEntity(anchor)).hasFieldChamber(),
                "Old frame enabled the new chamber effect");
        // Reload the pre-0.6.2 save format. Components carry their material in the block state.
        var reg = level.registryAccess();
        for (var local : locals) {
            var pos = old.world(anchor, local, rotation);
            var tag = new CompoundTag();
            tag.putBoolean("ctcAssembly", true);
            tag.putBoolean("blockAssembly", true);
            if (!pos.equals(anchor)) tag.put("posInMB", NbtUtils.writeBlockPos(local));
            level.getBlockEntity(pos).loadCustomOnly(tag, reg);
        }
        // A proxy of the same type and rotation but a different anchor occupies a new-only cell.
        level.setBlock(to, AdvancedSocket.formed(machine, layout, added, layout.getTemplateState(added), rotation),
                Block.UPDATE_CLIENTS);
        var foreign = (AdvancedBlockEntity) level.getBlockEntity(to);
        foreign.attach(removed);
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        helper.assertTrue(master.layout() == layout && AdvancedAssembly.dismantle(level, master, player),
                "Could not dismantle component frame");
        for (var local : locals) {
            var world = old.world(anchor, local, rotation);
            helper.assertTrue(level.getBlockState(world).is(old.getTemplateState(local).getBlock())
                            && level.getBlockEntity(world) == null,
                    "Old material not restored at " + local);
        }
        helper.assertTrue(level.getBlockEntity(to) == foreign && !foreign.detached,
                "Dismantled an unrelated component in the new footprint");
        foreign.detached = true;
        level.setBlock(to, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_previous_separator_round_trip(GameTestHelper helper) {
        previous(helper, AdvancedMachine.SEPARATOR);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_previous_tower_round_trip(GameTestHelper helper) {
        previous(helper, AdvancedMachine.TOWER);
    }

    private static void previous(GameTestHelper helper, AdvancedMachine machine) {
        var level = helper.getLevel();
        var reg = level.registryAccess();
        var layout = machine.previous;
        var center = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        var rotation = Rotation.CLOCKWISE_90;
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(center).rotate(rotation));
        var old = machine.block().defaultBlockState().setValue(AdvancedPartBlock.FACING, Direction.WEST);
        var inventory = new ItemStackHandler(32);
        inventory.setStackInSlot(15, new ItemStack(Items.RAW_IRON, 13));
        inventory.setStackInSlot(31, new ItemStack(Items.GOLD_INGOT, 7));
        for (var local : layout.getBlueprint().keySet()) {
            var pos = layout.world(anchor, local, rotation);
            boolean proxy = !pos.equals(anchor);
            level.setBlock(pos, old.setValue(AdvancedPartBlock.PROXY, proxy), Block.UPDATE_CLIENTS);
            var tag = new CompoundTag();
            tag.putBoolean("ctcAssembly", true);
            if (proxy) tag.put("posInMB", NbtUtils.writeBlockPos(local));
            else tag.put("inventory", inventory.serializeNBT(reg));
            level.getBlockEntity(pos).loadCustomOnly(tag, reg);
        }
        var bay = AdvancedSocket.bays(layout).getFirst();
        var socket = layout.world(anchor, bay, rotation);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        player.setPos(socket.west(2).below().getCenter());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block("speed_module")));
        helper.assertTrue(AdvancedSocket.swap((AdvancedBlockEntity) level.getBlockEntity(socket), player,
                        InteractionHand.MAIN_HAND) && player.getInventory().countItem(block("advanced_casing").asItem()) == 1
                        && player.getInventory().countItem(block("speed_module").asItem()) == 0,
                "Previous proxy did not refund the original casing");
        // A mixed assembly must retain the previous layout on both old proxies and the new component.
        for (var local : layout.getBlueprint().keySet()) {
            var pos = layout.world(anchor, local, rotation);
            var saved = level.getBlockEntity(pos).saveWithFullMetadata(reg);
            helper.assertTrue(saved.getBoolean("ctcAssembly") && !saved.getBoolean("blockAssembly"),
                    "Previous layout marker lost at " + local);
            var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, reg);
            helper.assertTrue(restored instanceof AdvancedBlockEntity, "Failed loading previous part " + local);
            level.removeBlockEntity(pos);
            level.setBlockEntity(restored);
        }
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        for (var local : layout.getBlueprint().keySet()) {
            var part = (AdvancedBlockEntity) level.getBlockEntity(layout.world(anchor, local, rotation));
            var expected = local.equals(bay) ? block("speed_module") : layout.getTemplateState(local).getBlock();
            helper.assertTrue(part.layout() == layout && part.master() == master && part.localPos().equals(local)
                    && part.displayState().is(expected), "Wrong previous model or owner " + local);
        }
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK,
                layout.world(anchor, layout.input, rotation), rotation.rotate(Direction.WEST));
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK,
                layout.world(anchor, layout.output, rotation), rotation.rotate(Direction.EAST));
        helper.assertTrue(master.state().speedUpgrades == 1 && input != null && output != null
                && ItemStack.matches(input.getStackInSlot(15), inventory.getStackInSlot(15))
                && ItemStack.matches(output.getStackInSlot(15), inventory.getStackInSlot(31))
                && level.getCapability(Capabilities.EnergyStorage.BLOCK,
                        layout.world(anchor, layout.power, rotation), Direction.UP) != null
                && level.getCapability(Capabilities.FluidHandler.BLOCK,
                        layout.world(anchor, layout.fluid, rotation), rotation.rotate(Direction.WEST)) != null,
                "Previous fixed ports, inventory or upgrade lost");
        AdvancedAssembly.dismantle(level, master);
        for (var local : layout.getBlueprint().keySet()) {
            var pos = layout.world(anchor, local, rotation);
            var expected = local.equals(bay) ? block("speed_module") : layout.getTemplateState(local).getBlock();
            helper.assertTrue(level.getBlockState(pos).is(expected) && level.getBlockEntity(pos) == null,
                    "Previous part lost or still attached " + local);
        }
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(anchor).inflate(1));
        helper.assertTrue(drops.stream().filter(e -> e.getItem().is(Items.RAW_IRON))
                        .mapToInt(e -> e.getItem().getCount()).sum() == 13
                && drops.stream().filter(e -> e.getItem().is(Items.GOLD_INGOT))
                        .mapToInt(e -> e.getItem().getCount()).sum() == 7,
                "Previous inventory was lost or duplicated during dismantling");
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_socket_veto_and_synchronous_teardown(GameTestHelper helper) {
        var level = helper.getLevel();
        var machine = AdvancedMachine.SEPARATOR;
        var layout = machine.layout;
        var anchor = helper.absolutePos(new BlockPos(8, 3, 13));
        var bay = AdvancedSocket.bays(layout).getFirst();
        var socket = layout.world(anchor, bay, Rotation.NONE);
        var power = layout.world(anchor, layout.power, Rotation.NONE);
        for (var local : layout.getBlueprint().keySet()) {
            level.setBlock(layout.world(anchor, local, Rotation.NONE), local.equals(bay)
                    ? block("item_inlet").defaultBlockState() : layout.getTemplateState(local), Block.UPDATE_CLIENTS);
        }
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, Direction.SOUTH, null), "Fixture failed");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        player.setPos(socket.south(2).below().getCenter());
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        var stack = new ItemStack(Items.RAW_IRON);
        var cached = level.getCapability(Capabilities.ItemHandler.BLOCK, socket, Direction.SOUTH);
        helper.assertTrue(cached != null && cached.insertItem(0, stack, true).isEmpty(), "Missing initial inlet");
        var port = (AdvancedBlockEntity) level.getBlockEntity(socket);
        port.onChunkUnloaded();
        try {
            helper.assertTrue(!cached.insertItem(0, stack, false).isEmpty()
                    && master.state().input.getStackInSlot(0).isEmpty(), "Unloaded port still accepted items");
        } finally {
            port.onLoad();
        }
        var reloaded = level.getCapability(Capabilities.ItemHandler.BLOCK, socket, Direction.SOUTH);
        helper.assertTrue(reloaded != null && reloaded.insertItem(0, stack, true).isEmpty(), "Port failed to reload");

        for (boolean teardown : new boolean[]{false, true}) {
            int[] events = {0};
            Consumer<BlockEvent.EntityPlaceEvent> listener = event -> {
                if (event.getEntity() != player || !socket.equals(event.getPos())) return;
                events[0]++;
                if (teardown) level.setBlock(power, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                else event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, listener);
            try {
                swap(helper, player, socket, "speed_module", false);
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
            helper.assertTrue(events[0] == 1, "Missed swap event, teardown=" + teardown);
            if (!teardown) {
                var restored = level.getCapability(Capabilities.ItemHandler.BLOCK, socket, Direction.SOUTH);
                helper.assertTrue(restored != null && restored.insertItem(0, stack, false).isEmpty()
                        && ItemStack.matches(master.state().input.getStackInSlot(0), new ItemStack(Items.RAW_IRON))
                        && master.state().speedUpgrades == 0, "Veto disconnected inlet or applied upgrade");
            }
        }
        for (var local : layout.getBlueprint().keySet()) {
            var pos = layout.world(anchor, local, Rotation.NONE);
            var expected = pos.equals(power) ? Blocks.GOLD_BLOCK.defaultBlockState()
                    : pos.equals(socket) ? block("item_inlet").defaultBlockState() : layout.getTemplateState(local);
            helper.assertTrue(level.getBlockState(pos) == expected && level.getBlockEntity(pos) == null,
                    "Orphan proxy or lost part after synchronous teardown " + local);
        }
        helper.succeed();
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(
                CrustToCosmosCompanion.MODID, name)).orElseThrow();
    }

    private static void swap(GameTestHelper helper, Player player, BlockPos pos, String name, boolean accepted) {
        var level = helper.getLevel();
        var old = level.getBlockState(pos).getBlock();
        var next = block(name);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(next, 2));
        var part = (AdvancedBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(AdvancedSocket.swap(part, player, InteractionHand.MAIN_HAND) == accepted
                && level.getBlockState(pos).is(accepted ? next : old)
                && player.getInventory().countItem(next.asItem()) == (accepted ? 1 : 2)
                && player.getInventory().countItem(old.asItem()) == (accepted ? 1 : 0),
                "Incorrect swap or refund at " + pos + " for " + name);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_separator_redstone_pulses(GameTestHelper helper) {
        redstonePulses(helper, AdvancedMachine.SEPARATOR, Rotation.CLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_tower_redstone_pulses(GameTestHelper helper) {
        redstonePulses(helper, AdvancedMachine.TOWER, Rotation.COUNTERCLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_failed_teardown_restores_proxy_data(GameTestHelper helper) {
        var level = helper.getLevel();
        var machine = AdvancedMachine.SEPARATOR;
        var layout = machine.layout;
        var rotation = Rotation.CLOCKWISE_90;
        var center = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(center).rotate(rotation));
        layout.getBlueprint().forEach((local, id) -> level.setBlock(layout.world(anchor, local, rotation),
                layout.getTemplateState(local), Block.UPDATE_CLIENTS));
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, rotation.rotate(Direction.SOUTH), null),
                "Rollback fixture failed");
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var parts = new ArrayList<AdvancedBlockEntity>();
        var expected = new ArrayList<CompoundTag>();
        // The third position disappears during cancellable checks. At that point
        // the first two are still present and will require rollback after removal.
        Consumer<BlockEvent.BreakEvent> interrupt = event -> {
            if (event.getLevel() != level || event.getPlayer() != player || parts.size() >= 3) return;
            var part = (AdvancedBlockEntity) level.getBlockEntity(event.getPos());
            if (part == master) return;
            parts.add(part);
            if (parts.size() == 3) {
                level.removeBlockEntity(event.getPos());
                return;
            }
            part.getPersistentData().putInt("rollback", parts.size());
            if (parts.size() == 2) part.setComponents(DataComponentMap.builder()
                    .set(DataComponents.CUSTOM_NAME, Component.literal("Rollback")).build());
            expected.add(part.saveWithFullMetadata(level.registryAccess()));
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, interrupt);
        try {
            helper.assertTrue(!AdvancedAssembly.dismantle(level, master, player), "Missing member did not abort teardown");
        } finally {
            NeoForge.EVENT_BUS.unregister(interrupt);
        }
        helper.assertTrue(parts.size() == 3 && master.master() == master, "Missing rollback or detached controller");
        for (int i = 0; i < 2; i++) {
            var old = parts.get(i);
            var back = (AdvancedBlockEntity) level.getBlockEntity(old.getBlockPos());
            helper.assertTrue(back != null && back != old && back.master() == master
                            && back.getBlockState() == old.getBlockState()
                            && back.saveWithFullMetadata(level.registryAccess()).equals(expected.get(i)),
                    "Rollback lost a part, its custom data or its components");
        }
        helper.succeed();
    }

    private static void redstonePulses(GameTestHelper helper, AdvancedMachine machine, Rotation rotation) {
        var level = helper.getLevel();
        var layout = machine.layout;
        var center = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(center).rotate(rotation));
        layout.getBlueprint().forEach((local, id) -> level.setBlock(layout.world(anchor, local, rotation),
                layout.getTemplateState(local), Block.UPDATE_CLIENTS));
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, rotation.rotate(Direction.SOUTH), null),
                "Redstone fixture failed");
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        var state = master.state();
        // Keep a real job in flight without depending on the installed recipe pack.
        state.energy.receiveEnergy(200, false);
        state.job = new AdvancedState.Job(new BatchSchedule(1, 20, 200),
                List.of(new ItemStack(Items.RAW_IRON)), List.of(new ItemStack(Items.IRON_INGOT)));
        var pos = layout.world(anchor, layout.redstonePos(), rotation);
        var port = (AdvancedBlockEntity) level.getBlockEntity(pos);
        var outside = pos.relative(rotation.rotate(layout.getVisualFacing(layout.redstonePos())));
        redstoneStep(helper, master, pos, false, true);
        level.setBlock(outside, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        redstoneStep(helper, master, pos, true, true);
        level.setBlock(outside, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        redstoneStep(helper, master, pos, false, true);

        port.detached = true;
        try {
            redstoneStep(helper, master, pos, false, false);
        } finally {
            port.detached = false;
        }
        redstoneStep(helper, master, pos, false, true);
        port.attach(layout.comparatorPos());
        try {
            redstoneStep(helper, master, pos, false, false);
        } finally {
            port.attach(layout.redstonePos());
        }
        redstoneStep(helper, master, pos, false, true);
        state.inverted = true;
        redstoneStep(helper, master, pos, false, true);
        // Only a direct signal into the adjacent conductor can reach the switch diagonally.
        level.setBlock(outside, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        redstoneStep(helper, master, pos, false, true);
        var lever = Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
        level.setBlock(outside.above(), lever.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_ALL);
        redstoneStep(helper, master, pos, true, true);
        level.setBlock(outside.above(), lever, Block.UPDATE_ALL);
        redstoneStep(helper, master, pos, false, true);
        state.inverted = false;
        redstoneStep(helper, master, pos, false, true);
        helper.succeed();
    }

    private static void redstoneStep(GameTestHelper helper, AdvancedBlockEntity master, BlockPos pos,
                                     boolean powered, boolean attached) {
        var level = helper.getLevel();
        var state = master.state();
        var ordinary = new BlockPos(pos.getX(), pos.getY(), pos.getZ());
        boolean signal = level.hasNeighborSignal(ordinary);
        helper.assertTrue(signal == powered, "Unexpected vanilla signal at " + ordinary + " tick " + state.tick);
        boolean enabled = attached && signal == state.inverted;
        int progress = state.job.progress;
        int energy = state.energy.getEnergyStored();
        master.machine().logic.tickServer(level, master);
        helper.assertTrue(state.status == (enabled ? AdvancedState.Status.RUNNING : AdvancedState.Status.REDSTONE_DISABLED)
                        && state.job.progress == progress + (enabled ? 1 : 0)
                        && state.energy.getEnergyStored() == energy - (enabled ? 10 : 0),
                "Missed switch transition at " + ordinary + " tick " + state.tick + " status " + state.status);
    }

    @GameTest(template = "gametest_empty_16x12x16")
    public static void advanced_split_single_ingredient(GameTestHelper helper) {
        var recipes = List.of(new AdvancedRecipe(AdvancedMachine.SEPARATOR, false,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 4)), Optional.empty(),
                List.of(new ItemStack(Items.IRON_INGOT)), 100, 20));
        var state = new AdvancedState(() -> {}, () -> 0L);
        state.energy.receiveEnergy(200, false);
        state.inventory.setStackInSlot(0, new ItemStack(Items.RAW_IRON, 2));
        state.inventory.setStackInSlot(23, new ItemStack(Items.RAW_IRON));
        state.inventory.setStackInSlot(12, new ItemStack(Items.RAW_COPPER, 64));
        AdvancedBatch.tick(state, recipes, true);
        helper.assertTrue(state.job == null && state.energy.getEnergyStored() == 200
                        && state.input.getStackInSlot(0).getCount() == 2 && state.input.getStackInSlot(23).getCount() == 1,
                "Insufficient split input consumed or mixed with copper");
        state.inventory.setStackInSlot(23, new ItemStack(Items.RAW_IRON, 3));
        AdvancedBatch.tick(state, recipes, true);
        helper.assertTrue(state.job != null && state.job.schedule.equals(new BatchSchedule(1, 20, 100))
                        && state.input.getStackInSlot(0).isEmpty() && state.input.getStackInSlot(23).getCount() == 1
                        && state.input.getStackInSlot(12).getCount() == 64 && state.energy.getEnergyStored() == 195,
                "Incorrect split ingredient count, remainder or charge");
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_separator_surface_lifecycle(GameTestHelper helper) {
        surfaces(helper, AdvancedMachine.SEPARATOR, Rotation.CLOCKWISE_90);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void advanced_tower_surface_lifecycle(GameTestHelper helper) {
        surfaces(helper, AdvancedMachine.TOWER, Rotation.COUNTERCLOCKWISE_90);
    }

    private static void surface(GameTestHelper helper, BlockState a, BlockState b, boolean connected) {
        helper.assertTrue(AdvancedSocket.continuesSurface(a, b) == connected
                        && AdvancedSocket.continuesSurface(b, a) == connected,
                "Expected surface connection=" + connected + " in both directions between " + a + " and " + b);
    }

    private static void surfaces(GameTestHelper helper, AdvancedMachine machine, Rotation rotation) {
        var level = helper.getLevel();
        var layout = machine.layout;
        var center = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(center).rotate(rotation));
        var bays = AdvancedSocket.bays(layout);
        var ports = List.of("item_inlet", "item_outlet", "fluid_inlet", "energy_inlet");
        for (var local : layout.getBlueprint().keySet()) {
            int index = bays.indexOf(local);
            var raw = index < 0 ? layout.getTemplateState(local) : block(ports.get(index)).defaultBlockState();
            level.setBlock(layout.world(anchor, local, rotation), raw, Block.UPDATE_CLIENTS);
        }
        var plain = block("advanced_casing").defaultBlockState();
        var shell = layout.getBlueprint().keySet().stream()
                .filter(p -> layout.getTemplateState(p) == plain && !AdvancedSocket.isBay(layout, p)
                        && !p.equals(layout.redstonePos()) && !p.equals(layout.comparatorPos()))
                .findFirst().orElseThrow();
        var wall = layout.world(anchor, shell, rotation);
        var loose = new ArrayList<BlockState>();
        loose.add(level.getBlockState(anchor));
        for (var local : layout.ports()) loose.add(level.getBlockState(layout.world(anchor, local, rotation)));
        for (var id : List.of("parallel_module", "speed_module", "efficiency_module"))
            loose.add(block(id).defaultBlockState());
        surface(helper, level.getBlockState(wall), plain, true);
        for (var raw : loose) {
            surface(helper, raw, plain, false);
            surface(helper, raw, raw, false);
        }
        var front = rotation.rotate(Direction.SOUTH);
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, front, null), "Surface fixture failed");
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        var controller = level.getBlockState(master.getBlockPos());
        var casing = level.getBlockState(wall);
        surface(helper, casing, plain, false);
        surface(helper, controller, casing, true);
        surface(helper, controller, plain, false);
        for (var raw : loose) {
            surface(helper, casing, raw, false);
            surface(helper, controller, raw, false);
        }
        for (var local : layout.ports()) {
            var port = level.getBlockState(layout.world(anchor, local, rotation));
            surface(helper, port, casing, true);
            surface(helper, port, controller, true);
            surface(helper, port, plain, false);
            for (var raw : loose) surface(helper, port, raw, false);
        }
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        var socket = layout.world(anchor, bays.getFirst(), rotation);
        player.setPos(socket.relative(front, 2).below().getCenter());
        for (var id : List.of("parallel_module", "speed_module", "fluid_inlet", "efficiency_module")) {
            swap(helper, player, socket, id, true);
            var installed = level.getBlockState(socket);
            surface(helper, installed, controller, true);
            surface(helper, installed, level.getBlockState(layout.world(anchor, layout.power, rotation)), true);
            surface(helper, installed, casing, true);
            surface(helper, installed, plain, false);
            surface(helper, installed, block(id).defaultBlockState(), false);
        }
        player.getInventory().clearContent();
        helper.assertTrue(AdvancedAssembly.dismantle(level, master, player), "Surface teardown failed");
        for (var local : layout.getBlueprint().keySet()) {
            var pos = layout.world(anchor, local, rotation);
            int index = bays.indexOf(local);
            var expected = index < 0 ? layout.getTemplateState(local)
                    : block(index == 0 ? "efficiency_module" : ports.get(index)).defaultBlockState();
            var raw = level.getBlockState(pos);
            helper.assertTrue(raw == expected && level.getBlockEntity(pos) == null, "Not restored at " + local);
            if (loose.contains(raw)) {
                surface(helper, raw, plain, false);
                surface(helper, raw, raw, false);
            }
        }
        surface(helper, level.getBlockState(wall), plain, true);
        helper.succeed();
    }

    private static void sockets(GameTestHelper helper, AdvancedMachine machine, Rotation rotation) {
        var level = helper.getLevel();
        var layout = machine.layout;
        var base = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
        var anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(base).rotate(rotation));
        var bays = AdvancedSocket.bays(layout);
        helper.assertTrue(bays.size() == 4 && new HashSet<>(bays).size() == 4, "Expected four sockets");
        for (var bay : bays)
            helper.assertTrue(bay.getY() == 1 && Math.abs(bay.getX() - base.getX()) == 1
                    && (bay.getZ() == 0 || bay.getZ() == layout.sizeZ() - 1), "Invalid socket " + bay);
        var positions = bays.stream().map(p -> layout.world(anchor, p, rotation)).toList();
        var ports = List.of("item_inlet", "item_outlet", "fluid_inlet", "energy_inlet");
        for (var local : layout.getBlueprint().keySet()) {
            int i = bays.indexOf(local);
            level.setBlock(layout.world(anchor, local, rotation),
                    i < 0 ? layout.getTemplateState(local) : block(ports.get(i)).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, rotation.rotate(Direction.SOUTH), null),
                "Could not form with optional ports");
        for (var local : layout.getBlueprint().keySet()) {
            if (local.equals(layout.masterPos())) continue;
            int i = bays.indexOf(local);
            var expected = i < 0 ? layout.getTemplateState(local).getBlock() : block(ports.get(i));
            helper.assertTrue(level.getBlockState(layout.world(anchor, local, rotation)).is(expected),
                    "Formation replaced component " + local);
        }
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        for (int i = 0; i < 4; i++) {
            var pos = positions.get(i);
            var face = rotation.rotate(bays.get(i).getZ() == 0 ? Direction.NORTH : Direction.SOUTH);
            player.setPos(pos.relative(face, 2).below().getCenter());
            for (var side : Direction.values()) {
                helper.assertTrue((level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side) != null)
                                == (side == face && i < 2)
                        && (level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side) != null)
                                == (side == face && i == 2)
                        && (level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side) != null)
                                == (side == face && i == 3), "Wrong capability " + pos + " " + side);
            }
            var item = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face);
            var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, face);
            var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, face);
            var stack = new ItemStack(Items.IRON_INGOT);
            var state = ((AdvancedBlockEntity) level.getBlockEntity(anchor)).state();
            state.inventory.setStackInSlot(24, stack.copy());
            var water = new FluidStack(Fluids.WATER, 96_001);
            if (i < 2) helper.assertTrue(item.insertItem(23, stack, true).isEmpty() == (i == 0)
                    && item.extractItem(0, 1, true).isEmpty() == (i == 0), "Wrong item port direction");
            if (i == 2) helper.assertTrue(fluid.fill(water, IFluidHandler.FluidAction.SIMULATE) == 96_000,
                    "Wrong tank capacity");
            if (i == 3) helper.assertTrue(energy.receiveEnergy(1, true) == 1, "No power input");
            if (i == 2) swap(helper, player, pos, "parallel_module", false);
            swap(helper, player, pos, i < 2 ? "parallel_module" : i == 2 ? "speed_module" : "efficiency_module", true);
            helper.assertTrue(switch (i) {
                case 0 -> !item.insertItem(23, stack, false).isEmpty();
                case 1 -> item.extractItem(0, 1, false).isEmpty();
                case 2 -> fluid.fill(water, IFluidHandler.FluidAction.EXECUTE) == 0;
                default -> energy.receiveEnergy(1, false) == 0;
            }, "Detached port remained active " + pos);
        }
        var master = (AdvancedBlockEntity) level.getBlockEntity(anchor);
        var reg = level.registryAccess();
        var saved = master.saveWithFullMetadata(reg);
        var restored = (AdvancedBlockEntity) BlockEntity.loadStatic(anchor, master.getBlockState(), saved, reg);
        level.removeBlockEntity(anchor);
        level.setBlockEntity(restored);
        var live = restored.state();
        helper.assertTrue(restored.hasFieldChamber(), "Missing chamber after reload");
        helper.assertTrue(live.parallelUpgrades == 2 && live.speedUpgrades == 1 && live.efficiencyUpgrades == 1,
                "Lost upgrades on reload");
        live.input.insertItem(0, new ItemStack(Items.RAW_IRON, 64), false);
        live.input.insertItem(1, new ItemStack(Items.RAW_IRON, 64), false);
        live.energy.receiveEnergy(20_000, false);
        var recipe = new AdvancedRecipe(machine, false,
                List.of(new SizedIngredient(Ingredient.of(Items.RAW_IRON), 1)), Optional.empty(),
                List.of(new ItemStack(Items.IRON_INGOT)), 100, 20);
        AdvancedBatch.tick(live, List.of(recipe), true);
        var bill = new BatchSchedule(96, 17, 96L * 90);
        helper.assertTrue(live.job != null && live.job.schedule.equals(bill), "Installed modules ignored");
        var active = restored.getUpdateTag(reg);
        helper.assertTrue(active.getBoolean("fieldChamber") && active.getBoolean("running"),
                "Running chamber did not reach the client update tag");
        var access = positions.get(3);
        var face = rotation.rotate(Direction.NORTH);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block("advanced_casing")));
        var hit = new BlockHitResult(access.getCenter().relative(face, 0.5D), face, access, false);
        level.getBlockState(access).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(level.getBlockState(access).is(block("advanced_casing"))
                && player.getInventory().countItem(block("efficiency_module").asItem()) == 1
                && player.getInventory().countItem(block("advanced_casing").asItem()) == 0,
                "Right click failed to return the running machine's module");
        helper.assertTrue(restored.state().job != null && restored.state().job.schedule.equals(bill)
                && restored.state().job.progress == 1, "Swap interrupted or repriced active job");
        helper.assertTrue(restored.state().efficiencyUpgrades == 0, "Removal left efficiency active");
        AdvancedBatch.tick(live, List.of(recipe), false);
        helper.assertFalse(restored.getUpdateTag(reg).getBoolean("running"), "Disabled field stayed lit");
        AdvancedAssembly.dismantle(level, restored);
        var expected = List.of("parallel_module", "parallel_module", "speed_module", "advanced_casing");
        for (int i = 0; i < 4; i++)
            helper.assertTrue(level.getBlockState(positions.get(i)).is(block(expected.get(i))),
                    "Dismantling lost socket " + i);
        var front = rotation.rotate(Direction.SOUTH);
        var last = positions.get(3);
        level.setBlock(last, block("parallel_module").defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertFalse(AdvancedAssembly.form(level, machine, anchor, front, null),
                "Accepted three preinstalled parallel modules");
        level.setBlock(last, block("advanced_casing").defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(AdvancedAssembly.form(level, machine, anchor, front, null), "Reassembly failed");
        var reformed = ((AdvancedBlockEntity) level.getBlockEntity(anchor)).state();
        helper.assertTrue(reformed.parallelUpgrades == 2 && reformed.speedUpgrades == 1
                && reformed.efficiencyUpgrades == 0, "Preinstalled module counts lost on reassembly");
        helper.succeed();
    }
}
