package com.xnfu.crust_to_cosmos.scene;

import com.xnfu.crust_to_cosmos.client.advanced.AdvancedPreview;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import static com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine.*;

@EventBusSubscriber(modid = "crust_to_cosmos")
public final class Scene {
    private static final String WORLD = "CTCScene";
    private static final int FLOOR = -60;
    private static final BlockPos LEFT = new BlockPos(-24, FLOOR + 2, 8);
    private static final BlockPos RIGHT = new BlockPos(8, FLOOR + 2, 8);
    private static final BlockPos GUIDE = new BlockPos(40, FLOOR + 2, 8);
    private static final BlockPos SPIRE = new BlockPos(72, FLOOR + 2, 8);
    private static final BlockPos TWIN = LEFT.east(12);
    private record Shot(String name, AdvancedMachine machine, BlockPos anchor,
                        double dx, double eye, double dz, double height, double depth) {
        boolean twins() { return name.equals("twins-active"); }
        boolean ports() { return name.endsWith("-ports"); }
        boolean loose() { return name.endsWith("-loose") || name.endsWith("-released"); }
        boolean installed() { return name.endsWith("-installed"); }
        boolean fieldShot() { return ports() || name.endsWith("-active") || name.endsWith("-minimal") || name.endsWith("-off"); }
        boolean running() { return !name.endsWith("-off"); }
        ParticleStatus particles() { return name.endsWith("-minimal") ? ParticleStatus.MINIMAL : ParticleStatus.ALL; }
    }

    // Same eye, target and FOV across all three states of each machine.
    private static Shot separator(String mode) {
        return new Shot("separator-" + mode, SEPARATOR, LEFT, 3, 1.62, 11, 4, 3);
    }

    private static Shot tower(String mode) {
        return new Shot("tower-" + mode, TOWER, RIGHT, 4.5, 1.62, 19, 8, 2);
    }
    private static final Shot[] SHOTS = {
        new Shot("separator-loose", SEPARATOR, LEFT, 0, 2.1, 3, 2, 0),
        new Shot("separator-installed", SEPARATOR, LEFT, 0, 2.1, 3, 2, 0),
        new Shot("separator-released", SEPARATOR, LEFT, 0, 2.1, 3, 2, 0),
        new Shot("tower-loose", TOWER, RIGHT, 0, 2.1, 3, 2, 0),
        new Shot("tower-installed", TOWER, RIGHT, 0, 2.1, 3, 2, 0),
        new Shot("tower-released", TOWER, RIGHT, 0, 2.1, 3, 2, 0),
        new Shot("separator", SEPARATOR, LEFT, 8, 8, 9, 3.5, 5),
        new Shot("separator-glass", SEPARATOR, LEFT, 1.5, 4.4, 2.4, 3.5, 2),
        new Shot("separator-bays", SEPARATOR, LEFT, 0, 2.1, 3, 2, 0),
        new Shot("tower", TOWER, RIGHT, 9, 10, 13, 7.5, 4),
        new Shot("tower-glass", TOWER, RIGHT, 1.2, 5.5, 2, 5, 2),
        new Shot("tower-bays", TOWER, RIGHT, 0, 2.1, 3, 2, 0),
        new Shot("separator-top", SEPARATOR, LEFT, -10, 16, -14, 3.5, 5),
        new Shot("tower-top", TOWER, RIGHT, -11, 20, -23, 8, 4),
        new Shot("projection", SEPARATOR, GUIDE, 8, 8, 9, 3.5, 5),
        new Shot("tower-projection", TOWER, SPIRE, 9, 10, 13, 7.5, 4),
        separator("active"), tower("active"),
        separator("minimal"), tower("minimal"),
        separator("off"), tower("off"),
        new Shot("separator-ports", SEPARATOR, LEFT, 0, 2.1, 3, 2, 0),
        new Shot("tower-ports", TOWER, RIGHT, 0, 2.1, 3, 2, 0),
        new Shot("twins-active", SEPARATOR, LEFT, 6, 1.62, 16.5, 7, 3)
    };
    private static Path root;
    private static boolean launched, done, prepared;
    private static long deadline;
    private static int index, frames, startTick, requestedTick;
    private static CompletableFuture<Void> pending, reload;
    private static final StringBuilder report = new StringBuilder();

