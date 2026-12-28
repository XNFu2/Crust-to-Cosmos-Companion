package com.xnfu.crust_to_cosmos.feature.advanced;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.Consumer;

/** Exercise the registered tool's normal server entry point in an empty GameTest fixture. */
@GameTestHolder(CrustToCosmosCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class AdvancedBuildGameTests {
    private AdvancedBuildGameTests() {}

    @GameTest(template = "gametest_empty_16x18x16")
    public static void assembly_tool_separator_survival_all_rotations(GameTestHelper helper) {
        verifySurvival(helper, AdvancedMachine.SEPARATOR);
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void assembly_tool_tower_survival_all_rotations(GameTestHelper helper) {
        verifySurvival(helper, AdvancedMachine.TOWER);
    }

    private static void verifySurvival(GameTestHelper helper, AdvancedMachine machine) {
        var level = helper.getLevel();
        var layout = machine.layout;
        for (var rotation : Rotation.values()) {
            var site = new Site(helper, layout, rotation);
            var player = site.prepare(GameType.SURVIVAL);
            var inventory = player.getInventory();
            var tool = player.getMainHandItem().copy();
            var floor = site.floorItem();
            // A named component is not building stock. The plain one is in the last inventory slot.
            var named = new ItemStack(floor);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Reserved"));
            inventory.setItem(1, named.copy());
            inventory.setItem(35, new ItemStack(floor));
            site.use(player);
            int placed = 0;
            for (var local : layout.getBlueprint().keySet()) {
                if (local.equals(layout.masterPos())) continue;
                var state = level.getBlockState(site.world(local));
                if (state.isAir()) continue;
                helper.assertTrue(local.getY() == 0 && state == layout.getTemplateState(local)
                        && state.getBlock().asItem() == floor, "Incorrect first layer " + local);
                placed++;
            }
            helper.assertTrue(placed == 1 && inventory.getItem(35).isEmpty()
                    && ItemStack.matches(inventory.getItem(1), named), "Incorrect partial build " + rotation);

            // Preinstall a second component. Supply one extra of each missing material across normal stacks.
            site.place(layout.power);
            var needed = new HashMap<Item, Integer>();
            for (var local : layout.getBlueprint().keySet()) {
                if (level.getBlockState(site.world(local)).isAir()) {
                    needed.merge(layout.getTemplateState(local).getBlock().asItem(), 1, Integer::sum);
                }
            }
            needed.forEach((item, count) -> {
                for (int i = 0; i <= count; i++) {
                    helper.assertTrue(inventory.add(new ItemStack(item)), "Insufficient fixture space for " + item);
                }
            });
            site.use(player);
            site.assertComplete();
            site.use(player);
            site.assertComplete();
            for (var item : needed.keySet()) {
                helper.assertTrue(inventory.countItem(item) == (item == floor ? 2 : 1),
                        "Incorrect consumption of " + item + " facing " + rotation);
            }
            helper.assertTrue(ItemStack.matches(inventory.getItem(1), named)
                    && ItemStack.matches(player.getMainHandItem(), tool), "Tool or named stock changed");
            // A second tool click must leave the structure unformed until a manual click.
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            level.getBlockState(site.anchor).useWithoutItem(level, player, site.hit());
            helper.assertTrue(level.getBlockEntity(site.anchor) instanceof AdvancedBlockEntity master
                    && master.isMaster() && master.rotation() == rotation, "Manual formation failed " + rotation);
            AdvancedAssembly.dismantle(level, (AdvancedBlockEntity) level.getBlockEntity(site.anchor));
            site.assertComplete();
            site.clear();
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void assembly_tool_rejects_obstructions_and_protected_cells(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var machine : AdvancedMachine.values()) {
            var site = new Site(helper, machine.layout, Rotation.NONE);
            var player = site.prepare(GameType.SURVIVAL);
            var stock = new ItemStack(site.floorItem(), 2);
            player.getInventory().setItem(1, stock.copy());
            // The top port and a required air cell must both veto even the first floor placement.
            for (var local : new BlockPos[]{machine.layout.power, BlockPos.ZERO}) {
                var wrong = site.world(local);
                level.setBlock(wrong, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                site.use(player);
                helper.assertTrue(level.getBlockState(wrong).is(Blocks.STONE), "Overwrote obstruction " + local);
                level.setBlock(wrong, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                site.assertUnchanged(player, stock);
            }
            player.getAbilities().mayBuild = false;
            site.use(player);
            site.assertUnchanged(player, stock);
            player.getAbilities().mayBuild = true;

            // Simulate a placement veto after one successful write. Scope the listener to this player.
            var attempts = new ArrayList<BlockPos>();
            Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
                if (event.getEntity() != player) return;
                attempts.add(event.getPos().immutable());
                if (attempts.size() >= 2) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, veto);
            try {
                site.use(player);
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
            }
            helper.assertTrue(attempts.size() >= 2 && level.getBlockState(attempts.getFirst()).getBlock().asItem() == stock.getItem()
                    && attempts.stream().skip(1).allMatch(level::isEmptyBlock)
                    && player.getInventory().countItem(stock.getItem()) == 1, "Veto lost stock or retained a denied block");
            // The west input is a full cube. A neighboring fence connects only after an accepted placement.
            var fence = site.world(machine.layout.input).west();
            level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
            site.use(site.prepare(GameType.CREATIVE));
            site.assertComplete();
            helper.assertTrue(level.getBlockState(fence).getValue(BlockStateProperties.EAST),
                    "Placed port did not update the outside fence");
            level.setBlock(fence, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            site.clear();
        }
        helper.succeed();
    }

    @GameTest(template = "gametest_empty_16x18x16")
    public static void controller_ignores_parts_and_respects_remote_protection(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var machine : AdvancedMachine.values()) {
            var site = new Site(helper, machine.layout, Rotation.CLOCKWISE_90);
            var player = site.prepare(GameType.SURVIVAL);
            machine.layout.getBlueprint().keySet().forEach(site::place);
            var controller = level.getBlockState(site.anchor);
            var parts = new ItemStack(site.floorItem(), 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, parts.copy());
            for (boolean sneak : new boolean[]{false, true}) {
                player.setShiftKeyDown(sneak);
                var result = controller.useWithoutItem(level, player, site.hit());
                helper.assertTrue(result == InteractionResult.PASS && ItemStack.matches(player.getMainHandItem(), parts),
                        "Controller intercepted ordinary parts, sneaking=" + sneak);
                site.assertComplete();
            }
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.getInventory().setItem(1, parts.copy());
            var protectedPos = site.world(machine.layout.power);
            var vetoes = new ArrayList<BlockPos>();
            Consumer<BlockEvent.EntityPlaceEvent> denyFormation = event -> {
                if (event.getEntity() == player && protectedPos.equals(event.getPos())) {
                    vetoes.add(protectedPos);
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, denyFormation);
            try {
                controller.useWithoutItem(level, player, site.hit());
            } finally {
                NeoForge.EVENT_BUS.unregister(denyFormation);
            }
            helper.assertTrue(vetoes.size() == 1 && ItemStack.matches(player.getInventory().getItem(1), parts),
                    "Remote formation veto bypassed or charged inventory");
            site.assertComplete();
            controller.useWithoutItem(level, player, site.hit());
            helper.assertTrue(level.getBlockEntity(site.anchor) instanceof AdvancedBlockEntity,
                    "Could not form after removing protection");
            var master = (AdvancedBlockEntity) level.getBlockEntity(site.anchor);
            master.state().inventory.setStackInSlot(0, new ItemStack(Items.RAW_IRON, 29));
            master.state().inventory.setStackInSlot(AdvancedState.BANK, new ItemStack(Items.GOLD_INGOT, 7));
            var before = master.saveWithFullMetadata(level.registryAccess());
            Consumer<BlockEvent.BreakEvent> denyRemoval = event -> {
                if (event.getPlayer() == player && protectedPos.equals(event.getPos())) {
                    vetoes.add(protectedPos);
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, denyRemoval);
            try {
                helper.assertFalse(AdvancedAssembly.dismantle(level, master, player), "Remote dismantle veto ignored");
            } finally {
                NeoForge.EVENT_BUS.unregister(denyRemoval);
            }
            helper.assertTrue(vetoes.size() == 2 && before.equals(master.saveWithFullMetadata(level.registryAccess()))
                    && ItemStack.matches(player.getInventory().getItem(1), parts), "Refused teardown changed inventory");
            for (var local : machine.layout.getBlueprint().keySet()) {
                helper.assertTrue(level.getBlockEntity(site.world(local)) instanceof AdvancedBlockEntity part
                        && !part.detached && part.master() == master && local.equals(part.localPos()),
                        "Refused teardown disconnected " + local);
            }
            helper.assertTrue(AdvancedAssembly.dismantle(level, master, player), "Teardown still blocked after veto");
            site.assertComplete();
            site.clear();
        }
        helper.succeed();
    }

    private static final class Site {
        final GameTestHelper helper;
        final AdvancedMachine.Layout layout;
        final Rotation rotation;
        final BlockPos anchor;

        Site(GameTestHelper helper, AdvancedMachine.Layout layout, Rotation rotation) {
            this.helper = helper;
            this.layout = layout;
            this.rotation = rotation;
            var base = new BlockPos(layout.sizeX() / 2, 0, layout.sizeZ() / 2);
            anchor = helper.absolutePos(new BlockPos(8, 1, 8)).offset(layout.masterPos().subtract(base).rotate(rotation));
        }

        BlockPos world(BlockPos local) {
            return layout.world(anchor, local, rotation);
        }

        BlockHitResult hit() {
            return new BlockHitResult(anchor.getCenter(), rotation.rotate(Direction.SOUTH), anchor, false);
        }

        Player prepare(GameType mode) {
            place(layout.masterPos());
            var player = helper.makeMockPlayer(mode);
            mode.updatePlayerAbilities(player.getAbilities());
            player.setPos(anchor.relative(hit().getDirection(), 2).below().getCenter());
            var tool = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(
                    CrustToCosmosCompanion.MODID, "assembly_tool"));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
            helper.assertFalse(player.getMainHandItem().isEmpty(), "Missing assembly tool");
            return player;
        }

        void place(BlockPos local) {
            helper.getLevel().setBlock(world(local), layout.getTemplateState(local), Block.UPDATE_CLIENTS);
        }

        Item floorItem() {
            var local = layout.getBlueprint().keySet().stream().filter(p -> p.getY() == 0).findFirst().orElseThrow();
            return layout.getTemplateState(local).getBlock().asItem();
        }

        void use(Player player) {
            player.getMainHandItem().onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, hit()));
        }

        void assertUnchanged(Player player, ItemStack stock) {
            helper.assertTrue(ItemStack.matches(player.getInventory().getItem(1), stock), "Refused build charged stock");
            for (var local : layout.getBlueprint().keySet()) {
                var actual = helper.getLevel().getBlockState(world(local));
                helper.assertTrue(local.equals(layout.masterPos()) ? actual == layout.getTemplateState(local) : actual.isAir(),
                        "Refused build changed " + local);
            }
        }

        void assertComplete() {
            for (var local : BlockPos.betweenClosed(0, 0, 0, layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1)) {
                helper.assertTrue(helper.getLevel().getBlockState(world(local)) == layout.getTemplateState(local),
                        "Bad build at " + local + " facing " + rotation);
            }
        }

        void clear() {
            for (var local : layout.getBlueprint().keySet()) {
                helper.getLevel().setBlock(world(local), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
