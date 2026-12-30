package com.xnfu.crust_to_cosmos.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Synchronous draw samples in the optional test scene only. Both jobs stay active. */
final class FrameSample {
    private static final boolean[] ENABLED = {true, false, false, true, false, true, true, false};
    private static final StringBuilder csv = new StringBuilder("pass,particles,draw_ns\n");
    private static int pass;
    private static long start, frameStart;
    private static boolean worldDrawn;

    private FrameSample() {}

    static void begin() {
        if (start == 0) return;
        GL11.glFinish();
        worldDrawn = false;
        frameStart = System.nanoTime();
    }

    static void world() {
        worldDrawn = true;
    }

    static boolean next(Minecraft mc, Path root, StringBuilder report) throws IOException {
        var particles = ENABLED[pass] ? ParticleStatus.ALL : ParticleStatus.MINIMAL;
        if (start == 0) {
            mc.options.particles().set(particles);
            start = System.nanoTime();
            return false;
        }
        if (mc.options.particles().get() != particles) throw new IllegalStateException("Particle setting changed");
        if (!worldDrawn || frameStart == 0) return false;
        GL11.glFinish();
        long now = System.nanoTime();
        if (now - start < 1_000_000_000L) return false;
        csv.append(pass).append(',').append(particles.name()).append(',').append(now - frameStart).append('\n');
        if (now - start < 4_000_000_000L) return false;
        start = frameStart = 0;
        if (++pass != ENABLED.length) return false;
        Files.writeString(root.resolve("frames.csv"), csv, StandardOpenOption.CREATE_NEW);
        report.append("Two running jobs, synchronous world draw, 8 passes, 1s warmup + 3s sampling, VSync=")
                .append(mc.options.enableVsync().get()).append(", FPS limit=").append(mc.options.framerateLimit().get())
                .append('\n');
        return true;
    }
}
