package com.xnfu.crust_to_cosmos.client.advanced;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Only the controller submits these light strips. The machine is always ordinary chunk geometry. */
final class ChamberLightRenderer implements BlockEntityRenderer<AdvancedBlockEntity> {
    // The controller can be over six blocks closer to the camera than the discharge.
    @Override public int getViewDistance() { return ChamberField.RANGE + 7; }

    private static double rangeSquared(AdvancedBlockEntity be, Vec3 camera) {
        var pos = be.getBlockPos();
        var front = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        boolean tower = be.machine() == AdvancedMachine.TOWER;
        int depth = tower ? 4 : 5;
        return camera.distanceToSqr(pos.getX() + .5 - front.getStepX() * depth,
                pos.getY() + (tower ? 5 : 2), pos.getZ() + .5 - front.getStepZ() * depth);
    }

    @Override
    public boolean shouldRender(AdvancedBlockEntity be, Vec3 camera) {
        return be.hasFieldChamber() && be.state().running
                && Minecraft.getInstance().options.particles().get() != ParticleStatus.MINIMAL
                && rangeSquared(be, camera) < ChamberField.RANGE * ChamberField.RANGE;
    }

    @Override
    public AABB getRenderBoundingBox(AdvancedBlockEntity be) {
        if (!be.hasFieldChamber() || !be.state().running) return new AABB(be.getBlockPos());
        boolean tower = be.machine() == AdvancedMachine.TOWER;
        var pos = be.getBlockPos();
        var front = be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        int depth = tower ? 4 : 5;
        int x = pos.getX() - front.getStepX() * depth, z = pos.getZ() - front.getStepZ() * depth;
        int bottom = pos.getY() + (tower ? 3 : 1), radius = tower ? 1 : 3;
        return new AABB(x - radius, bottom, z - radius, x + radius + 1, bottom + (tower ? 4 : 2), z + radius + 1);
    }

    @Override
    public void render(AdvancedBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (!be.hasFieldChamber() || be.getLevel() == null) return;
        var client = Minecraft.getInstance();
        var particles = client.options.particles().get();
        var camera = client.gameRenderer.getMainCamera().getPosition();
        int detail = ChamberField.detail(be.state().running, particles == ParticleStatus.MINIMAL,
                particles == ParticleStatus.DECREASED, rangeSquared(be, camera));
        if (detail == 0) return;

        boolean tower = be.machine() == AdvancedMachine.TOWER;
        float phase = (Math.floorMod(be.getLevel().getGameTime() + be.getBlockPos().asLong(), 80) + partial) / 80f;
        pose.pushPose();
        pose.translate(.5, -2, .5);
        pose.mulPose(Axis.YP.rotationDegrees(switch (be.rotation()) {
            case NONE -> 0;
            case CLOCKWISE_90 -> -90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> 90;
        }));
        pose.translate(0, 0, tower ? -4 : -5);
        var matrix = pose.last().pose();
        var buffer = buffers.getBuffer(RenderType.lightning());
        ChamberField.Strip strip = (x, y, z, x2, y2, z2, height, rgb, alpha) -> {
            int argb = (alpha << 24) | rgb;
            buffer.addVertex(matrix, x, y, z).setColor(argb);
            buffer.addVertex(matrix, x2, y2, z2).setColor(argb);
            buffer.addVertex(matrix, x2, y2 + height, z2).setColor(argb);
            buffer.addVertex(matrix, x, y + height, z).setColor(argb);
        };
        if (tower) ChamberField.tower(strip, detail, phase);
        else ChamberField.separator(strip, detail, phase);
        pose.popPose();
    }
}
