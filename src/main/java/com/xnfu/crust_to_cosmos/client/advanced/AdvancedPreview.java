package com.xnfu.crust_to_cosmos.client.advanced;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.NeoForgeRenderTypes;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.xnfu.crust_to_cosmos.client.advanced.AdvancedClientInit.label;

/** One local, disposable projection. All positions, including required air, follow server formation. */
public final class AdvancedPreview {
    private static final int RANGE = 48;
    private static final int REFRESH_TICKS = 4;
    private static AdvancedPreview active;

    private enum Status { EMPTY, BUILT, MISSING, WRONG }

    private static final class Cell {
        final BlockPos pos;
        final BlockState expected;
        Status status;

        Cell(BlockPos pos, BlockState expected) {
            this.pos = pos;
            this.expected = expected;
        }

        Status check(BlockState actual) {
            if (expected.isAir()) return actual.isAir() ? Status.EMPTY : Status.WRONG;
            if (actual.isAir()) return Status.MISSING;
            return actual.is(expected.getBlock()) && !actual.hasBlockEntity() ? Status.BUILT : Status.WRONG;
        }
    }

    private final AdvancedMachine machine;
    private final ClientLevel level;
    private final BlockPos anchor, origin, end;
    private final Component heading;
    private final AABB bounds;
    private final Map<BlockPos, Cell> cells = new HashMap<>();
    private final List<Cell> layer = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();
    private final Map<BlockState, List<BakedQuad>> models = new HashMap<>();
    private Component progress;
    private int nextRefresh;
    private Cell target;

