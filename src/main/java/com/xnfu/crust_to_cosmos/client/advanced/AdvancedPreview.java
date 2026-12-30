package com.xnfu.crust_to_cosmos.client.advanced;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.xnfu.crust_to_cosmos.client.advanced.AdvancedClientInit.label;

/** One local, disposable projection. All positions, including required air, follow server formation. */
public final class AdvancedPreview {
    private static final int RANGE = 48;
    private static final int REFRESH_TICKS = 4;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final float[] BRIGHTNESS = {1, 1, 1, 1};
    private static final int FULL = LightTexture.FULL_BRIGHT;
    private static final int[] LIGHT = {FULL, FULL, FULL, FULL};
    private static AdvancedPreview active;

    private enum Status { EMPTY, BUILT, MISSING, WRONG }

    private static final class Cell {
        final BlockPos pos, local;
        int hiddenFaces;
        final BlockState expected;
        BlockState display, actual;
        boolean actualChanged, facesDirty = true;
        boolean bay, limited, retained;
        Status status;

        Cell(BlockPos pos, BlockPos local, BlockState expected) {
            this.local = local;
            this.pos = pos;
            this.expected = expected;
            this.display = expected;
        }

        Status check(AdvancedMachine.Layout layout, BlockState actual) {
            if (layout.getTemplateState(local).isAir()) return actual.isAir() ? Status.EMPTY : Status.WRONG;
            if (actual.isAir()) return Status.MISSING;
            return AdvancedSocket.fits(layout, local, actual) ? Status.BUILT : Status.WRONG;
        }
    }

