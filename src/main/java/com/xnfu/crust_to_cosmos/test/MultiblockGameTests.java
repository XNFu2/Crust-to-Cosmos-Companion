package com.xnfu.crust_to_cosmos.test;

import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import blusunrize.immersiveengineering.api.crafting.MetalPressRecipe;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import com.xnfu.crust_to_cosmos.feature.multiblock.MultiblockInventoryUtils;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoverySource;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.capabilities.Capabilities;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;

import java.util.List;
import java.util.UUID;
import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorMenu;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockBlockEntityMaster;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerState;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorState;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressState;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.ProcessorMode;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorState;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorState;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorStructure;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarBlock;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Automated NeoForge GameTest suite verifying outside-hammer forming across all 4 rotations,
 * master/dummy BE formation, 64-bit capacitor bank energy/port cycling, heavy press parallel output,
 * universal processor mode guard, ore processor route compilation, and geological radar basics.
 */
// Registered by the IE-conditional listener. Unconditional holder scanning would resolve absent IE types.
@PrefixGameTestTemplate(false)
public final class MultiblockGameTests {
    private static final String EMPTY = "gametest_empty_16x12x16";

    private MultiblockGameTests() {
    }

    public static void register(RegisterGameTestsEvent event) {
        event.register(MultiblockGameTests.class);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY)
    public static void mixed_outputs_merge_before_using_empty_slots(GameTestHelper helper) {
        var inv = new ItemStackHandler(2);
        inv.setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 63));
        var batch = List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT));
        helper.assertTrue(MultiblockInventoryUtils.canInsertAll(inv, batch, 0, 2), "Batch fits");
        helper.assertTrue(inv.getStackInSlot(1).getCount() == 63, "Simulation must not grow live stacks");
        batch.forEach(stack -> MultiblockInventoryUtils.insertRange(inv, stack, 0, 2));
        helper.assertTrue(inv.getStackInSlot(1).getCount() == 64 && inv.getStackInSlot(0).is(Items.GOLD_INGOT),
                "Lost distinct product after filling a partial stack");
        helper.assertTrue(!MultiblockInventoryUtils.canInsertAll(inv, batch, 0, 2), "Full iron slot must block");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY)
    public static void parallel_pool_shared_ingredients(GameTestHelper helper) {
        var inv = new ItemStackHandler(3);
        inv.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 20));
        inv.setStackInSlot(1, new ItemStack(Items.GOLD_INGOT, 64));
        var req = List.of(new IngredientWithSize(Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT), 2),
                new IngredientWithSize(Ingredient.of(Items.IRON_INGOT), 1));
        int count = MultiblockInventoryUtils.computeMaxItemParallel(inv, 0, 3, req, Integer.MAX_VALUE);
        helper.assertTrue(count == 6, "Expected six batches in fixed greedy order");
        MultiblockInventoryUtils.consumeItemInputs(inv, 0, 3, req, count);
        helper.assertTrue(inv.getStackInSlot(0).getCount() == 2 && inv.getStackInSlot(1).getCount() == 64,
                "Parallel reservation disagrees with actual consumption");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY)
    public static void radar_reload_overlapping_deposits(GameTestHelper helper) {
        var radar = new GeologicalRadarBlockEntity(new BlockPos(-1, 65, -1),
                ModRegistry.GEOLOGICAL_RADAR_BLOCK.get().defaultBlockState());
        var deposits = new ListTag();
        for (var category : List.of(VeinCategory.IE_MINERAL, VeinCategory.IP_RESERVOIR)) {
            deposits.add(new GeologicalRadarBlockEntity.RadarDeposit(category, "test", -1, -1, BlockPos.ZERO,
                    1, "test", List.of(), VeinGrade.NORMAL, 0, 10, category == VeinCategory.IE_MINERAL).toTag());
        }
        var tag = new CompoundTag();
        tag.put("deposits", deposits);
        radar.loadWithComponents(tag, helper.getLevel().registryAccess());
        helper.assertTrue(radar.getCellFlags(8, 8) == 7 && radar.getCellFlags(10, 8) == 0, "Incorrect footprint");
        helper.assertTrue(radar.getIeCount() == 1 && radar.getIpCount() == 1, "Incorrect counts");
        radar.triggerRescan();
        helper.assertTrue(radar.getCellFlags(8, 8) == 0 && radar.getComparatorOutput() == 0, "Stale scan");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY)
    public static void deposit_exact_center_and_nearest_ties(GameTestHelper helper) {
        var data = new VeinSavedData();
        var owner = UUID.randomUUID();
        var dim = helper.getLevel().dimension().location();
        for (int x : new int[]{-1, 1}) {
            var key = new VeinKey(dim, x, 0, VeinCategory.IE_MINERAL, "iron");
            data.upsert(owner, new DiscoveredVein(key, BlockPos.ZERO, "iron", List.of(), VeinGrade.NORMAL,
                    0, 1, 10, 10, false, DiscoverySource.MINING, 0, 0));
        }
        for (int x : new int[]{0, 1}) {
            var match = data.findNearbySameMineral(owner, dim, x, 0, VeinCategory.IE_MINERAL, "IRON", 2);
            helper.assertTrue(match.orElseThrow().key().centerChunkX() == (x == 0 ? -1 : 1), "Nearest center changed");
        }
        helper.succeed();
    }

    private static BlockPos worldOrigin(GameTestHelper helper, CtcMultiblockStructure s, Rotation rot) {
        // Templates rotate about the origin, not their centre. Keep the low corner at (1,1,1).
        BlockPos end = new BlockPos(s.sizeX() - 1, s.sizeY() - 1, s.sizeZ() - 1).rotate(rot);
        int span = s instanceof OreProcessorStructure ? 18 : 16;
        helper.assertTrue(Math.abs(end.getX()) < span - 2 && Math.abs(end.getZ()) < span - 2 && end.getY() < 11,
                s.machineKey() + " has no room for external ports in the test area");
        return helper.absolutePos(new BlockPos(1 - Math.min(0, end.getX()), 1, 1 - Math.min(0, end.getZ())));
    }

    private static BlockPos placeAndForm(GameTestHelper helper, String id) {
        return placeAndForm(helper, id, Rotation.NONE, false);
    }

    private static BlockPos placeAndForm(GameTestHelper helper, String id, Rotation rot, boolean verify) {
        CtcMultiblockStructure structure = CtcStructureRegistry.get(id);
        helper.assertTrue(structure != null, "Structure not registered: " + id);

        ServerLevel level = helper.getLevel();
        ResourceLocation templateId = ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblocks/" + id);
        StructureTemplate template = level.getStructureManager().get(templateId).orElse(null);
        helper.assertTrue(template != null, "Missing template: " + templateId);

        BlockPos worldBase = worldOrigin(helper, structure, rot);
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rot);
        CtcTemplateMultiblock mb = findMultiblock(templateId);
        helper.assertTrue(mb != null, "MultiblockHandler missing: " + templateId);
        if (verify && rot == Rotation.NONE) {
            verifyTemplate(helper, structure, template, mb);
        }
        helper.assertTrue(template.placeInWorld(level, worldBase, worldBase, settings, level.random, Block.UPDATE_ALL),
                "Template placement failed: " + templateId);
        BlockPos triggerWorld = worldBase.offset(structure.triggerPos().rotate(rot));
        Direction hammerSide = rot.rotate(Direction.SOUTH);
        if (verify) {
            helper.assertFalse(mb.createStructure(level, triggerWorld, hammerSide.getOpposite(), null),
                    id + " formed from inside at " + triggerWorld);
        }
        boolean formed = mb.createStructure(level, triggerWorld, hammerSide, null);
        if (!formed) {
            StringBuilder diag = new StringBuilder();
            var infoList = mb.getStructure(level);
            BlockPos origin = triggerWorld.subtract(StructureTemplate.calculateRelativePosition(settings, structure.triggerPos()));
            for (var info : infoList) {
                BlockPos wp = origin.offset(StructureTemplate.calculateRelativePosition(settings, info.pos()));
                BlockState exp = info.state().rotate(rot);
                BlockState got = level.getBlockState(wp);
                if (!blusunrize.immersiveengineering.api.multiblocks.BlockMatcher.matches(exp, got, level, wp).isAllow()) {
                    diag.append(" [pos=").append(info.pos().toShortString()).append(" exp=").append(exp).append(" got=").append(got).append("]");
                }
            }
            helper.fail("Failed to form " + id + " rot=" + rot + " side=" + hammerSide + diag);
        }
        BlockPos masterWorld = worldBase.offset(structure.masterPos().rotate(rot));
        BlockEntity masterBe = level.getBlockEntity(masterWorld);
        helper.assertTrue(masterBe instanceof MultiblockBlockEntityMaster<?>,
                id + " master BE missing at " + masterWorld + " (found " + masterBe + ")");
        helper.assertTrue(level.getBlockEntity(triggerWorld) instanceof IMultiblockBE<?>,
                id + " missing formed trigger at " + triggerWorld);
        if (verify) {
            verifyFormedPorts(helper, structure, worldBase, rot);
            if (structure instanceof OreProcessorStructure) {
                var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
                var menu = new OreProcessorMenu(0, player.getInventory(), null, masterWorld);
                player.setPos(worldBase.offset(new BlockPos(0, structure.sizeY() - 1, -1).rotate(rot)).getCenter());
                helper.assertTrue(menu.stillValid(player), "Menu out of reach at rear corner " + rot);
            }
        }
        return masterWorld;
    }

    private static void verifyTemplate(GameTestHelper helper, CtcMultiblockStructure s,
                                       StructureTemplate template, CtcTemplateMultiblock mb) {
        String id = s.machineKey();
        BlockPos size = new BlockPos(s.sizeX(), s.sizeY(), s.sizeZ());
        helper.assertTrue(size.equals(template.getSize()) && size.equals(mb.getSize(helper.getLevel())),
                id + " inconsistent NBT / IE dimensions");
        helper.assertTrue(mb.getStructureDef() == s && s.masterPos().equals(mb.getMasterFromOriginOffset())
                        && s.triggerPos().equals(mb.getTriggerOffset()), id + " inconsistent registration");
        // IE's construction manual iterates the non-air template entries. Compare the
        // exact block states (including facing) before placement triggers neighbour updates.
        var remaining = new java.util.HashSet<>(s.getBlueprint().keySet());
        for (var info : mb.getStructure(helper.getLevel())) {
            BlockPos pos = info.pos();
            helper.assertTrue(remaining.remove(pos), id + " unexpected or duplicate manual cell " + pos);
            helper.assertTrue(!info.state().isAir() && info.state().equals(s.getTemplateState(pos))
                            && BuiltInRegistries.BLOCK.getKey(info.state().getBlock()).equals(s.getBlueprint().get(pos)),
                    id + " manual cell " + pos + " expected " + s.getTemplateState(pos) + ", got " + info.state());
        }
        helper.assertTrue(remaining.isEmpty(), id + " missing manual cells " + remaining);
    }

    private static CtcTemplateMultiblock findMultiblock(ResourceLocation templateId) {
        for (MultiblockHandler.IMultiblock mb : MultiblockHandler.getMultiblocks()) {
            if (mb instanceof CtcTemplateMultiblock ctc && ctc.getTemplateLocation().equals(templateId)) {
                return ctc;
            }
        }
        return null;
    }

    private static void verifyAllRotations(GameTestHelper helper, CtcMultiblockStructure s) {
        ServerLevel level = helper.getLevel();
        for (Rotation rot : Rotation.values()) {
            BlockPos base = worldOrigin(helper, s, rot);
            BlockPos master = placeAndForm(helper, s.machineKey(), rot, true);
            level.setBlock(master, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (BlockPos local : s.getBlueprint().keySet()) {
                BlockPos pos = base.offset(local.rotate(rot));
                if (!pos.equals(master)) {
                    helper.assertTrue(level.getBlockState(pos).is(s.getTemplateState(local).getBlock()),
                            s.machineKey() + " " + rot + " failed to restore " + local);
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = "gametest_empty_18x12x18", timeoutTicks = 40)
    public static void form_ore_processor_all_rotations(GameTestHelper helper) {
        if (!ModList.get().isLoaded("immersivegeology")) {
            helper.succeed();
            return;
        }
        verifyAllRotations(helper, OreProcessorStructure.INSTANCE);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void form_precision_assembler_all_rotations(GameTestHelper helper) {
        verifyAllRotations(helper, PrecisionAssemblerStructure.INSTANCE);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void damaged_press_preserves_unrelated_blocks(GameTestHelper helper) {
        var level = helper.getLevel();
        var layout = HeavyPressStructure.INSTANCE;
        var master = placeAndForm(helper, layout.machineKey());
        var origin = master.subtract(layout.masterPos());
        var foreign = origin.offset(HeavyPressStructure.ITEM_OUT);
        // Simulate a missing part replaced by a different block, without triggering a normal teardown.
        ((IMultiblockBE<?>) level.getBlockEntity(foreign)).getHelper().markDisassembling();
        level.setBlockAndUpdate(foreign, Blocks.GOLD_BLOCK.defaultBlockState());
        helper.assertTrue(level.getBlockEntity(master) instanceof IMultiblockBE<?>, "Press already disassembled");
        level.removeBlock(master, false);
        helper.assertTrue(level.getBlockState(foreign).is(Blocks.GOLD_BLOCK), "Replaced unrelated neighbour");
        helper.assertTrue(level.getBlockState(origin.offset(layout.triggerPos())).is(layout.getTemplateState(layout.triggerPos()).getBlock()),
                "Other members were not restored");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void dropped_items_enter_rotated_press_feeds(GameTestHelper helper) {
        var level = helper.getLevel();
        var layout = HeavyPressStructure.INSTANCE;
        Rotation rot = Rotation.CLOCKWISE_90;
        var state = pressState(helper, placeAndForm(helper, layout.machineKey(), rot, false));
        var origin = worldOrigin(helper, layout, rot);
        for (var inlet : List.of(HeavyPressStructure.ITEM_IN, HeavyPressStructure.DEDICATED_INPUTS.get(9))) {
            var pos = origin.offset(inlet.rotate(rot));
            var dir = rot.rotate(layout.getVisualFacing(inlet));
            var spawn = pos.getCenter().relative(dir, 0.70);
            var item = new ItemEntity(level, spawn.x, spawn.y, spawn.z, new ItemStack(Items.IRON_INGOT, 2));
            item.setDeltaMovement(-dir.getStepX() * 0.15, 0, -dir.getStepZ() * 0.15);
            level.addFreshEntity(item);
        }
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(state.inputView.getStackInSlot(0).getCount() == 2, "Missed shared feed");
            helper.assertTrue(state.dedicatedViews[9].getStackInSlot(0).getCount() == 2, "Missed station 10 feed");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void form_heavy_metal_press_all_rotations(GameTestHelper helper) {
        verifyAllRotations(helper, HeavyPressStructure.INSTANCE);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void form_universal_processor_all_rotations(GameTestHelper helper) {
        verifyAllRotations(helper, UniversalProcessorStructure.INSTANCE);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void form_hv_capacitor_bank_all_rotations(GameTestHelper helper) {
        verifyAllRotations(helper, HvCapacitorStructure.INSTANCE);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void hv_capacitor_long_energy_and_ports(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "hv_capacitor_bank");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<HvCapacitorState> master =
                (MultiblockBlockEntityMaster<HvCapacitorState>) helper.getLevel().getBlockEntity(masterWorld);
        HvCapacitorState state = master.getHelper().getState();

        long overIntMax = (long) Integer.MAX_VALUE + 500_000_000L;
        long received = state.energy.receiveLongEnergy(overIntMax, false);
        helper.assertTrue(received == overIntMax, "Expected 64-bit energy accept, got " + received);
        helper.assertTrue(state.getComparatorOutput() >= 0, "Comparator valid");

        // Cycle port 0 INPUT -> OUTPUT -> NONE
        helper.assertTrue(state.portConfigs[0] == IOSideConfig.INPUT, "Port 0 starts INPUT");
        state.cyclePort(0);
        helper.assertTrue(state.portConfigs[0] == IOSideConfig.OUTPUT, "Port 0 cycles to OUTPUT");
        state.cyclePort(0);
        helper.assertTrue(state.portConfigs[0] == IOSideConfig.NONE, "Port 0 cycles to NONE");
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static HeavyPressState pressState(GameTestHelper helper, BlockPos master) {
        return ((MultiblockBlockEntityMaster<HeavyPressState>) helper.getLevel().getBlockEntity(master))
                .getHelper().getState();
    }

    private static HeavyPressState twoMoldPress(GameTestHelper helper) {
        var state = pressState(helper, placeAndForm(helper, "heavy_metal_press"));
        for (int i = 0; i < 2; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("immersiveengineering", i == 0 ? "mold_plate" : "mold_rod");
            var mold = new ItemStack(BuiltInRegistries.ITEM.get(id));
            helper.assertTrue(MetalPressRecipe.findRecipe(mold, new ItemStack(Items.IRON_INGOT), helper.getLevel()) != null,
                    "Missing iron recipe for " + id);
            state.inventory.setStackInSlot(i, mold);
        }
        // Keep the first planned stroke paused so assertions don't depend on configured speed.
        return state;
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void heavy_press_shared_fairness(GameTestHelper helper) {
        var state = twoMoldPress(helper);
        state.inputView.insertItem(0, new ItemStack(Items.IRON_INGOT, 64), false);
        helper.runAfterDelay(8, () -> {
            int limit = CtcServerConfig.HP_MAX_PARALLEL.get();
            int mask = limit == 1 ? 1 : 3;
            var job = state.activeJob;
            helper.assertTrue(job != null && job.parallel == limit && job.stationMask == mask,
                    "Expected a single shared parallel budget across both molds");
            helper.assertTrue(state.inputView.getStackInSlot(0).getCount() == 64 - limit,
                    "Shared input double-counted");
            for (int i = 0; i < 2; i++) {
                var recipe = MetalPressRecipe.findRecipe(state.inventory.getStackInSlot(i),
                        new ItemStack(Items.IRON_INGOT), helper.getLevel()).value();
                ItemStack product = recipe.output.get();
                int actual = job.outputs.stream().filter(o -> ItemStack.isSameItemSameComponents(o, product))
                        .mapToInt(ItemStack::getCount).sum();
                helper.assertTrue(actual == product.getCount() * ((limit + 1 - i) / 2),
                        "Unequal shared distribution for station " + i);
            }
            var reg = helper.getLevel().registryAccess();
            var tag = new CompoundTag();
            state.writeSaveNBT(tag, reg);
            var copy = new HeavyPressState(() -> {}, () -> {});
            copy.readSaveNBT(tag, reg);
            var sync = new CompoundTag();
            copy.writeSyncNBT(sync, reg);
            copy.readSyncNBT(sync, reg);
            helper.assertTrue(copy.clientStationMask == mask && copy.clientPreviewStation == job.moldSlot
                            && copy.buildGuiSyncTag(reg).getInt("stationMask") == mask,
                    "Lost station mask in save, BE or GUI sync");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void heavy_press_single_item_rotation_after_reload(GameTestHelper helper) {
        var state = twoMoldPress(helper);
        state.inputView.insertItem(0, new ItemStack(Items.IRON_INGOT), false);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(state.activeJob != null && state.activeJob.stationMask == 1,
                    "First single item did not start at the first station");
            // Resume a finished stroke as if a chunk were unloaded just before output.
            state.activeJob.progress = state.activeJob.totalTicks;
            var tag = new CompoundTag();
            var reg = helper.getLevel().registryAccess();
            state.writeSaveNBT(tag, reg);
            state.readSaveNBT(tag, reg);
            state.inputView.insertItem(0, new ItemStack(Items.IRON_INGOT), false);
            helper.runAfterDelay(8, () -> {
                helper.assertTrue(!state.outputView.getStackInSlot(0).isEmpty()
                                && state.activeJob != null && state.activeJob.stationMask == 2,
                        "Sparse input starved the second station after reload");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void heavy_press_dedicated_isolation(GameTestHelper helper) {
        var state = twoMoldPress(helper);
        state.dedicatedViews[1].insertItem(0, new ItemStack(Items.IRON_INGOT, 2), false);
        state.lockedMoldSlot = 0;
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(state.activeJob == null && state.dedicatedViews[1].getStackInSlot(0).getCount() == 2,
                    "A different mold took the locked-out feed");
            state.lockedMoldSlot = -1;
            state.notifyChanged();
            helper.runAfterDelay(8, () -> {
                helper.assertTrue(state.activeJob != null && state.activeJob.stationMask == 2,
                        "Dedicated input did not reach its assigned mold");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void heavy_press_blocked_product_skipped(GameTestHelper helper) {
        var state = twoMoldPress(helper);
        ItemStack ingot = new ItemStack(Items.IRON_INGOT);
        var rod = MetalPressRecipe.findRecipe(state.inventory.getStackInSlot(1), ingot, helper.getLevel()).value().output.get();
        for (int i = HeavyPressState.SLOT_OUT_START; i < HeavyPressState.SLOT_OUT_END; i++) {
            state.inventory.setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        state.inventory.setStackInSlot(HeavyPressState.SLOT_OUT_START, rod.copyWithCount(rod.getMaxStackSize() - rod.getCount()));
        state.inputView.insertItem(0, ingot.copyWithCount(8), false);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(state.activeJob != null && state.activeJob.stationMask == 2 && state.activeJob.parallel == 1
                            && state.inputView.getStackInSlot(0).getCount() == 7,
                    "Blocked plate output stalled rods or reserved too much space");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY)
    public static void heavy_press_old_inventory_upgrade(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        var old = new ItemStackHandler(28);
        old.setStackInSlot(10, new ItemStack(Items.IRON_INGOT, 3));
        old.setStackInSlot(27, new ItemStack(Items.GOLD_INGOT, 4));
        var tag = new CompoundTag();
        tag.put("inv", old.serializeNBT(reg));
        var job = new CompoundTag();
        job.putInt("moldSlot", 9);
        job.put("out", new ItemStack(Items.IRON_NUGGET).save(reg));
        tag.put("job", job);
        var state = new HeavyPressState(() -> {}, () -> {});
        state.readSaveNBT(tag, reg);
        helper.assertTrue(state.inventory.getSlots() == 38 && state.inputView.getStackInSlot(0).getCount() == 3
                        && state.outputView.getStackInSlot(8).getCount() == 4
                        && state.dedicatedViews[9].getStackInSlot(0).isEmpty()
                        && state.activeJob.stationMask == (1 << 9) && state.activeJob.outputs.getFirst().is(Items.IRON_NUGGET),
                "Legacy slots or pending job not preserved");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 80)
    public static void heavy_press_parallel_crafting(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "heavy_metal_press");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<HeavyPressState> master =
                (MultiblockBlockEntityMaster<HeavyPressState>) helper.getLevel().getBlockEntity(masterWorld);
        HeavyPressState state = master.getHelper().getState();
        state.energy.receiveLongEnergy(1_000_000L, false);

        Item plateMold = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveengineering", "mold_plate"));
        helper.assertTrue(plateMold != Items.AIR, "IE mold_plate missing");
        state.inventory.setStackInSlot(0, new ItemStack(plateMold));
        state.inventory.setStackInSlot(HeavyPressState.SLOT_IN_START, new ItemStack(Items.IRON_INGOT, 16));

        helper.runAfterDelay(60, () -> {
            int outCount = 0;
            for (int i = HeavyPressState.SLOT_OUT_START; i < HeavyPressState.SLOT_OUT_END; i++) {
                outCount += state.inventory.getStackInSlot(i).getCount();
            }
            helper.assertTrue(outCount > 0, "Expected pressed iron plates in output slots, got 0");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void universal_processor_mode_guard(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "universal_processor");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<UniversalProcessorState> master =
                (MultiblockBlockEntityMaster<UniversalProcessorState>) helper.getLevel().getBlockEntity(masterWorld);
        UniversalProcessorState state = master.getHelper().getState();

        helper.assertTrue(state.isCompletelyEmpty(), "Fresh processor must be empty");
        state.mode = ProcessorMode.MIXER;
        state.inventory.setStackInSlot(UniversalProcessorState.SLOT_IN_START, new ItemStack(Items.IRON_INGOT, 1));
        helper.assertFalse(state.isCompletelyEmpty(), "Processor with item must report non-empty");
        state.inventory.setStackInSlot(UniversalProcessorState.SLOT_IN_START, ItemStack.EMPTY);
        helper.assertTrue(state.isCompletelyEmpty(), "Emptied processor must allow mode switch");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void precision_assembler_forms_with_valid_state(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "precision_assembler");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<PrecisionAssemblerState> master =
                (MultiblockBlockEntityMaster<PrecisionAssemblerState>) helper.getLevel().getBlockEntity(masterWorld);
        PrecisionAssemblerState state = master.getHelper().getState();
        helper.assertTrue(state.energy.getLongMaxEnergyStored() > 0L, "PA energy buffer initialized");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void heavy_press_redstone_block_accepts_wall_lever(GameTestHelper helper) {
        placeAndForm(helper, "heavy_metal_press");
        BlockPos worldBase = worldOrigin(helper, HeavyPressStructure.INSTANCE, Rotation.NONE);
        BlockPos redstoneBlock = worldBase.offset(HeavyPressStructure.INSTANCE.redstonePos());
        verifyWallLever(helper, redstoneBlock, Direction.WEST);
        helper.succeed();
    }

    // Reuse each formed template before teardown. IE's BE coordinates and the actual
    // sided capabilities are independent checks on the renderer's local port data.
    private static void verifyFormedPorts(GameTestHelper helper, CtcMultiblockStructure s, BlockPos base, Rotation rot) {
        ServerLevel level = helper.getLevel();
        String machine = s.machineKey() + " " + rot;
        int ports = 0;
        for (BlockPos local : s.getBlueprint().keySet()) {
            BlockPos world = base.offset(local.rotate(rot));
            helper.assertTrue(level.getBlockEntity(world) instanceof IMultiblockBE<?> part
                            && local.equals(part.getHelper().getPositionInMB()),
                    machine + " incorrect part at " + local);
            CtcPartVisualRole role = s.getVisualRole(local);
            BlockState state = level.getBlockState(world);
            var collision = state.getCollisionShape(level, world);
            if (rot == Rotation.NONE) {
                helper.assertFalse(Shapes.joinIsNotEmpty(s.getShape(local), collision, BooleanOp.NOT_SAME),
                        machine + " blueprint / collision mismatch at " + local);
            }
            boolean control = role == CtcPartVisualRole.COMPARATOR_GAUGE || role == CtcPartVisualRole.REDSTONE_SWITCH;
            var capability = switch (role) {
                case PORT_INPUT_ITEM, PORT_OUTPUT_ITEM -> Capabilities.ItemHandler.BLOCK;
                case PORT_INPUT_FLUID, PORT_OUTPUT_FLUID, PORT_OUTPUT_GAS -> Capabilities.FluidHandler.BLOCK;
                case PORT_ENERGY_HV, CAP_PORT -> Capabilities.EnergyStorage.BLOCK;
                default -> null;
            };
            if (control || capability != null) {
                helper.assertTrue(Block.isShapeFullBlock(collision) && Block.isShapeFullBlock(state.getShape(level, world)),
                        machine + " incomplete port shape at " + local);
            }
            if (capability == null) continue;
            ports++;
            Direction face = rot.rotate(s.getVisualFacing(local));
            String label = machine + " " + role + " at " + local;
            helper.assertTrue(level.isEmptyBlock(world.relative(face)), label + " blocked on " + face);
            for (Direction side : Direction.values()) {
                boolean exposed = level.getCapability(capability, world, side) != null;
                helper.assertTrue(exposed == (side == face), label + " expected " + face + ", checked " + side);
            }
        }
        if (s instanceof HeavyPressStructure) {
            HeavyPressState press = pressState(helper, base.offset(s.masterPos().rotate(rot)));
            for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
                BlockPos pos = base.offset(HeavyPressStructure.DEDICATED_INPUTS.get(i).rotate(rot));
                var feed = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, rot.rotate(Direction.NORTH));
                helper.assertTrue(feed != null && feed.getSlots() == 1, "Missing rear feed " + i + " at " + pos);
                helper.assertTrue(feed.insertItem(0, new ItemStack(Items.IRON_INGOT, i + 1), false).isEmpty()
                                && feed.extractItem(0, 1, false).isEmpty()
                                && press.inventory.getStackInSlot(HeavyPressState.SLOT_DEDICATED_START + i).getCount() == i + 1,
                        "Wrong station mapping at " + pos + " for rear feed " + i);
            }
        }
        int expected = switch (s.machineKey()) {
            case "heavy_metal_press" -> 3 + HeavyPressState.MOLD_COUNT;
            case "precision_assembler" -> 4;
            case "universal_processor" -> 6;
            case "hv_capacitor_bank" -> 9;
            case "ore_processor" -> 15;
            default -> throw new IllegalArgumentException(machine);
        };
        helper.assertTrue(ports == expected, machine + " expected " + expected + " ports, got " + ports);
        helper.assertTrue(s.getVisualRole(s.comparatorPos()) == CtcPartVisualRole.COMPARATOR_GAUGE
                        && level.isEmptyBlock(base.offset(s.comparatorPos().rotate(rot))
                                .relative(rot.rotate(s.getVisualFacing(s.comparatorPos())))),
                machine + " missing or obstructed comparator");
        helper.assertTrue(s.getVisualRole(s.redstonePos()) == CtcPartVisualRole.REDSTONE_SWITCH,
                machine + " missing redstone panel");
        BlockPos controlPos = base.offset(s.redstonePos().rotate(rot));
        verifyWallLever(helper, controlPos, rot.rotate(s.getVisualFacing(s.redstonePos())));
        if (s instanceof HeavyPressStructure && rot != Rotation.NONE) {
            // The dedicated side-placement test already covers WEST without rotation.
            verifyWallLever(helper, controlPos, rot.rotate(Direction.WEST));
        }
    }

    private static void verifyWallLever(GameTestHelper helper, BlockPos redstoneBlock, Direction face) {
        BlockPos leverPos = redstoneBlock.relative(face);

        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        ItemStack lever = new ItemStack(Items.LEVER);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, lever);
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                redstoneBlock.getCenter(), face, redstoneBlock, true
        );
        lever.useOn(new net.minecraft.world.item.context.UseOnContext(
                helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, lever, hit
        ));

        BlockState state = helper.getLevel().getBlockState(leverPos);
        helper.assertTrue(state.is(Blocks.LEVER) && state.getValue(LeverBlock.FACE) == AttachFace.WALL
                        && state.getValue(LeverBlock.FACING) == face && state.canSurvive(helper.getLevel(), leverPos),
                "Expected wall lever on " + face + " of " + redstoneBlock + ", got " + state);
        helper.getLevel().removeBlock(leverPos, false);
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void ore_processor_compiles_routes(GameTestHelper helper) {
        if (!ModList.get().isLoaded("immersivegeology")) {
            helper.succeed();
            return;
        }
        var stats = OreProcessorRecipeCache.getStats();
        helper.assertTrue(stats.totalRoutes() > 0, "Expected compiled OreProcessor routes > 0, got " + stats.totalRoutes());
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 60)
    public static void geological_radar_places_and_ticks(GameTestHelper helper) {
        BlockPos localLower = new BlockPos(4, 1, 4);
        BlockPos worldLower = helper.absolutePos(localLower);
        BlockState lower = ModRegistry.GEOLOGICAL_RADAR_BLOCK.get().defaultBlockState()
                .setValue(GeologicalRadarBlock.FACING, Direction.SOUTH)
                .setValue(GeologicalRadarBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(GeologicalRadarBlock.HALF, DoubleBlockHalf.UPPER);
        helper.getLevel().setBlock(worldLower, lower, Block.UPDATE_ALL);
        helper.getLevel().setBlock(worldLower.above(), upper, Block.UPDATE_ALL);

        BlockEntity be = helper.getLevel().getBlockEntity(worldLower);
        helper.assertTrue(be instanceof GeologicalRadarBlockEntity, "Radar BE missing");
        GeologicalRadarBlockEntity radar = (GeologicalRadarBlockEntity) be;
        radar.setEnergyStored(100_000);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(radar.getEnergyStored() <= 100_000, "Radar ticks cleanly");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void geological_radar_upper_has_no_be(GameTestHelper helper) {
        BlockPos localLower = new BlockPos(5, 1, 5);
        BlockPos worldLower = helper.absolutePos(localLower);
        BlockState lower = ModRegistry.GEOLOGICAL_RADAR_BLOCK.get().defaultBlockState()
                .setValue(GeologicalRadarBlock.FACING, Direction.NORTH)
                .setValue(GeologicalRadarBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(GeologicalRadarBlock.HALF, DoubleBlockHalf.UPPER);
        helper.getLevel().setBlock(worldLower, lower, Block.UPDATE_ALL);
        helper.getLevel().setBlock(worldLower.above(), upper, Block.UPDATE_ALL);

        helper.assertTrue(helper.getLevel().getBlockEntity(worldLower) instanceof GeologicalRadarBlockEntity,
                "Radar lower half must have GeologicalRadarBlockEntity");
        helper.assertTrue(helper.getLevel().getBlockEntity(worldLower.above()) == null,
                "Radar upper half must NOT create a BlockEntity");
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 60)
    public static void hv_capacitor_flow_decay_and_nbt_roundtrip(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "hv_capacitor_bank");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<HvCapacitorState> master =
                (MultiblockBlockEntityMaster<HvCapacitorState>) helper.getLevel().getBlockEntity(masterWorld);
        HvCapacitorState state = master.getHelper().getState();

        long overIntMax = (long) Integer.MAX_VALUE + 250_000_000L;
        state.energy.receiveLongEnergy(overIntMax, false);
        state.cyclePort(0); // INPUT -> OUTPUT
        state.cyclePort(2); // INPUT -> OUTPUT
        state.cyclePort(2); // OUTPUT -> NONE

        // Flow window rises on tick 1, then decays back to 0 after 20 idle ticks and flags dirtySync
        boolean rose = state.energy.tickFlowWindow();
        helper.assertTrue(rose && state.energy.getAvgNetFePerTick() > 0L,
                "Expected positive avg net FE/t after large receive, got " + state.energy.getAvgNetFePerTick());
        boolean sawDecayChange = false;
        for (int i = 0; i < 25; i++) {
            if (state.energy.tickFlowWindow()) {
                sawDecayChange = true;
            }
        }
        helper.assertTrue(sawDecayChange && state.energy.getAvgNetFePerTick() == 0L,
                "Expected avg net FE/t to decay to 0, got " + state.energy.getAvgNetFePerTick());

        // Save/Load NBT roundtrip preserves 64-bit energy & custom port configs
        var reg = helper.getLevel().registryAccess();
        net.minecraft.nbt.CompoundTag saved = new net.minecraft.nbt.CompoundTag();
        state.writeSaveNBT(saved, reg);
        HvCapacitorState restored = new HvCapacitorState(() -> {}, () -> {});
        restored.readSaveNBT(saved, reg);
        helper.assertTrue(restored.energy.getLongEnergyStored() == overIntMax,
                "NBT roundtrip lost 64-bit energy: " + restored.energy.getLongEnergyStored());
        helper.assertTrue(restored.portConfigs[0] == IOSideConfig.OUTPUT && restored.portConfigs[2] == IOSideConfig.NONE,
                "NBT roundtrip lost custom port configs: " + restored.portSummaryDebug());
        helper.succeed();
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 120)
    public static void heavy_press_output_full_recovery(GameTestHelper helper) {
        BlockPos masterWorld = placeAndForm(helper, "heavy_metal_press");
        @SuppressWarnings("unchecked")
        MultiblockBlockEntityMaster<HeavyPressState> master =
                (MultiblockBlockEntityMaster<HeavyPressState>) helper.getLevel().getBlockEntity(masterWorld);
        HeavyPressState state = master.getHelper().getState();
        state.energy.receiveLongEnergy(1_000_000L, false);

        Item plateMold = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveengineering", "mold_plate"));
        helper.assertTrue(plateMold != Items.AIR, "IE mold_plate missing");
        state.inventory.setStackInSlot(0, new ItemStack(plateMold));
        state.inventory.setStackInSlot(HeavyPressState.SLOT_IN_START, new ItemStack(Items.IRON_INGOT, 16));
        for (int i = HeavyPressState.SLOT_OUT_START; i < HeavyPressState.SLOT_OUT_END; i++) {
            state.inventory.setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
        }

        helper.runAfterDelay(15, () -> {
            helper.assertTrue(state.status == HeavyPressState.Status.OUTPUT_FULL,
                    "Expected OUTPUT_FULL when outputs are full, got " + state.status);
            for (int i = HeavyPressState.SLOT_OUT_START; i < HeavyPressState.SLOT_OUT_END; i++) {
                state.inventory.setStackInSlot(i, ItemStack.EMPTY);
            }
            helper.runAfterDelay(60, () -> {
                int outCount = 0;
                for (int i = HeavyPressState.SLOT_OUT_START; i < HeavyPressState.SLOT_OUT_END; i++) {
                    outCount += state.inventory.getStackInSlot(i).getCount();
                }
                helper.assertTrue(outCount > 0, "Expected Heavy Press to recover from OUTPUT_FULL and produce plates");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = CrustToCosmosCompanion.MODID, template = EMPTY, timeoutTicks = 40)
    public static void ore_processor_state_roundtrip(GameTestHelper helper) {
        if (!ModList.get().isLoaded("immersivegeology")) {
            helper.succeed();
            return;
        }
        // Verify NBT roundtrip of OreProcessorState
        OreProcessorState state = new OreProcessorState(() -> {}, () -> {});
        state.energy.receiveLongEnergy(55_000_000L, false);
        state.voidWasteFluids = false;
        state.voidOverflowByproducts = true;
        state.autoExport = false;
        var reg = helper.getLevel().registryAccess();
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        state.writeSaveNBT(tag, reg);
        OreProcessorState restored = new OreProcessorState(() -> {}, () -> {});
        restored.readSaveNBT(tag, reg);
        helper.assertTrue(restored.energy.getLongEnergyStored() == 55_000_000L, "OP NBT lost energy");
        helper.assertTrue(!restored.voidWasteFluids && restored.voidOverflowByproducts && !restored.autoExport,
                "OP NBT lost toggle flags");
        helper.succeed();
    }
}