    static void init(IEventBus bus) {
        bus.addListener((ModelEvent.BakingCompleted event) -> {
            if (active != null) active.models.clear();
        });
        NeoForge.EVENT_BUS.addListener(AdvancedPreview::tick);
        NeoForge.EVENT_BUS.addListener(AdvancedPreview::render);
        NeoForge.EVENT_BUS.addListener(AdvancedPreview::hud);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> active = null);
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide() && active != null && event.getLevel() == active.level) active = null;
        });
    }

    public static void toggle(AdvancedMachine machine, BlockPos anchor, Direction front) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (active != null && active.level == mc.level && active.anchor.equals(anchor) && active.machine == machine) {
            active = null;
            mc.player.displayClientMessage(Component.translatable("message.crust_to_cosmos.advanced.preview_off"), true);
            return;
        }
        var direction = label("direction." + front.getName());
        var preview = new AdvancedPreview(mc.level, machine, anchor.immutable(), front, direction);
        if (!preview.loaded()) {
            mc.player.displayClientMessage(Component.translatable("message.crust_to_cosmos.advanced.unloaded"), true);
            return;
        }
        preview.refresh();
        active = preview;
        mc.player.displayClientMessage(Component.translatable("message.crust_to_cosmos.advanced.preview_on", direction), true);
    }

    private AdvancedPreview(ClientLevel level, AdvancedMachine machine, BlockPos anchor, Direction front, Component direction) {
        this.machine = machine;
        this.level = level;
        this.anchor = anchor;
        heading = machine.title().copy().append("  ·  ").append(direction);
        var layout = machine.layout;
        var rotation = AdvancedMachine.rotation(front);
        BlockPos last = new BlockPos(layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1);
        BlockPos a = layout.world(anchor, BlockPos.ZERO, rotation);
        BlockPos b = layout.world(anchor, last, rotation);
        origin = new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()));
        end = new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()));
        bounds = AABB.encapsulatingFullBlocks(origin, end);
        for (BlockPos local : BlockPos.betweenClosed(BlockPos.ZERO, last)) {
            BlockPos pos = layout.world(anchor, local.immutable(), rotation);
            cells.put(pos, new Cell(pos, layout.getTemplateState(local)));
        }
    }

    private boolean loaded() {
        if (level.isOutsideBuildHeight(origin) || level.isOutsideBuildHeight(end)) return false;
        // ClientLevel.hasChunk always returns true in 1.21.1. Never read a placeholder EmptyLevelChunk.
        for (int x = origin.getX() >> 4; x <= end.getX() >> 4; x++)
            for (int z = origin.getZ() >> 4; z <= end.getZ() >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return level.getBlockState(anchor).getBlock().asItem() == machine.controller();
    }

    private static void tick(ClientTickEvent.Post event) {
        var p = active;
        if (p == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level != p.level || mc.player == null || !mc.player.isAlive()
                || !p.anchor.closerToCenterThan(mc.player.position(), RANGE) || !p.loaded()) {
            active = null;
        } else if (--p.nextRefresh <= 0) {
            p.refresh();
        }
    }

    private void refresh() {
        nextRefresh = REFRESH_TICKS;
        boolean changed = false;
        int built = 0, missing = 0, wrong = 0, lowest = Integer.MAX_VALUE;
        for (Cell cell : cells.values()) {
            Status status = cell.check(level.getBlockState(cell.pos));
            changed |= status != cell.status;
            cell.status = status;
            switch (status) {
                case BUILT -> built++;
                case MISSING -> {
                    missing++;
                    lowest = Math.min(lowest, cell.pos.getY());
                }
                case WRONG -> wrong++;
            }
        }
        if (!changed) return;
        progress = label("built", built, machine.layout.getBlueprint().size()).copy().withStyle(ChatFormatting.GREEN)
                .append("   ").append(label("missing", missing).copy().withStyle(ChatFormatting.AQUA))
                .append("   ").append(label("wrong", wrong).copy().withStyle(ChatFormatting.RED));
        layer.clear();
        edges.clear();
        var future = shape();
        var errors = shape();
        for (Cell cell : cells.values()) {
            if (cell.status == Status.MISSING && cell.pos.getY() == lowest) {
                layer.add(cell);
            } else if (cell.status == Status.MISSING || cell.status == Status.WRONG) {
                BlockPos d = cell.pos.subtract(origin);
                (cell.status == Status.WRONG ? errors : future).fill(d.getX(), d.getY(), d.getZ());
            }
        }
        contour(future, 0x5261DEF1);
        contour(errors, 0xFFFF5147);
    }

    private BitSetDiscreteVoxelShape shape() {
        return new BitSetDiscreteVoxelShape(end.getX() - origin.getX() + 1, machine.layout.sizeY(),
                end.getZ() - origin.getZ() + 1);
    }

    // Merge adjacent cells into long, exposed edges once per change. Avoid a wire cube per future block.
    private void contour(BitSetDiscreteVoxelShape shape, int color) {
        shape.forAllEdges((x, y, z, x2, y2, z2) -> edges.add(new Edge(x, y, z, x2, y2, z2, color)), true);
    }

    private record Edge(int x, int y, int z, int x2, int y2, int z2, int color) {
        void draw(PoseStack.Pose pose, VertexConsumer lines) {
            int dx = Integer.signum(x2 - x), dy = Integer.signum(y2 - y), dz = Integer.signum(z2 - z);
            lines.addVertex(pose, x, y, z).setColor(color).setNormal(pose, dx, dy, dz);
            lines.addVertex(pose, x2, y2, z2).setColor(color).setNormal(pose, dx, dy, dz);
        }
    }

    private Cell aim(Minecraft mc, float partialTick) {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            Cell clicked = cells.get(hit.getBlockPos());
            if (clicked != null && clicked.status == Status.WRONG) return clicked;
            // The near side of the actual support is the vanilla placement position.
            Cell placement = cells.get(hit.getBlockPos().relative(hit.getDirection()));
            if (placement != null && placement.status == Status.MISSING) return placement;
            if (clicked != null && clicked.status == Status.BUILT) return clicked;
        }
        // A ghost has no hitbox. Trace only along the crosshair, ending at any real obstruction.
        var start = mc.player.getEyePosition(partialTick);
        Vec3 stop;
        if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS) {
            stop = mc.hitResult.getLocation();
        } else {
            var far = start.add(mc.player.getViewVector(partialTick).scale(16));
            if (!bounds.contains(start) && bounds.clip(start, far).isEmpty()) return null;
            // A vanilla miss covers only interaction range. ClientLevel.clip reads the local chunk cache.
            stop = level.clip(new ClipContext(start, far, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, mc.player)).getLocation();
        }
        return BlockGetter.traverseBlocks(start, stop, cells, (map, pos) -> {
            var cell = map.get(pos);
            return cell != null && cell.status != Status.EMPTY ? cell : null;
        }, map -> null);
    }

    private static void render(RenderLevelStageEvent event) {
        if (active == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var p = active;
        var mc = Minecraft.getInstance();
        p.target = null;
        if (mc.level != p.level || mc.player == null || !event.getFrustum().isVisible(p.bounds)) return;
        var camera = event.getCamera().getPosition();
        if (!p.anchor.closerToCenterThan(camera, RANGE)) return;
        p.target = p.aim(mc, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(p.origin.getX() - camera.x, p.origin.getY() - camera.y, p.origin.getZ() - camera.z);
        var buffers = mc.renderBuffers().bufferSource();
        var lines = buffers.getBuffer(RenderType.lines());
        for (Edge edge : p.edges) edge.draw(pose.last(), lines);
        for (Cell cell : p.layer) {
            if (cell != p.target) {
                boolean held = mc.player.getMainHandItem().is(cell.expected.getBlock().asItem());
                p.box(pose, lines, cell, held ? 0xD1FFCF65 : 0x6961DEF1);
            }
        }
        if (p.target != null) {
            p.box(pose, lines, p.target, switch (p.target.status) {
                case BUILT -> 0xFF63FF85;
                case WRONG -> 0xFFFF5147;
                default -> 0xFFFFFFFF;
            });
        }
        buffers.endBatch(RenderType.lines());

        var type = NeoForgeRenderTypes.TRANSLUCENT_ON_PARTICLES_TARGET.get();
        var faces = buffers.getBuffer(type);
        for (Cell cell : p.layer) {
            if (cell != p.target) {
                boolean held = mc.player.getMainHandItem().is(cell.expected.getBlock().asItem());
                p.ghost(pose, faces, cell, held ? 0.60f : 0.33f);
            }
        }
        if (p.target != null && p.target.status == Status.MISSING) p.ghost(pose, faces, p.target, 0.80f);
        buffers.endBatch(type);
        pose.popPose();
    }

    private void box(PoseStack pose, VertexConsumer lines, Cell cell, int argb) {
        int x = cell.pos.getX() - origin.getX(), y = cell.pos.getY() - origin.getY(), z = cell.pos.getZ() - origin.getZ();
        double inset = cell == target ? -0.005 : 0.022;
        LevelRenderer.renderLineBox(pose, lines, x + inset, y + inset, z + inset, x + 1 - inset, y + 1 - inset,
                z + 1 - inset, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f,
                (argb >>> 24) / 255f);
    }

    private void ghost(PoseStack pose, VertexConsumer faces, Cell cell, float alpha) {
        pose.pushPose();
        pose.translate(cell.pos.getX() - origin.getX() + 0.023, cell.pos.getY() - origin.getY() + 0.023,
                cell.pos.getZ() - origin.getZ() + 0.023);
        pose.scale(0.954f, 0.954f, 0.954f);
        for (var quad : models.computeIfAbsent(cell.expected, AdvancedPreview::bake)) {
            float shade = level.getShade(quad.getDirection(), true);
            faces.putBulkData(pose.last(), quad, shade * 0.78f, shade, shade, alpha,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
    }

    private static List<BakedQuad> bake(BlockState state) {
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var random = RandomSource.create(42);
        List<BakedQuad> quads = new ArrayList<>(6);
        for (Direction face : Direction.values()) {
            quads.addAll(model.getQuads(state, face, random, ModelData.EMPTY, null));
        }
        quads.addAll(model.getQuads(state, null, random, ModelData.EMPTY, null));
        return quads;
    }

    private static void hud(RenderGuiEvent.Post event) {
        var p = active;
        if (p == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level != p.level || mc.player == null || mc.options.hideGui || mc.screen != null
                || mc.getDebugOverlay().showDebugScreen()) return;
        var g = event.getGuiGraphics();
        var font = mc.font;
        var title = p.heading.copy();
        if (!p.layer.isEmpty()) {
            title.append("  ").append(label("layer", p.layer.getFirst().pos.getY() - p.origin.getY() + 1,
                    p.machine.layout.sizeY()));
        }
        Cell cell = p.target;
        var detail = Component.empty();
        if (cell != null) {
            detail.append(cell.expected.isAir() ? label("air") : cell.expected.getBlock().getName())
                    .append("  ").append(cell.pos.toShortString());
        }
        int width = Math.max(Math.max(font.width(title), font.width(p.progress)), font.width(detail)) + 14;
        int bottom = cell == null ? 34 : 46;
        g.fill(6, 6, 6 + width, bottom, 0xCC142129);
        g.fill(6, 6, 8, bottom, 0xFF65F8F1);
        g.drawString(font, title, 13, 11, 0xFFEAF4F6, false);
        g.drawString(font, p.progress, 13, 23, 0xFFFFFFFF, false);
        if (cell != null) {
            int color = switch (cell.status) {
                case BUILT -> 0xFF63FF85;
                case WRONG -> 0xFFFF8378;
                default -> 0xFF65F8F1;
            };
            g.drawString(font, detail, 13, 35, color, false);
        }
    }
}