    private final AdvancedMachine machine;
    private final ClientLevel level;
    private final BlockPos anchor, origin, end;
    private final Rotation rotation;
    private final Component heading;
    private final AABB bounds;
    // Template order makes excess modules deterministic across rotations and reloads.
    private final Map<BlockPos, Cell> cells = new LinkedHashMap<>();
    private final List<Cell> bays = new ArrayList<>(4);
    private final List<BlockState> placed = new ArrayList<>(4);
    private final BlockPos.MutableBlockPos lookup = new BlockPos.MutableBlockPos();
    private AdvancedMachine.Layout lastPlan;
    private Item lastItem;
    private boolean moduleLimit;
    private final List<Cell> ghosts = new ArrayList<>();
    private final List<Cell> errors = new ArrayList<>();
    private int priorityY;
    private final SurfaceView view;
    private final Map<Cell, Face[]> models = new HashMap<>();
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
        preview.refresh(mc.player.getMainHandItem());
        active = preview;
        mc.player.displayClientMessage(Component.translatable("message.crust_to_cosmos.advanced.preview_on", direction), true);
    }

    private AdvancedPreview(ClientLevel level, AdvancedMachine machine, BlockPos anchor, Direction front, Component direction) {
        this.machine = machine;
        this.level = level;
        this.view = new SurfaceView(level, this::projected);
        this.anchor = anchor;
        heading = machine.title().copy().append("  ·  ").append(direction);
        var layout = machine.layout;
        rotation = AdvancedMachine.rotation(front);
        BlockPos last = new BlockPos(layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1);
        BlockPos a = layout.world(anchor, BlockPos.ZERO, rotation);
        BlockPos b = layout.world(anchor, last, rotation);
        origin = new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()));
        end = new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()));
        bounds = AABB.encapsulatingFullBlocks(origin, end);
        for (BlockPos local : BlockPos.betweenClosed(BlockPos.ZERO, last)) {
            BlockPos key = local.immutable();
            BlockPos pos = layout.world(anchor, key, rotation);
            var cell = new Cell(pos, key, AdvancedSocket.preview(layout, key, rotation));
            cell.bay = AdvancedSocket.isBay(layout, key);
            if (cell.bay) bays.add(cell);
            cells.put(pos, cell);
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
        } else {
            var held = mc.player.getMainHandItem();
            if (--p.nextRefresh <= 0 || p.lastItem != held.getItem()) p.refresh(held);
        }
    }

    private void refresh(ItemStack held) {
        nextRefresh = REFRESH_TICKS;
        boolean worldChanged = false;
        for (Cell cell : cells.values()) {
            var actual = level.getBlockState(cell.pos);
            cell.actualChanged = actual != cell.actual;
            cell.actual = actual;
            worldChanged |= cell.actualChanged;
        }
        if (!worldChanged && lastItem == held.getItem()) return;
        lastItem = held.getItem();
        var plan = worldChanged ? AdvancedSocket.projectionLayout(machine, level, anchor, rotation) : lastPlan;
        boolean newPlan = plan != lastPlan;
        lastPlan = plan;
        placed.clear();
        // Count unchanged, valid installations first. Highlight a newly placed third module
        // even when its local position precedes both older ones in the template.
        for (var cell : bays) {
            cell.retained = cell.status == Status.BUILT && cell.actual == cell.display;
            if (cell.retained) placed.add(cell.display);
        }
        moduleLimit = false;
        boolean changed = false;
        int built = 0, missing = 0, wrong = 0, lowest = Integer.MAX_VALUE;
        for (Cell cell : cells.values()) {
            BlockState actual = cell.actual;
            // A different bay can change the module limit even if this one hasn't moved.
            Status status = newPlan || cell.actualChanged || cell.bay ? cell.check(plan, actual) : cell.status;
            var before = cell.display;
            if (!cell.bay) {
                // Only a complete older structure may display the older materials.
                cell.display = plan == machine.layout ? cell.expected : actual;
            }
            if (cell.bay && status == Status.BUILT && !cell.retained) {
                cell.display = actual;
                if (AdvancedSocket.fitsModules(placed, actual)) placed.add(actual);
                else {
                    status = Status.WRONG;
                    moduleLimit = true;
                }
            } else if (cell.bay && status == Status.WRONG) {
                cell.display = cell.expected;
            }
            // Placed states can change occlusion without changing their template match.
            if (cell.actualChanged || status != cell.status || before != cell.display) {
                if (cell.status != null) invalidateAround(cell.pos);
                changed = true;
            }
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
        // Each empty bay is an alternative placement. Never count other ghosts as installed.
        BlockState candidate = AdvancedSocket.accepts(held) && held.getItem() instanceof BlockItem item
                ? item.getBlock().defaultBlockState() : null;
        boolean limited = candidate != null && !AdvancedSocket.fitsModules(placed, candidate);
        for (var cell : bays) {
            cell.limited = cell.status == Status.MISSING && limited;
            moduleLimit |= cell.limited;
            if (cell.status != Status.MISSING) continue;
            BlockState display = cell.expected;
            if (candidate != null && !candidate.is(cell.expected.getBlock())) {
                var facing = BlockStateProperties.HORIZONTAL_FACING;
                display = candidate.setValue(facing, cell.expected.getValue(facing));
            }
            if (cell.display != display) {
                cell.display = display;
                invalidateAround(cell.pos);
                changed = true;
            }
        }
        if (!changed) return;
        progress = label("built", built, machine.layout.getBlueprint().size()).copy().withStyle(ChatFormatting.GREEN)
                .append("   ").append(label("missing", missing).copy().withStyle(ChatFormatting.AQUA))
                .append("   ").append(label("wrong", wrong).copy().withStyle(ChatFormatting.RED));
        int previousY = priorityY;
        priorityY = lowest;
        ghosts.clear();
        errors.clear();
        for (Cell cell : cells.values()) {
            if (cell.status == Status.WRONG) errors.add(cell);
            if (cell.status != Status.MISSING) continue;
            ghosts.add(cell);
            int y = cell.pos.getY();
            boolean priorityChanged = (y == previousY) != (y == priorityY);
            if (!cell.facesDirty && !priorityChanged) continue;
            cell.facesDirty = false;
            // Keep material boundaries visible through the shell, including metal behind glass.
            // Only suppress shared cull faces within a continuous run of identical ghost blocks.
            cell.hiddenFaces = 0;
            for (Direction side : DIRECTIONS) {
                // The working surface must remain legible when looking down through a stack.
                if (side == Direction.UP && cell.pos.getY() == priorityY) continue;
                var adjacent = cells.get(lookup.setWithOffset(cell.pos,
                        side.getStepX(), side.getStepY(), side.getStepZ()));
                if (adjacent != null && adjacent.status == Status.MISSING && adjacent.display == cell.display)
                    cell.hiddenFaces |= 1 << side.ordinal();
            }
        }
    }

    private void invalidateAround(BlockPos pos) {
        // Fusion reads diagonals and the blocks in front of them, all within one cube.
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++) {
                    var cell = cells.get(lookup.setWithOffset(pos, x, y, z));
                    if (cell == null) continue;
                    models.remove(cell);
                    if (Math.abs(x) + Math.abs(y) + Math.abs(z) <= 1) cell.facesDirty = true;
                }
    }

    private BlockState projected(BlockPos pos) {
        Cell cell = cells.get(pos);
        if (cell == null || cell.status == Status.WRONG || cell.status == Status.EMPTY) return null;
        // Only ghosts may connect to ghosts. Placed blocks still occlude faces, but the world
        // renderer cannot see the projected neighbours and must keep both edges of the seam.
        return cell.status == Status.MISSING ? AdvancedSocket.projected(machine, cell.display) : cell.actual;
    }

    private Cell aim(Minecraft mc, float partialTick) {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            Cell clicked = cells.get(hit.getBlockPos());
            if (clicked != null && (clicked.status == Status.WRONG
                    || clicked.bay && clicked.status == Status.BUILT)) return clicked;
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
        for (Cell cell : p.errors) {
            p.box(pose, lines, cell, cell == p.target ? 0xFFFFAD70 : 0xFFFF5147);
        }
        var held = mc.player.getMainHandItem();
        for (Cell cell : p.ghosts) {
            if (cell.limited) p.box(pose, lines, cell, 0xFFFF4139);
            else if (cell == p.target) p.box(pose, lines, cell, 0xFFFFFFFF);
            else if (cell.bay && cell.display != cell.expected) p.box(pose, lines, cell, 0xFFFFCF55);
            else if (held.is(cell.display.getBlock().asItem())) p.box(pose, lines, cell, 0xBCFFCF65);
            else if (cell.pos.getY() == p.priorityY) p.box(pose, lines, cell, 0x5961DEF1);
        }
        buffers.endBatch(RenderType.lines());

        var type = NeoForgeRenderTypes.TRANSLUCENT_ON_PARTICLES_TARGET.get();
        var faces = buffers.getBuffer(type);
        // One sorted translucent batch for the entire volume. Keep upper layers faint so the
        // working layer stays visible even when several different materials overlap.
        for (Cell cell : p.ghosts) {
            boolean selected = held.is(cell.display.getBlock().asItem());
            float alpha = cell == p.target ? 0.78f : cell.bay && selected ? 0.62f
                    : cell.pos.getY() == p.priorityY
                    ? (selected ? 0.73f : 0.58f) : (selected ? 0.59f : 0.43f);
            p.ghost(pose, faces, cell, alpha, camera);
        }
        buffers.endBatch(type);
        pose.popPose();
    }

    private void box(PoseStack pose, VertexConsumer lines, Cell cell, int argb) {
        int x = cell.pos.getX() - origin.getX(), y = cell.pos.getY() - origin.getY(), z = cell.pos.getZ() - origin.getZ();
        double inset = cell.status == Status.WRONG ? -0.009 : cell == target ? -0.005 : 0.014;
        LevelRenderer.renderLineBox(pose, lines, x + inset, y + inset, z + inset, x + 1 - inset, y + 1 - inset,
                z + 1 - inset, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f,
                (argb >>> 24) / 255f);
    }

    private void ghost(PoseStack pose, VertexConsumer faces, Cell cell, float alpha, Vec3 camera) {
        var pos = cell.pos;
        int hidden = cell == target ? 0 : cell.hiddenFaces;
        // The current components are cubes. Cull only faces explicitly assigned a cull direction
        // by the model, leaving unculled geometry intact when resource packs change the model.
        if (camera.x <= pos.getX()) hidden |= 1 << Direction.EAST.ordinal();
        if (camera.x >= pos.getX() + 1) hidden |= 1 << Direction.WEST.ordinal();
        if (camera.y <= pos.getY()) hidden |= 1 << Direction.UP.ordinal();
        if (camera.y >= pos.getY() + 1) hidden |= 1 << Direction.DOWN.ordinal();
        if (camera.z <= pos.getZ()) hidden |= 1 << Direction.SOUTH.ordinal();
        if (camera.z >= pos.getZ() + 1) hidden |= 1 << Direction.NORTH.ordinal();
        boolean pushed = false;
        var baked = models.get(cell);
        if (baked == null) {
            baked = bake(cell);
            models.put(cell, baked);
        }
        for (Face face : baked) {
            if ((face.mask & hidden) != 0) continue;
            if (!pushed) {
                pose.pushPose();
                pose.translate(pos.getX() - origin.getX() + 0.001, pos.getY() - origin.getY() + 0.001,
                        pos.getZ() - origin.getZ() + 0.001);
                pose.scale(0.998f, 0.998f, 0.998f);
                pushed = true;
            }
            float shade = level.getShade(face.quad.getDirection(), face.quad.isShade());
            float cool = cell.limited ? shade * 0.25f : shade;
            faces.putBulkData(pose.last(), face.quad, BRIGHTNESS,
                    cell.limited ? shade : shade * 0.82f, cool, cool, alpha,
                    LIGHT, OverlayTexture.NO_OVERLAY, true);
        }
        if (pushed) pose.popPose();
    }

    private record Face(int mask, BakedQuad quad) {}

    private Face[] bake(Cell cell) {
        var state = AdvancedSocket.projected(machine, cell.display);
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var data = model.getModelData(view, cell.pos, state, ModelData.EMPTY);
        var random = RandomSource.create(42);
        List<Face> quads = new ArrayList<>(6);
        for (Direction face : DIRECTIONS) {
            random.setSeed(42);
            for (var quad : model.getQuads(state, face, random, data, null))
                quads.add(new Face(1 << face.ordinal(), quad));
        }
        random.setSeed(42);
        for (var quad : model.getQuads(state, null, random, data, null))
            quads.add(new Face(0, quad));
        return quads.toArray(Face[]::new);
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
        if (!p.ghosts.isEmpty()) {
            title.append("  ").append(label("layer", p.priorityY - p.origin.getY() + 1,
                    p.machine.layout.sizeY()));
        }
        Cell cell = p.target;
        var detail = Component.empty();
        if (cell != null) {
            detail.append(cell.display.isAir() ? label("air") : cell.display.getBlock().getName());
            if (cell.bay) detail.append("  ").append(label("bay"));
            detail.append("  ").append(cell.pos.toShortString());
        }
        int width = Math.max(Math.max(font.width(title), font.width(p.progress)), font.width(detail)) + 14;
        int bottom = cell == null ? 34 : 46;
        if (p.moduleLimit) {
            var warning = Component.translatable("message.crust_to_cosmos.advanced.module_limit");
            width = Math.max(width, font.width(warning) + 14);
            g.fill(6, bottom, 6 + width, bottom + 12, 0xCC45191B);
            g.drawString(font, warning, 13, bottom + 1, 0xFFFF9789, false);
        }
        g.fill(6, 6, 6 + width, bottom, 0xCC142129);
        g.fill(6, 6, 8, bottom, 0xFF65F8F1);
        g.drawString(font, title, 13, 11, 0xFFEAF4F6, false);
        g.drawString(font, p.progress, 13, 23, 0xFFFFFFFF, false);
        if (cell != null) {
            int color = cell.limited ? 0xFFFF8378 : switch (cell.status) {
                case BUILT -> 0xFF63FF85;
                case WRONG -> 0xFFFF8378;
                default -> 0xFF65F8F1;
            };
            g.drawString(font, detail, 13, 35, color, false);
        }
    }
}
