package com.xnfu.crust_to_cosmos.client.advanced;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Only the controller draws the field and instruments. The static frame is baked into chunks. */
final class AdvancedRenderer implements BlockEntityRenderer<AdvancedBlockEntity> {
    private static final int N = 32;
    private static final float[] COS = new float[N + 1], SIN = new float[N + 1];
    static {
        for (int i = 0; i <= N; i++) {
            COS[i] = (float) Math.cos(i * Math.TAU / N);
            SIN[i] = (float) Math.sin(i * Math.TAU / N);
        }
    }

    @Override public AABB getRenderBoundingBox(AdvancedBlockEntity be) {
        var layout = be.machine().layout;
        var start = be.getBlockPos().offset(layout.triggerPos().multiply(-1).rotate(be.rotation()));
        var end = start.offset(new BlockPos(layout.sizeX() - 1, layout.sizeY() - 1, layout.sizeZ() - 1)
                .rotate(be.rotation()));
        return AABB.encapsulatingFullBlocks(start, end).inflate(.01);
    }

    @Override
    public void render(AdvancedBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.isMaster() || be.isLegacy()) return;
        var state = be.state();
        var layout = be.machine().layout;
        var control = layout.triggerPos();
        float phase = state.previousPhase + partial * ((state.phase - state.previousPhase + 1) % 1);
        var out = buffers.getBuffer(RenderType.debugStructureQuads());
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(switch (be.rotation()) {
            case NONE -> 0;
            case CLOCKWISE_90 -> -90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> 90;
        }));
        var face = pose.last().pose();
        led(out, face, 0, 1, state.running ? 0xFF5EFFC0 : 0xFF708187);
        led(out, face, layout.redstonePos().getX() - control.getX(), 1,
                state.inverted ? 0xFFFF6457 : 0xFF623639);
        if (state.clientSignal > 0)
            led(out, face, layout.comparatorPos().getX() - control.getX(), state.clientSignal / 15f, 0xFFFFCF67);
        pose.translate(0, -control.getY(), (layout.sizeZ() - 1) * .5f - control.getZ());
        boolean tower = be.machine() == AdvancedMachine.TOWER;
        var matrix = pose.last().pose();
        float bottom = tower ? 3 : 2, top = tower ? 12 : 5;
        if (state.running) {
            band(out, matrix, tower ? .28f : .23f, bottom, top, 0, 0xFFF6FFFF);
            band(out, matrix, tower ? .64f : .52f, bottom, top, 0, tower ? 0x51FF529E : 0x514ECEFF);
        } else {
            band(out, matrix, .09f, bottom, top, 0, tower ? 0x46F78ADC : 0x464EECFF);
        }
        if (tower && state.running) {
            pose.mulPose(Axis.YP.rotationDegrees(phase * 360));
            for (int i = 0; i < 2; i++) {
                pose.mulPose(Axis.YP.rotationDegrees(180));
                for (int j = 0; j < 2; j++) {
                    float start = 3 + 4.5f * j;
                    band(out, pose.last().pose(), 1.1f, start, start + .15f, 4.5f - .075f,
                            i == 0 ? 0xF2FF65B7 : 0xF2CB84FF);
                }
            }
        } else if (!tower) {
            pose.translate(0, 3.5, 0);
            for (int sign = -1; sign <= 1; sign += 2) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(sign * phase * 360));
                pose.mulPose(Axis.XP.rotationDegrees(sign * 22));
                band(out, pose.last().pose(), 2.19f, -.075f, .075f, 0, state.running ? 0xFF50F9FF : 0x4F4EB6CA);
                if (state.running) band(out, pose.last().pose(), 2.18f, -.19f, .19f, 0, 0x4950B9FF);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static void band(VertexConsumer out, Matrix4f m, float r, float y0, float y1, float pitch, int color) {
        boolean dashed = r > 2;
        int steps = pitch == 0 && !dashed ? 4 : 1;
        for (int i = 0; i < N; i += steps) {
            if (dashed && i % 8 >= 6) continue;
            int j = i + steps;
            float a = pitch * i / N, b = pitch * j / N;
            out.addVertex(m, COS[i]*r, y0+a, SIN[i]*r).setColor(color);
            out.addVertex(m, COS[i]*r, Math.min(12, y1+a), SIN[i]*r).setColor(color);
            out.addVertex(m, COS[j]*r, Math.min(12, y1+b), SIN[j]*r).setColor(color);
            out.addVertex(m, COS[j]*r, y0+b, SIN[j]*r).setColor(color);
        }
    }

    private static void led(VertexConsumer out, Matrix4f m, int dx, float fraction, int color) {
        float x = dx - 3 / 16f, end = x + fraction * 6 / 16f;
        out.addVertex(m, x, 3 / 16f, .503f).setColor(color);
        out.addVertex(m, x, 5 / 16f, .503f).setColor(color);
        out.addVertex(m, end, 5 / 16f, .503f).setColor(color);
        out.addVertex(m, end, 3 / 16f, .503f).setColor(color);
    }
}
