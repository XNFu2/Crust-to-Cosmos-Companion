package com.xnfu.crust_to_cosmos.client.advanced;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** All stationary surfaces belong to the local chunk. No master lookup or per-frame mesh building. */
final class AdvancedModel implements IDynamicBakedModel {
    private static final ModelProperty<List<BakedQuad>> QUADS = new ModelProperty<>();
    private static final ChunkRenderTypeSet LAYER = ChunkRenderTypeSet.of(RenderType.cutout());
    private final Map<BlockPos, EnumMap<Rotation, List<BakedQuad>>> parts = new HashMap<>();
    private final List<BakedQuad> fallback = new ArrayList<>();
    private final TextureAtlasSprite casing;
    private final ItemTransforms transforms;

    private AdvancedModel(TextureAtlasSprite casing, ItemTransforms transforms) {
        this.casing = casing;
        this.transforms = transforms;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (level.getBlockEntity(pos) instanceof AdvancedBlockEntity be && !be.isLegacy()) {
            var cell = parts.get(be.localPos());
            if (cell != null) return data.derive().with(QUADS, cell.get(be.rotation())).build();
            if (be.localPos() != null && be.machine().layout.getBlueprint().containsKey(be.localPos()))
                return data.derive().with(QUADS, List.of()).build(); // A fully occluded cell has no faces.
        }
        return data;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType type) {
        if (face != null) return List.of();
        var quads = data.get(QUADS);
        return quads != null ? quads : fallback;
    }

    @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) { return LAYER; }
    @Override public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) { return List.of(Sheets.cutoutBlockSheet()); }
    @Override public boolean useAmbientOcclusion() { return true; }
    @Override public boolean isGui3d() { return true; }
    @Override public boolean usesBlockLight() { return true; }
    @Override public boolean isCustomRenderer() { return false; }
    @Override public TextureAtlasSprite getParticleIcon() { return casing; }
    @Override public ItemOverrides getOverrides() { return ItemOverrides.EMPTY; }
    @Override public ItemTransforms getTransforms() { return transforms; }

    record Geometry(JsonObject json, boolean item) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
                               Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
            var cache = new HashMap<String, TextureAtlasSprite>();
            Function<String, TextureAtlasSprite> texture = key -> cache.computeIfAbsent(key, tile ->
                    sprites.apply(new Material(InventoryMenu.BLOCK_ATLAS, ResourceLocation.fromNamespaceAndPath(
                            "crust_to_cosmos", "block/" + tile.substring("ctc/".length())))));
            var model = new AdvancedModel(texture.apply("ctc/advanced_casing"), context.getTransforms());
            var buf = new QuadBakingVertexConsumer();
            if (!item) {
                // Keep a visible shell while a part's data packet is in flight and on legacy saves.
                for (Direction side : Direction.values()) {
                    model.fallback.add(face(buf, model.casing, false, Rotation.NONE, side, 0, 0, 0, 16, 16, 16, 0, 0));
                }
            }
            for (var part : json.getAsJsonArray("parts")) {
                var desc = part.getAsJsonObject();
                var faces = desc.getAsJsonArray("faces");
                var variants = new EnumMap<Rotation, List<BakedQuad>>(Rotation.class);
                for (Rotation rot : Rotation.values()) {
                    if (item && rot != Rotation.NONE) continue;
                    var quads = new ArrayList<BakedQuad>(faces.size());
                    for (var entry : faces) quads.add(bakeFace(buf, texture, rot, entry.getAsJsonArray()));
                    variants.put(rot, List.copyOf(quads));
                }
                if (item) {
                    // Separate one-voxel silhouette supplied by the generator, including the GUI transform.
                    model.fallback.addAll(variants.get(Rotation.NONE));
                    continue;
                }
                for (var cell : desc.getAsJsonArray("cells")) {
                    var xyz = cell.getAsJsonArray();
                    int x = xyz.get(0).getAsInt(), y = xyz.get(1).getAsInt(), z = xyz.get(2).getAsInt();
                    model.parts.put(new BlockPos(x, y, z), variants);
                }
            }
            return model;
        }
    }

    private static BakedQuad bakeFace(QuadBakingVertexConsumer buf, Function<String, TextureAtlasSprite> texture,
                                      Rotation rotation, JsonArray f) {
        String key = f.get(7).getAsString();
        return face(buf, texture.apply(key), key.startsWith("ctc/flux_lit_"), rotation,
                Objects.requireNonNull(Direction.byName(f.get(0).getAsString())),
                f.get(1).getAsInt(), f.get(2).getAsInt(), f.get(3).getAsInt(),
                f.get(4).getAsInt(), f.get(5).getAsInt(), f.get(6).getAsInt(), f.get(8).getAsInt(), f.get(9).getAsInt());
    }

    /** Template front is +Z. Turn a whole face about the centre of its own voxel before chunk baking. */
    private static BakedQuad face(QuadBakingVertexConsumer buf, TextureAtlasSprite sprite, boolean glow, Rotation rotation,
                                  Direction side, int x0, int y0, int z0, int x1, int y1, int z1, int u, int v) {
        int w = side.getAxis() == Direction.Axis.X ? z1 - z0 : x1 - x0;
        int h = side.getAxis() == Direction.Axis.Y ? z1 - z0 : y1 - y0;
        Direction normal = rotation.rotate(side);
        buf.setSprite(sprite);
        buf.setDirection(normal);
        buf.setShade(!glow);
        buf.setHasAmbientOcclusion(!glow);
        for (int i = 0; i < 4; i++) {
            boolean right = i >= 2, bottom = i == 1 || i == 2;
            int x = switch (side) {
                case EAST -> x1;
                case WEST -> x0;
                case NORTH -> right ? x0 : x1;
                default -> right ? x1 : x0;
            };
            int y = side == Direction.UP ? y1 : side == Direction.DOWN || bottom ? y0 : y1;
            int z = switch (side) {
                case NORTH -> z0;
                case SOUTH -> z1;
                case UP -> bottom ? z1 : z0;
                case DOWN -> bottom ? z0 : z1;
                case WEST -> right ? z1 : z0;
                case EAST -> right ? z0 : z1;
            };
            var p = new BlockPos(x - 8, y, z - 8).rotate(rotation);
            buf.addVertex((p.getX() + 8) / 16f, y / 16f, (p.getZ() + 8) / 16f).setColor(-1)
                    .setUv(sprite.getU((u + (right ? w - .01f : .01f)) / 16f),
                           sprite.getV((v + (bottom ? h - .01f : .01f)) / 16f))
                    .setNormal(normal.getStepX(), normal.getStepY(), normal.getStepZ());
        }
        var quad = buf.bakeQuad();
        if (glow) QuadTransformers.settingMaxEmissivity().processInPlace(quad);
        return quad;
    }
}
