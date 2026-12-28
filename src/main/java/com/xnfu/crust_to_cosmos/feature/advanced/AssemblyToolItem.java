package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedAssembly.message;

/** Places ordinary components. The player still confirms formation separately on the controller. */
final class AssemblyToolItem extends Item {
    AssemblyToolItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flags) {
        text.add(Component.translatable("item.crust_to_cosmos.assembly_tool.use").withStyle(ChatFormatting.AQUA));
        text.add(Component.translatable("item.crust_to_cosmos.assembly_tool.preview").withStyle(ChatFormatting.GRAY));
        text.add(Component.translatable("item.crust_to_cosmos.assembly_tool.confirm").withStyle(ChatFormatting.GRAY));
    }

    // Run before the controller's default action and outside ItemStack.useOn's batch snapshot.
    // A cancelled batch would restore the tool but not the separate stacks of components.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || !(level.getBlockState(pos).getBlock() instanceof AdvancedControllerBlock controller)) {
            return InteractionResult.PASS;
        }
        return controller.interact(level, pos, player, context.getClickedFace(), true);
    }

    static void build(Level level, AdvancedMachine machine, BlockPos anchor, Direction front, Player player) {
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots) return;
        var layout = machine.layout;
        var cells = new ArrayList<AdvancedAssembly.Cell>(layout.getBlueprint().size());
        if (!AdvancedAssembly.inspect(level, machine, anchor, front, player, true, cells)) return;
        cells.removeIf(cell -> !cell.original().isAir());
        cells.sort(Comparator.comparingInt(cell -> cell.local().getY()));

        int placed = 0;
        Block firstMissing = null;
        for (var cell : cells) {
            BlockState state = layout.getTemplateState(cell.local());
            ItemStack material = state.getBlock().asItem().getDefaultInstance();
            if (!player.getAbilities().instabuild && player.getInventory().findSlotMatchingItem(material) < 0) {
                if (firstMissing == null) firstMissing = state.getBlock();
                continue;
            }
            if (!place(level, player, cell, state, material)) {
                message(player, "denied", cell.pos().toShortString());
                return;
            }
            placed++;
        }
        if (firstMissing == null) message(player, "ready", placed);
        else message(player, "partial", placed, cells.size() - placed, firstMissing.getName());
    }

    private static boolean place(Level level, Player player, AdvancedAssembly.Cell cell, BlockState state,
                                 ItemStack material) {
        BlockPos pos = cell.pos();
        if (level.getBlockState(pos) != cell.original()
                || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, material)
                || !level.isUnobstructed(state, pos, CollisionContext.of(player))) return false;

        // The templates use only inert, full-cube construction blocks. Defer neighbor updates
        // until the per-position protection event accepts this placement.
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        var before = BlockSnapshot.create(level.dimension(), level, pos, flags);
        if (!level.setBlock(pos, state, flags)) return false;
        boolean accepted = false;
        try {
            if (EventHooks.onBlockPlace(player, before, Direction.UP) || level.getBlockState(pos) != state) return false;
            if (!player.getAbilities().instabuild) {
                // Listeners may have changed the inventory. Debit only a fresh exact match.
                var inventory = player.getInventory();
                int slot = inventory.findSlotMatchingItem(material);
                if (slot < 0) return false;
                inventory.removeItem(slot, 1);
                inventory.setChanged();
            }
            accepted = true;
        } finally {
            if (!accepted && level.getBlockState(pos) == state) before.restore();
        }
        level.updateNeighborsAt(pos, state.getBlock());
        state.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        return true;
    }
}
