package com.xnfu.crust_to_cosmos.feature.veinmap;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xnfu.crust_to_cosmos.compat.ftbteams.FtbTeamsCompat;
import com.xnfu.crust_to_cosmos.compat.ie.IeCompat;
import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.compat.ip.IpCompat;
import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * OP debug subcommands mounted under /ctc veins (scan, list, clear).
 */
public final class VeinCommands {
    private static final int DEFAULT_SCAN_RADIUS = 4;
    private static final int MAX_SCAN_RADIUS = 16;

    private VeinCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildNode() {
        return Commands.literal("veins")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("scan")
                        .executes(ctx -> executeScan(ctx.getSource(), DEFAULT_SCAN_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_SCAN_RADIUS))
                                .executes(ctx -> executeScan(
                                        ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "radius")
                                ))))
                .then(Commands.literal("list")
                        .executes(ctx -> executeList(ctx.getSource(), ctx.getSource().getLevel()))
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(ctx -> executeList(
                                        ctx.getSource(),
                                        DimensionArgument.getDimension(ctx, "dimension")
                                ))))
                .then(Commands.literal("clear")
                        .executes(ctx -> executeClear(ctx.getSource(), ctx.getSource().getLevel()))
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(ctx -> executeClear(
                                        ctx.getSource(),
                                        DimensionArgument.getDimension(ctx, "dimension")
                                ))));
    }

    private static int executeScan(CommandSourceStack source, int radius) {
        if (!IgCompat.isLoaded() && !IeCompat.isLoaded() && !IpCompat.isLoaded()) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.veins.ig_not_loaded"));
            return 0;
        }
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.veins.player_only"));
            return 0;
        }

        ServerLevel level = player.serverLevel();
        ChunkPos center = new ChunkPos(player.blockPosition());
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.veins.scan_started",
                radius,
                level.dimension().location().toString()
        ).withStyle(ChatFormatting.YELLOW), false);

        // Scan IE virtual veins and IP fluid reservoirs synchronously (pure in-memory reads)
        List<InspectedDeposit> extraDeposits = new ArrayList<>();
        if (IeCompat.isLoaded()) {
            extraDeposits.addAll(IeCompat.scanVirtualVeins(level, center, radius));
        }
        if (IpCompat.isLoaded()) {
            extraDeposits.addAll(IpCompat.scanReservoirs(level, center, radius));
        }
        int extraFound = extraDeposits.size();
        int extraRecorded = extraDeposits.isEmpty()
                ? 0
                : VeinDiscoveryService.recordDeposits(player, level, extraDeposits, DiscoverySource.COMMAND);

        if (!IgCompat.isLoaded()) {
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.veins.scan_complete",
                    extraFound,
                    extraRecorded,
                    level.dimension().location().toString()
            ).withStyle(ChatFormatting.AQUA), true);
            return Command.SINGLE_SUCCESS;
        }

        IgCompat.scanDepositsAsync(level, center, radius, found -> {
            int igRecorded = VeinDiscoveryService.recordBatch(player, level, found, DiscoverySource.COMMAND);
            int totalFound = found.size() + extraFound;
            int totalRecorded = igRecorded + extraRecorded;
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.veins.scan_complete",
                    totalFound,
                    totalRecorded,
                    level.dimension().location().toString()
            ).withStyle(ChatFormatting.AQUA), true);
        });
        return Command.SINGLE_SUCCESS;
    }

    private static int executeList(CommandSourceStack source, ServerLevel targetLevel) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.veins.player_only"));
            return 0;
        }

        UUID ownerId = FtbTeamsCompat.resolveOwnerId(player);
        ResourceLocation dim = targetLevel.dimension().location();
        List<DiscoveredVein> veins = VeinSavedData.get(source.getServer()).getForOwnerAndDimension(ownerId, dim);
        if (veins.isEmpty()) {
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.veins.list_empty",
                    dim.toString()
            ).withStyle(ChatFormatting.GRAY), false);
            return Command.SINGLE_SUCCESS;
        }

        veins.sort(Comparator.comparingInt((DiscoveredVein v) -> v.key().category().ordinal())
                .thenComparing(v -> v.key().mineralId())
                .thenComparingInt(v -> v.key().centerChunkX())
                .thenComparingInt(v -> v.key().centerChunkZ()));

        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.veins.list_header",
                dim.toString(),
                veins.size()
        ).withStyle(ChatFormatting.AQUA), false);

        int limit = Math.min(veins.size(), 25);
        for (int i = 0; i < limit; i++) {
            DiscoveredVein v = veins.get(i);
            BlockPos pos = v.centerPos();
            Component status = Component.translatable(
                    v.depleted()
                            ? "veinmap.crust_to_cosmos.status.depleted"
                            : "veinmap.crust_to_cosmos.status.active"
            );
            Component gradeComp = Component.translatable(v.grade().getTranslationKey());
            Component catTag = Component.translatable(v.key().category().getShortTranslationKey());
            Component displayName = VeinDisplayHelper.getDisplayName(v);
            String amountText = switch (v.key().category()) {
                case IP_RESERVOIR -> v.isInfinite()
                        ? Component.translatable("veinmap.crust_to_cosmos.value.infinite").getString()
                        : VeinDisplayHelper.formatAmountCompact(v.amount()) + " mB";
                case IE_MINERAL -> v.capacity() > 0
                        ? (int) Math.round(v.amount() * 100.0D / v.capacity()) + "% (" + v.amount() + ")"
                        : Long.toString(v.amount());
                case IG_ORE -> Integer.toString(v.oreCount());
            };
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.veins.list_entry_typed",
                    catTag,
                    displayName,
                    pos.getX(), pos.getY(), pos.getZ(),
                    gradeComp,
                    amountText,
                    status
            ).withStyle(v.depleted() ? ChatFormatting.GRAY : ChatFormatting.WHITE), false);
        }
        if (veins.size() > limit) {
            int remaining = veins.size() - limit;
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.veins.list_more",
                    remaining
            ).withStyle(ChatFormatting.DARK_GRAY), false);
        }
        return veins.size();
    }

    private static int executeClear(CommandSourceStack source, ServerLevel targetLevel) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.veins.player_only"));
            return 0;
        }

        ResourceLocation dim = targetLevel.dimension().location();
        int removed = VeinDiscoveryService.clearDimension(player, dim);
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.veins.clear_success",
                removed,
                dim.toString()
        ).withStyle(ChatFormatting.GOLD), true);
        return removed;
    }
}
