package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;

import java.util.List;
import java.util.function.Function;

/** Only formed controllers and saved proxy cells use this model. No lookup of the controller chunk. */
record AdvancedModel(BlockState controller, TextureAtlasSprite particle, ItemTransforms transforms)
        implements IDynamicBakedModel {
    private static final ModelProperty<BlockState> DISPLAY = new ModelProperty<>();

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (level.getBlockEntity(pos) instanceof AdvancedBlockEntity be) {
            BlockState display = AdvancedSocket.proxyDisplay(be);
            if (display != null && !display.isAir()) {
                // A saved master has the same state as a new one, but its neighbours may be proxies.
                var view = SurfaceView.saved(level);
                return model(display).getModelData(view, pos, display, data).derive().with(DISPLAY, display).build();
            }
        }
        return data;
    }

    private BlockState display(ModelData data) {
        var state = data.get(DISPLAY);
        return state == null ? controller : state;
    }

    // Resolve against the current bake, including pack overrides, after model loading is complete.
    private static BakedModel model(BlockState state) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType type) {
        var display = display(data);
        return model(display).getQuads(display, face, random, data, type);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        // In particular, containment glass must retain its own cutout layer.
        var display = display(data);
        return model(display).getRenderTypes(display, random, data);
    }

    @Override public TextureAtlasSprite getParticleIcon(ModelData data) {
        return model(display(data)).getParticleIcon(data);
    }
    @Override public TextureAtlasSprite getParticleIcon() { return particle; }
    @Override public boolean useAmbientOcclusion() { return true; }
    @Override public boolean isGui3d() { return true; }
    @Override public boolean usesBlockLight() { return true; }
    @Override public boolean isCustomRenderer() { return false; }
    @Override public ItemOverrides getOverrides() { return ItemOverrides.EMPTY; }
    @Override public ItemTransforms getTransforms() { return transforms; }

    record Geometry(String controller) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
                               Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            var id = ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", controller);
            var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
            return new AdvancedModel(block.defaultBlockState(), sprites.apply(context.getMaterial("particle")),
                    context.getTransforms());
        }
    }
}
