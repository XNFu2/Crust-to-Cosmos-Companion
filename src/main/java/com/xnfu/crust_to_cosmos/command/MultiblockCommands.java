package com.xnfu.crust_to_cosmos.command;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcTemplateMultiblock;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * OP debug subcommand mounted under {@code /ctc multiblock}:
 * <ul>
 *   <li>{@code /ctc multiblock list}</li>
 *   <li>{@code /ctc multiblock build <id> [rotation] [form]}</li>
 * </ul>
 * Places the exact multiblock NBT template in front of the caller as pure unformed blocks
 * by default (pass {@code true} for {@code form} to immediately trigger outside-face forming).
 */
public final class MultiblockCommands {
    private MultiblockCommands() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildNode() {
        return Commands.literal("multiblock")
                .then(Commands.literal("list")
                        .executes(ctx -> executeList(ctx.getSource())))
                .then(Commands.literal("build")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> suggestIds(b))
                                .executes(ctx -> executeBuild(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "id"), "none", false))
                                .then(Commands.argument("rotation", StringArgumentType.word())
                                        .suggests((ctx, b) -> suggestRotations(b))
                                        .executes(ctx -> executeBuild(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "rotation"),
                                                false))
                                        .then(Commands.argument("form", BoolArgumentType.bool())
                                                .executes(ctx -> executeBuild(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        StringArgumentType.getString(ctx, "rotation"),
                                                        BoolArgumentType.getBool(ctx, "form")))))));
    }

    private static CompletableFuture<Suggestions> suggestIds(SuggestionsBuilder builder) {
        for (CtcMultiblockStructure s : CtcStructureRegistry.all()) {
            builder.suggest(s.machineKey());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRotations(SuggestionsBuilder builder) {
        builder.suggest("none");
        builder.suggest("clockwise_90");
        builder.suggest("clockwise_180");
        builder.suggest("counterclockwise_90");
        return builder.buildFuture();
    }

    private static Rotation parseRotation(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "cw90", "90", "clockwise_90" -> Rotation.CLOCKWISE_90;
            case "cw180", "180", "clockwise_180" -> Rotation.CLOCKWISE_180;
            case "ccw90", "270", "counterclockwise_90" -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static Direction outsideFrontSideFor(Rotation rot) {
        // Unrotated template front faces SOUTH (+Z). Rotate SOUTH to find the outward hammer side.
        return rot.rotate(Direction.SOUTH);
    }

    private static int executeList(CommandSourceStack source) {
        var all = CtcStructureRegistry.all();
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.multiblock.list_header", all.size()
        ).withStyle(ChatFormatting.AQUA), false);
        for (CtcMultiblockStructure s : all) {
            source.sendSuccess(() -> Component.literal(" - " + s.machineKey()
                    + " (" + s.sizeX() + "x" + s.sizeY() + "x" + s.sizeZ()
                    + ", trigger=" + s.triggerPos().toShortString() + ")")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return all.size();
    }

    private static int executeBuild(CommandSourceStack source, String id, String rotStr, boolean form) {
        CtcMultiblockStructure structure = CtcStructureRegistry.get(id);
        if (structure == null) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.multiblock.unknown", id));
            return 0;
        }
        ServerLevel level = source.getLevel();
        Rotation rotation = parseRotation(rotStr);
        ResourceLocation templateId = ResourceLocation.fromNamespaceAndPath(
                CrustToCosmosCompanion.MODID, "multiblocks/" + id);
        StructureTemplate template = level.getStructureManager().get(templateId).orElse(null);
        if (template == null) {
            source.sendFailure(Component.translatable("command.crust_to_cosmos.multiblock.no_template", templateId.toString()));
            return 0;
        }

        BlockPos base = BlockPos.containing(source.getPosition()).offset(2, 0, 2);
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        template.placeInWorld(level, base, base, settings, level.random, Block.UPDATE_ALL);

        BlockPos triggerWorld = base.offset(StructureTemplate.calculateRelativePosition(settings, structure.triggerPos()));
        Direction hammerSide = outsideFrontSideFor(rotation);

        boolean formed = false;
        if (form) {
            ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
            if (structure instanceof AdvancedMachine.Layout) {
                for (var machine : AdvancedMachine.values()) {
                    if (machine.layout == structure) formed = machine.form(level, triggerWorld, hammerSide, player);
                }
            } else {
                formed = Legacy.form(templateId, level, triggerWorld, hammerSide, player);
            }
        }

        boolean finalFormed = formed;
        source.sendSuccess(() -> Component.translatable(
                "command.crust_to_cosmos.multiblock.build_success",
                id,
                base.toShortString(),
                rotation.getSerializedName(),
                finalFormed ? "formed" : (form ? "unformed" : "placed"),
                triggerWorld.toShortString(),
                hammerSide.getName()
        ).withStyle(finalFormed || !form ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true);
        return Command.SINGLE_SUCCESS;
    }

    // Keep the optional legacy API out of the command class verifier on standalone installations.
    private static final class Legacy {
        static boolean form(ResourceLocation templateId, ServerLevel level, BlockPos trigger,
                            Direction front, ServerPlayer player) {
            for (MultiblockHandler.IMultiblock mb : MultiblockHandler.getMultiblocks()) {
                if (mb instanceof CtcTemplateMultiblock ctc && ctc.getTemplateLocation().equals(templateId)) {
                    return ctc.createStructure(level, trigger, front, player);
                }
            }
            return false;
        }
    }
}
