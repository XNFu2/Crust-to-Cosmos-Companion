package com.xnfu.crust_to_cosmos.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.AllDimensionsDumpResult;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpModels.DimensionDumpResult;
import com.xnfu.crust_to_cosmos.command.worldgen.WorldgenDumpService;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.OreProcessorCommands;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.file.Path;

public final class CtcCommands {
    private CtcCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
                Commands.literal("ctc")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("dump")
                                .then(Commands.literal("worldgen")
                                        .then(Commands.literal("all")
                                                .executes(ctx -> executeDumpAll(ctx.getSource(), false))
                                                .then(Commands.argument("all_features", BoolArgumentType.bool())
                                                        .executes(ctx -> executeDumpAll(
                                                                ctx.getSource(),
                                                                BoolArgumentType.getBool(ctx, "all_features")))))
                                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                                .executes(ctx -> executeDumpSingle(
                                                        ctx.getSource(),
                                                        DimensionArgument.getDimension(ctx, "dimension"),
                                                        false))
                                                .then(Commands.argument("all_features", BoolArgumentType.bool())
                                                        .executes(ctx -> executeDumpSingle(
                                                                ctx.getSource(),
                                                                DimensionArgument.getDimension(ctx, "dimension"),
                                                                BoolArgumentType.getBool(ctx, "all_features")))))))
                        .then(VeinCommands.buildNode())
                        .then(OreProcessorCommands.buildNode())
                        .then(MultiblockCommands.buildNode())
        );
    }

    private static int executeDumpSingle(CommandSourceStack source, ServerLevel level, boolean allFeatures) {
        MinecraftServer server = source.getServer();
        long startNs = System.nanoTime();
        try {
            DimensionDumpResult result = WorldgenDumpService.dumpDimension(server, level, allFeatures);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            String relativePath = formatRelativePath(server, result.outputFile());

            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.dump.worldgen.single_success",
                    result.dimensionId(),
                    result.biomeCount(),
                    result.placedFeatureCount(),
                    result.oreBlockCount(),
                    result.suspectedOreBlockCount(),
                    result.parseErrorCount(),
                    elapsedMs,
                    relativePath
            ).withStyle(ChatFormatting.AQUA), true);

            if (result.voidDimension()) {
                source.sendSuccess(() -> Component.translatable(
                        "command.crust_to_cosmos.dump.worldgen.void_note",
                        result.dimensionId(),
                        result.voidReason() != null ? result.voidReason() : "void"
                ).withStyle(ChatFormatting.YELLOW), false);
            }

            CrustToCosmosCompanion.LOGGER.info(
                    "[CTC Worldgen Dump] Exported {} (biomes={}, features={}, ores={}, suspected={}, errors={}, {}ms) -> {}",
                    result.dimensionId(),
                    result.biomeCount(),
                    result.placedFeatureCount(),
                    result.oreBlockCount(),
                    result.suspectedOreBlockCount(),
                    result.parseErrorCount(),
                    elapsedMs,
                    result.outputFile()
            );
            return Command.SINGLE_SUCCESS;
        } catch (Exception e) {
            CrustToCosmosCompanion.LOGGER.error("[CTC Worldgen Dump] Failed to dump dimension {}", level.dimension().location(), e);
            source.sendFailure(Component.translatable(
                    "command.crust_to_cosmos.dump.worldgen.failed",
                    level.dimension().location().toString(),
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()
            ));
            return 0;
        }
    }

    private static int executeDumpAll(CommandSourceStack source, boolean allFeatures) {
        MinecraftServer server = source.getServer();
        long startNs = System.nanoTime();
        try {
            AllDimensionsDumpResult allResult = WorldgenDumpService.dumpAllDimensions(server, allFeatures);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            String relativeDir = formatRelativePath(server, allResult.outputDirectory());

            int totalOres = 0;
            int totalErrors = 0;
            for (DimensionDumpResult dim : allResult.dimensions()) {
                totalOres += dim.oreBlockCount();
                totalErrors += dim.parseErrorCount();
            }
            int finalTotalErrors = totalErrors;

            source.sendSuccess(() -> Component.translatable(
                    "command.crust_to_cosmos.dump.worldgen.all_header",
                    allResult.dimensions().size(),
                    finalTotalErrors,
                    elapsedMs,
                    relativeDir
            ).withStyle(ChatFormatting.AQUA), true);

            for (DimensionDumpResult dim : allResult.dimensions()) {
                if (dim.isFailed()) {
                    source.sendSuccess(() -> Component.translatable(
                            "command.crust_to_cosmos.dump.worldgen.all_entry_failed",
                            dim.dimensionId(),
                            dim.fatalError()
                    ).withStyle(ChatFormatting.RED), false);
                    continue;
                }
                ChatFormatting color = dim.voidDimension() ? ChatFormatting.GRAY : ChatFormatting.WHITE;
                String suffix = dim.voidDimension() ? " [VOID]" : "";
                source.sendSuccess(() -> Component.translatable(
                        "command.crust_to_cosmos.dump.worldgen.all_entry",
                        dim.dimensionId() + suffix,
                        dim.biomeCount(),
                        dim.placedFeatureCount(),
                        dim.oreBlockCount(),
                        dim.suspectedOreBlockCount(),
                        dim.parseErrorCount()
                ).withStyle(color), false);
            }

            CrustToCosmosCompanion.LOGGER.info(
                    "[CTC Worldgen Dump] Exported {} dimensions (sum_ores={}, errors={}, {}ms) -> {}",
                    allResult.dimensions().size(),
                    totalOres,
                    totalErrors,
                    elapsedMs,
                    allResult.outputDirectory()
            );
            return allResult.dimensions().size();
        } catch (Exception e) {
            CrustToCosmosCompanion.LOGGER.error("[CTC Worldgen Dump] Failed to dump all dimensions", e);
            source.sendFailure(Component.translatable(
                    "command.crust_to_cosmos.dump.worldgen.failed",
                    "all",
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()
            ));
            return 0;
        }
    }

    private static String formatRelativePath(MinecraftServer server, Path path) {
        try {
            Path rel = server.getServerDirectory().toAbsolutePath().normalize()
                    .relativize(path.toAbsolutePath().normalize());
            return rel.toString().replace('\\', '/');
        } catch (IllegalArgumentException ignored) {
            return path.toAbsolutePath().normalize().toString().replace('\\', '/');
        }
    }
}
