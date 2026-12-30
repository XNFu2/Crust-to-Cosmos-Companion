package com.xnfu.crust_to_cosmos.scene;

import com.sun.management.ThreadMXBean;
import com.xnfu.crust_to_cosmos.client.advanced.AdvancedPreview;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Isolated render-thread probe. No hooks in production. Not a frame or GPU timer. */
final class PreviewSample {
    private static final int WARMUP = 12, SAMPLES = 42;
    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    static String measure(Minecraft mc, AdvancedMachine machine) throws ReflectiveOperationException {
        Class<?> type = AdvancedPreview.class;
        Object projection = field(type, "active").get(null);
        if (projection == null || field(type, "machine").get(projection) != machine) throw new AssertionError("Lost guide");
        Method refresh = type.getDeclaredMethod("refresh", ItemStack.class);
        Method bake = type.getDeclaredMethod("bake", Class.forName(type.getName() + "$Cell"));
        refresh.setAccessible(true);
        bake.setAccessible(true);
        var faces = Class.forName(type.getName() + "$Face");
        Field quad = field(faces, "quad"), mask = field(faces, "mask");
        var ghosts = (List<Object>) field(type, "ghosts").get(projection);
        var models = (Map<Object, Object[]>) field(type, "models").get(projection);
        BlockPos anchor = (BlockPos) field(type, "anchor").get(projection);
        var layout = machine.layout;
        var local = layout.getBlueprint().entrySet().stream()
                .filter(e -> e.getValue().getPath().equals("containment_glass")).findFirst().orElseThrow().getKey();
        var pos = layout.world(anchor, local, Rotation.NONE);
        var level = mc.level;
        var air = level.getBlockState(pos);
        var glass = layout.getTemplateState(local);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        var module = new ItemStack(BuiltInRegistries.BLOCK.getOptional(
                ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "speed_module")).orElseThrow());
        int initial = layout.getBlueprint().size() - 1;
        if (!air.isAir() || ghosts.size() != initial || models.size() != initial) throw new AssertionError("Cold guide");
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        var report = new StringBuilder();
        try {
            for (String mode : List.of("stable", "held", "glass")) {
                long[] ns = new long[SAMPLES], bytes = new long[SAMPLES];
                int[] misses = new int[SAMPLES];
                for (int i = -WARMUP; i < SAMPLES; i++) {
                    boolean on = (i & 1) == 0;
                    var hand = on && mode.equals("held") ? module : ItemStack.EMPTY;
                    // Client-only alternation at the blank scene. Exclude the fixture write from timing.
                    if (mode.equals("glass") && !level.setBlock(pos, on ? glass : air, flags))
                        throw new AssertionError("Could not toggle glass");
                    long startBytes = bean.getCurrentThreadAllocatedBytes();
                    int rebuilt = 0;
                    long start = System.nanoTime();
                    refresh.invoke(projection, hand);
                    for (var ghost : ghosts) {
                        if (models.get(ghost) == null) {
                            models.put(ghost, (Object[]) bake.invoke(projection, ghost));
                            rebuilt++;
                        }
                    }
                    long elapsed = System.nanoTime() - start;
                    long allocated = bean.getCurrentThreadAllocatedBytes() - startBytes;
                    if (startBytes < 0 || allocated < 0 || elapsed <= 0 || ghosts.size() != initial
                            - (on && mode.equals("glass") ? 1 : 0) || models.size() != ghosts.size()
                            || mode.equals("stable") != (rebuilt == 0)) throw new AssertionError("Bad sample " + mode);
                    if (i >= 0) {
                        ns[i] = elapsed;
                        bytes[i] = allocated;
                        misses[i] = rebuilt;
                    }
                    // Compare both transitions against a fresh bake, outside the timed section.
                    if (i == -2 || i == -1) for (var ghost : ghosts) {
                        Object[] cached = models.get(ghost), fresh = (Object[]) bake.invoke(projection, ghost);
                        if (fresh.length != cached.length) throw new AssertionError("Face count");
                        for (int j = 0; j < fresh.length; j++) {
                            var a = (BakedQuad) quad.get(cached[j]);
                            var b = (BakedQuad) quad.get(fresh[j]);
                            if (mask.getInt(cached[j]) != mask.getInt(fresh[j]) || a.getSprite() != b.getSprite()
                                    || a.getDirection() != b.getDirection() || a.getTintIndex() != b.getTintIndex()
                                    || a.isShade() != b.isShade() || !Arrays.equals(a.getVertices(), b.getVertices()))
                                throw new AssertionError("Stale geometry or UVs " + mode + " at " + i);
                        }
                    }
                }
                Arrays.sort(ns);
                Arrays.sort(bytes);
                Arrays.sort(misses);
                int m = (SAMPLES - 1) / 2, p = (95 * SAMPLES + 99) / 100 - 1;
                report.append("CTC_PERF machine=").append(machine.name()).append(" metric=").append(mode)
                        .append(" warmup=").append(WARMUP).append(" samples=").append(SAMPLES)
                        .append(" calls=1 ns_p50=").append(ns[m]).append(" ns_p95=").append(ns[p])
                        .append(" bytes_p50=").append(bytes[m]).append(" bytes_p95=").append(bytes[p])
                        .append(" misses_min=").append(misses[0]).append(" misses_max=").append(misses[SAMPLES - 1])
                        .append(" exact_faces=true\n");
            }
        } finally {
            if (level.getBlockState(pos) != air) level.setBlock(pos, air, flags);
            refresh.invoke(projection, mc.player.getMainHandItem());
        }
        return report.toString();
    }
}
