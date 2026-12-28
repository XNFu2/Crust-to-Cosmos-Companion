package com.xnfu.crust_to_cosmos.client.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.api.multiblocks.blocks.registry.MultiblockBlockEntityMaster;
import blusunrize.immersiveengineering.client.render.tile.IEBlockEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xnfu.crust_to_cosmos.feature.multiblock.MachineLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

/** Dynamic parts only. The origin, scale and axes are shared with the generated static mesh. */
public abstract class MachineRenderer<S extends IMultiblockState>
        extends IEBlockEntityRenderer<MultiblockBlockEntityMaster<S>> {
    private final MachineLayout layout;
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("block/white_concrete");

    protected MachineRenderer(MachineLayout layout) {
        this.layout = layout;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public AABB getRenderBoundingBox(MultiblockBlockEntityMaster<S> be) {
        var helper = be.getHelper();
        if (helper == null || helper.getContext() == null) return new AABB(be.getBlockPos());
        return helper.getRenderBoundingBox();
    }

    @Override
    public final void render(MultiblockBlockEntityMaster<S> be, float partial, PoseStack pose,
                             MultiBufferSource buffers, int light, int overlay) {
        var helper = be.getHelper();
        if (helper == null || helper.getContext() == null || be.getLevel() == null) return;
        var world = helper.getContext().getLevel();
        S state = helper.getState();
        if (world == null || state == null) return;
        BlockPos origin = world.getAbsoluteOrigin();
        BlockPos master = be.getBlockPos();
        pose.pushPose();
        pose.translate(origin.getX()-master.getX(), origin.getY()-master.getY(), origin.getZ()-master.getZ());
        switch (world.getOrientation().front()) {
            case EAST -> { pose.translate(1,0,0); pose.mulPose(Axis.YP.rotationDegrees(-90)); }
            case SOUTH -> { pose.translate(1,0,1); pose.mulPose(Axis.YP.rotationDegrees(180)); }
            case WEST -> { pose.translate(0,0,1); pose.mulPose(Axis.YP.rotationDegrees(90)); }
        }
        // The master may be buried in the motor room. Sample light just outside the inspection door.
        var outside = world.toAbsolute(layout.triggerPos().south().above());
        int doorLight = LevelRenderer.getLightColor(be.getLevel(), outside);
        renderMachine(state, new Scene(layout, pose, buffers, be.getLevel(), doorLight, overlay, partial,
                Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE)));
        pose.popPose();
    }

    protected abstract void renderMachine(S state, Scene scene);

    /** All coordinates below are in model pixels. Geometry can translate with no UV scaling. */
    protected record Scene(MachineLayout layout, PoseStack pose, MultiBufferSource buffers, Level level,
                           int light, int overlay, float partial, TextureAtlasSprite white) {
        public float lerpWrapped(float previous, float current, float period) {
            float diff = current - previous;
            if (diff < -period/2) diff += period;
            if (diff > period/2) diff -= period;
            return (previous + partial*diff + period) % period;
        }

        public void moving(String name, float dx, float dy, float dz) {
            pose.pushPose();
            pose.translate(dx/16, dy/16, dz/16);
            MachineMesh.draw(layout.machineKey(), name, pose, buffers, light, overlay);
            pose.popPose();
        }

        public void rotate(String name, Axis axis, float degrees, float x, float y, float z) {
            pose.pushPose();
            pose.translate(x/16, y/16, z/16);
            pose.mulPose(axis.rotationDegrees(degrees));
            pose.translate(-x/16, -y/16, -z/16);
            MachineMesh.draw(layout.machineKey(), name, pose, buffers, light, overlay);
            pose.popPose();
        }

        public void item(ItemStack stack, float x, float y, float z, float size, boolean flat) {
            if (stack.isEmpty()) return;
            pose.pushPose();
            pose.translate(x/16, y/16, z/16);
            if (flat) pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(size/16, size/16, size/16);
            Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED,
                    light, overlay, pose, buffers, level, 0);
            pose.popPose();
        }

        public void instruments(int signal, boolean inverted) {
            if (inverted) {
                BlockPos p = layout.redstonePos();
                lamp(p.getX()*16 + 7, p.getY()*16 + 7, 2, 2, (p.getZ()+1)*16 + 0.04f, 0xffb1482d);
            }
            BlockPos p = layout.comparatorPos();
            boolean front = layout.getVisualFacing(p) == Direction.SOUTH;
            float z = p.getZ()*16 + (front ? 16.04f : -0.04f);
            for (int i = 0; i < 4; i++) {
                int color = signal > 4*i ? 0xffd89b44 : 0xff302c2a;
                plane(front ? Direction.SOUTH : Direction.NORTH, p.getX()*16+2.5f+3*i, p.getY()*16+6,
                        2, 4, z, color, white(), LightTexture.FULL_BRIGHT);
            }
        }

        public void lamp(float x, float y, float w, float h, float z, int color) {
            plane(Direction.SOUTH, x, y, w, h, z, color, white(), LightTexture.FULL_BRIGHT);
        }

        public void fluid(FluidStack fluid, Direction face, float x, float y, float w, float h, float depth) {
            if (fluid.isEmpty() || h <= 0) return;
            var extension = IClientFluidTypeExtensions.of(fluid.getFluid());
            ResourceLocation id = extension.getStillTexture(fluid);
            if (id == null) return;
            var sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id);
            int color = 0xd8000000 | (extension.getTintColor(fluid) & 0xffffff);
            for (float offset = 0; offset < h; offset += 16) {
                plane(face, x, y+offset, w, Math.min(16, h-offset), depth, color, sprite, light);
            }
        }

        // A sight glass only needs the liquid surface visible through its pane.
        private void plane(Direction side, float x, float y, float w, float h, float depth,
                           int color, TextureAtlasSprite sprite, int brightness) {
            var buffer = buffers.getBuffer(RenderType.translucent());
            var last = pose.last();
            for (int i = 0; i < 4; i++) {
                boolean right = i >= 2, bottom = i == 1 || i == 2;
                float u = (right ^ (side == Direction.NORTH)) ? x+w : x;
                float px = side == Direction.WEST ? depth : u;
                float pz = side == Direction.WEST ? u : depth;
                buffer.addVertex(last.pose(), px/16, (bottom ? y : y+h)/16, pz/16)
                        .setColor(color).setUv(sprite.getU(right ? w/16 : 0), sprite.getV(bottom ? 1 : 1-h/16))
                        .setLight(brightness).setNormal(last, side.getStepX(), side.getStepY(), side.getStepZ());
            }
        }
    }
}