    private static ParticleStatus originalParticles;
    private static boolean originalPause, originalGui;
    private static int originalFov;
    // Feed a long scene-only recipe via the machine ports. Clients only observe synced state.
    private static void feed(ServerLevel level, BlockPos anchor, AdvancedMachine machine) {
        var layout = machine.layout;
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK,
                layout.world(anchor, layout.input, Rotation.NONE), Direction.WEST);
        var power = level.getCapability(Capabilities.EnergyStorage.BLOCK,
                layout.world(anchor, layout.power, Rotation.NONE), Direction.UP);
        if (input == null || power == null || power.receiveEnergy(600_000, false) != 600_000
                || !input.insertItem(0, new ItemStack(Items.RAW_IRON), false).isEmpty())
            throw new IllegalStateException("Cannot supply test recipe at " + anchor);
    }

    private static void install(ServerLevel level, ServerPlayer player, BlockPos pos, String id) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", id)).orElseThrow();
        var hand = InteractionHand.MAIN_HAND;
        var held = player.getItemInHand(hand);
        try {
            player.setItemInHand(hand, new ItemStack(block));
            var hit = new BlockHitResult(pos.getCenter().relative(Direction.SOUTH, .5D), Direction.SOUTH, pos, false);
            level.getBlockState(pos).useItemOn(player.getMainHandItem(), level, player, hand, hit);
            if (!level.getBlockState(pos).is(block))
                throw new IllegalStateException("Cannot install " + id + " at " + pos);
        } finally {
            player.setItemInHand(hand, held);
        }
    }

    private static boolean synced(Minecraft mc, BlockPos anchor, AdvancedMachine machine, boolean running) {
        if (!(mc.level.getBlockEntity(anchor) instanceof AdvancedBlockEntity master)
                || !master.isMaster() || master.machine() != machine || !mc.levelRenderer.isSectionCompiled(anchor)) return false;
        if (!master.hasFieldChamber()) throw new IllegalStateException("Missing field sync at " + anchor);
        var state = master.state();
        return state.clientSignal > 0 && state.running == running && state.inverted == !running;
    }

    private static void restore(Minecraft mc) {
        if (originalParticles == null) return;
        mc.options.pauseOnLostFocus = originalPause;
        mc.options.hideGui = originalGui;
        mc.options.fov().set(originalFov);
        mc.options.particles().set(originalParticles);
    }

    @SubscribeEvent
    public static void beginFrame(RenderFrameEvent.Pre event) {
        if (!done && index == SHOTS.length) FrameSample.begin();
    }

    @SubscribeEvent
    public static void worldDrawn(RenderLevelStageEvent event) {
        if (!done && index == SHOTS.length && event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES)
            FrameSample.world();
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (root == null) {
                Path dir = Path.of(System.getProperty("ctc.test.scene")).toRealPath();
                if (!dir.equals(mc.gameDirectory.toPath().toRealPath())
                        || !dir.getParent().endsWith(Path.of("build", "client-scenes"))
                        || !java.util.UUID.fromString(dir.getFileName().toString()).toString().equals(dir.getFileName().toString())
                        || Files.exists(dir.resolve("saves").resolve(WORLD)))
                    throw new IllegalStateException("Unexpected game directory");
                root = dir;
                boolean fusion = net.neoforged.fml.ModList.get().isLoaded("fusion");
                if (fusion != Boolean.getBoolean("ctc.test.fusion")) throw new IllegalStateException("Unexpected Fusion state");
                boolean sodium = net.neoforged.fml.ModList.get().isLoaded("sodium");
                if (sodium != Boolean.getBoolean("ctc.test.sodium")) throw new IllegalStateException("Unexpected renderer");
                report.append("Fusion loaded ").append(fusion).append(", Sodium loaded ").append(sodium).append('\n');
                deadline = System.nanoTime() + 300_000_000_000L;
                report.append("PID ").append(ProcessHandle.current().pid()).append(" at ").append(dir).append('\n');
            }
            if (System.nanoTime() > deadline) throw new IllegalStateException("Timeout at " + index + " screen " + mc.screen);
            if (!launched) {
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
                launched = true;
                originalParticles = mc.options.particles().get();
                originalPause = mc.options.pauseOnLostFocus;
                originalGui = mc.options.hideGui;
                originalFov = mc.options.fov().get();
                mc.options.pauseOnLostFocus = false;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                var settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL,
                        true, rules, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(391L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(),
                        mc.screen);
                return;
            }
            if (pending != null && pending.isDone()) pending.join();
            var server = mc.getSingleplayerServer();
            if (server == null || mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null) return;
            if (index == SHOTS.length) {
                if (!synced(mc, LEFT, SEPARATOR, true) || !synced(mc, TWIN, TOWER, true))
                    throw new IllegalStateException("Machine stopped during frame sample");
                if (FrameSample.next(mc, root, report)) finish(mc);
                return;
            }
            // Let login position/abilities and the initial terrain settle before staging the first camera.
            if (index == 0 && mc.player.tickCount < 40) return;
            if (index == 0 && pending == null) report.append(SurfaceProbe.verify(mc));
            var shot = SHOTS[index];
            double x = shot.anchor.getX() + .5 + shot.dx, z = shot.anchor.getZ() + .5 + shot.dz;
            double y = FLOOR + shot.eye - 1.62;
            if (pending == null) {
                requestedTick = mc.player.tickCount;
                mc.options.hideGui = true;
                mc.options.fov().set(shot.name.contains("glass") || shot.name.contains("bays")
                        || shot.ports() || shot.loose() || shot.installed() ? 70
                        : shot.machine == TOWER || shot.twins() ? 54 : 45);
                if (shot.fieldShot()) mc.options.particles().set(shot.particles());
                var uuid = mc.player.getUUID();
                pending = CompletableFuture.runAsync(() -> {
                    if (!server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(root.resolve("saves").resolve(WORLD)))
                        throw new IllegalStateException("Unexpected world");
                    var level = server.overworld();
                    var player = server.getPlayerList().getPlayer(uuid);
                    if (player == null || !player.isCreative()) throw new IllegalStateException("Expected creative player");
                    if (index == 0) {
                        level.setDayTime(6000);
                        level.setWeatherParameters(100000, 0, false, false);
                    }
                    if (shot.name.equals("separator")) {
                        form(level, SEPARATOR, LEFT);
                        form(level, TOWER, RIGHT);
                        level.setBlock(GUIDE, SEPARATOR.layout.getTemplateState(SEPARATOR.layout.masterPos()), Block.UPDATE_CLIENTS);
                        level.setBlock(SPIRE, TOWER.layout.getTemplateState(TOWER.layout.masterPos()), Block.UPDATE_CLIENTS);
                    }
                    if (shot.fieldShot()) {
                        if (shot.twins()) {
                            ((AdvancedBlockEntity) level.getBlockEntity(RIGHT)).state().inverted = true;
                            form(level, TOWER, TWIN);
                            feed(level, TWIN, TOWER);
                        } else if (shot.name.endsWith("-active")) feed(level, shot.anchor, shot.machine);
                        // Require a redstone signal to pause the job. The scene has no external power blocks.
                        ((AdvancedBlockEntity) level.getBlockEntity(shot.anchor)).state().inverted = !shot.running();
                    }
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    float yaw = (float)Math.toDegrees(Math.atan2(shot.twins() ? 0 : shot.dx, -shot.dz - shot.depth));
                    float pitch = (float)Math.toDegrees(Math.atan2(shot.eye - shot.height, Math.hypot(shot.dx, shot.dz + shot.depth)));
                    player.teleportTo(level, x, y, z, yaw, pitch);
                    if (shot.name.endsWith("-loose")) stage(level, shot.machine, shot.anchor, true);
                    if (shot.installed() || shot.name.endsWith("-released"))
                        interact(level, player, shot.anchor, shot.machine, shot.installed());
                    if (shot.ports()) {
                        boolean separator = shot.machine == SEPARATOR;
                        install(level, player, shot.anchor.offset(-1, -1, 0), separator ? "item_inlet" : "fluid_inlet");
                        install(level, player, shot.anchor.offset(1, -1, 0), separator ? "item_outlet" : "energy_inlet");
                    }
                }, server);
                return;
            }
            if (mc.player.tickCount - requestedTick > 800)
                throw new IllegalStateException("Timed out at " + shot.name + " server task finished=" + pending.isDone()
                        + " camera=" + mc.player.position() + " expected " + x + "," + y + "," + z
                        + " anchor=" + mc.level.getBlockState(shot.anchor)
                        + " compiled=" + mc.levelRenderer.isSectionCompiled(shot.anchor));
            if (!pending.isDone() || mc.player.distanceToSqr(x, y, z) > .04) return;
            var state = mc.level.getBlockState(shot.anchor);
            boolean guide = shot.anchor.equals(GUIDE) || shot.anchor.equals(SPIRE);
            if (guide || shot.loose() ? state.getBlock().asItem() != shot.machine.controller() : !state.is(shot.machine.block())) return;
            if (!mc.levelRenderer.isSectionCompiled(shot.anchor)) return;
            if (shot.fieldShot()) {
                if (!synced(mc, shot.anchor, shot.machine, shot.running())
                        || (shot.twins() && !synced(mc, TWIN, TOWER, true))) return;
                if (mc.options.particles().get() != shot.particles()) throw new IllegalStateException("Particle setting drift");
            }
            if (!prepared) {
                if (guide) AdvancedPreview.toggle(shot.machine, shot.anchor, Direction.SOUTH);
                prepared = true;
                startTick = mc.player.tickCount;
                return;
            }
            // Exercise a resource reload with a live ghost model cache on the pack's renderer.
            if (shot.anchor.equals(SPIRE) && Boolean.getBoolean("ctc.test.sodium")) {
                if (reload == null && mc.player.tickCount - startTick >= 10) {
                    reload = mc.reloadResourcePacks();
                    return;
                }
                if (reload == null || !reload.isDone()) return;
                reload.join();
                if (frames == 0) {
                    report.append("After resource reload: ").append(SurfaceProbe.verify(mc));
                    startTick = mc.player.tickCount;
                }
            }
            if (++frames < 12 || mc.player.tickCount - startTick < (shot.fieldShot() ? 60 : 40)) return;
            if (shot.loose())
                report.append(SurfaceProbe.verifyLoose(mc, shot.machine, shot.anchor));
            if (shot.name.endsWith("-bays") || shot.ports() || shot.installed())
                report.append(SurfaceProbe.verifyConsole(mc, shot.machine, shot.anchor, shot.ports() || shot.installed()));
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(root.resolve(shot.name + ".png").toFile());
            }
            report.append(shot.name).append(" at ").append(mc.player.getEyePosition()).append(" anchor ").append(state).append('\n');
            if (guide) {
                if (Boolean.getBoolean("ctc.test.profile")) report.append(PreviewSample.measure(mc, shot.machine));
                if (Boolean.getBoolean("ctc.test.checkGuide")) report.append(PreviewChecks.verify(mc, shot.machine));
                AdvancedPreview.toggle(shot.machine, shot.anchor, Direction.SOUTH);
            }
            if (shot.fieldShot()) {
                report.append("test recipe synced ").append(shot.name).append(" running=").append(shot.running())
                        .append(" particles=").append(mc.options.particles().get().name())
                        .append(" masters=").append(shot.twins() ? 2 : 1).append(" fov=").append(mc.options.fov().get())
                        .append(" ticks=").append(mc.player.tickCount - startTick).append('\n');
            }
            frames = 0;
            prepared = false;
            pending = null;
            if (++index == SHOTS.length && !Boolean.getBoolean("ctc.test.frames")) finish(mc);
        } catch (Throwable error) {
            done = true;
            try { restore(mc); } catch (Throwable cleanup) { error.addSuppressed(cleanup); }
            error.printStackTrace();
            var trace = new StringWriter();
            error.printStackTrace(new PrintWriter(trace));
            try {
                if (root != null) Files.writeString(root.resolve("failure.txt"), report.toString() + trace);
            } catch (Exception e) { e.printStackTrace(); }
            mc.stop();
        }
    }

    private static void finish(Minecraft mc) throws java.io.IOException {
        restore(mc);
        Files.writeString(root.resolve("complete.txt"), report);
        done = true;
        mc.stop();
    }

    private static void interact(ServerLevel level, ServerPlayer player, BlockPos anchor, AdvancedMachine machine, boolean form) {
        var held = player.getMainHandItem();
        boolean sneak = player.isShiftKeyDown();
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setShiftKeyDown(!form);
            var hit = new BlockHitResult(anchor.getCenter().relative(Direction.SOUTH, .5D), Direction.SOUTH, anchor, false);
            level.getBlockState(anchor).useWithoutItem(level, player, hit);
            var state = level.getBlockState(anchor);
            if (form ? !state.is(machine.block()) : state.getBlock().asItem() != machine.controller())
                throw new IllegalStateException("Controller interaction failed at " + anchor + ", form=" + form);
        } finally {
            player.setShiftKeyDown(sneak);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
        }
    }

    private static void stage(ServerLevel level, AdvancedMachine machine, BlockPos anchor, boolean ports) {
        var layout = machine.layout;
        var sockets = AdvancedSocket.bays(layout);
        boolean separator = machine == SEPARATOR;
        String left = ports ? (separator ? "item_inlet" : "fluid_inlet") : "speed_module";
        String right = ports ? (separator ? "item_outlet" : "energy_inlet") : "advanced_casing";
        for (var pos : layout.getBlueprint().keySet()) {
            var state = layout.getTemplateState(pos);
            String id = pos.equals(sockets.get(0)) ? left : pos.equals(sockets.get(1)) ? right : null;
            if (id != null) state = BuiltInRegistries.BLOCK.getOptional(
                    ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", id)).orElseThrow().defaultBlockState();
            level.setBlock(layout.world(anchor, pos, Rotation.NONE), state, Block.UPDATE_CLIENTS);
        }
    }

    private static void form(ServerLevel level, AdvancedMachine machine, BlockPos anchor) {
        stage(level, machine, anchor, false);
        if (!machine.form(level, anchor, Direction.SOUTH, null))
            throw new IllegalStateException("Formation failed " + machine);
    }
}
