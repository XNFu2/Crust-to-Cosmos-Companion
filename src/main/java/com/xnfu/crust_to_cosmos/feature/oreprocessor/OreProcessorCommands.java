package com.xnfu.crust_to_cosmos.feature.oreprocessor;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreRouteCompiler;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;

/**
 * OP debug subcommands mounted under {@code /ctc oreprocessor}:
 * stats | dump [mineral] | recompile
 */
public final class OreProcessorCommands {
    private OreProcessorCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildNode() {
        return Commands.literal("oreprocessor")
                .then(Commands.literal("stats")
                        .executes(ctx -> executeStats(ctx.getSource())))
                .then(Commands.literal("dump")
                        .executes(ctx -> executeDump(ctx.getSource(), null))
                        .then(Commands.argument("mineral", StringArgumentType.word())
                                .executes(ctx -> executeDump(ctx.getSource(), StringArgumentType.getString(ctx, "mineral")))))
                .then(Commands.literal("recompile")
                        .executes(ctx -> executeRecompile(ctx.getSource())));
    }

    private static int executeStats(CommandSourceStack source) {
        OreRouteCompiler.CompilationStats s = OreProcessorRecipeCache.getStats();
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.oreprocessor.stats",
                s.totalRoutes(),
                s.mineralCount(),
                s.scannedRecipes(),
                s.skippedRecipes(),
                s.blacklistHits(),
                s.overrideRoutes(),
                s.moltenMetalCount(),
                s.compileTimeMs()
        ).withStyle(ChatFormatting.AQUA), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int executeDump(CommandSourceStack source, String mineralFilter) {
        MinecraftServer server = source.getServer();
        try {
            Path file = OreProcessorRecipeCache.dumpToFile(server, mineralFilter);
            String rel = formatRelativePath(server, file);
            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.oreprocessor.dump_success",
                    rel
            ).withStyle(ChatFormatting.GREEN), true);
            return Command.SINGLE_SUCCESS;
        } catch (Exception e) {
            CrustToCosmosCompanion.LOGGER.error("[OreProcessor] Failed to dump routes", e);
            source.sendFailure(Component.translatable(
                    "command.crust_to_cosmos.oreprocessor.dump_failed",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()
            ));
            return 0;
        }
    }

    private static int executeRecompile(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        OreRouteCompiler.CompilationStats s = OreProcessorRecipeCache.compileServer(server);
        ModNetwork.sendOreProcessorRoutesToAll(server, OreProcessorRecipeCache.getAllRoutes());
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.oreprocessor.recompile_success",
                s.totalRoutes(),
                s.mineralCount(),
                s.compileTimeMs()
        ).withStyle(ChatFormatting.GREEN), true);
        return Command.SINGLE_SUCCESS;
    }

    private static String formatRelativePath(MinecraftServer server, Path path) {
        try {
            return server.getServerDirectory().toAbsolutePath().normalize()
                    .relativize(path.toAbsolutePath().normalize())
                    .toString().replace('\\', '/');
        } catch (IllegalArgumentException ignored) {
            return path.toAbsolutePath().normalize().toString().replace('\\', '/');
        }
    }
}
