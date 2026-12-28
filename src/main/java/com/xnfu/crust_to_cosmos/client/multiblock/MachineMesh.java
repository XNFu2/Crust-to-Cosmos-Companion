package com.xnfu.crust_to_cosmos.client.multiblock;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockStructure;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Bakes the visible faces exported by tools/multiblocks. Geometry is owned by its physical
 * block, even at a chunk boundary. Neither world queries nor object slicing happen at draw time.
 */
public final class MachineMesh {
    private static final Map<String, MachineMesh> MODELS = new ConcurrentHashMap<>();
    private static final ChunkRenderTypeSet METAL = ChunkRenderTypeSet.of(RenderType.cutoutMipped());
    private static final ChunkRenderTypeSet GLASS = ChunkRenderTypeSet.of(RenderType.translucent());
    private static final ChunkRenderTypeSet BOTH = ChunkRenderTypeSet.union(METAL, GLASS);
    static final Surfaces EMPTY = new Surfaces(List.of(), List.of(), List.of());

    record Surfaces(List<BakedQuad> metal, List<BakedQuad> glass, List<BakedQuad> all) {
        ChunkRenderTypeSet layers() {
            return glass.isEmpty() ? METAL : metal.isEmpty() ? GLASS : BOTH;
        }

        List<BakedQuad> forLayer(RenderType layer) {
            if (layer == null) return all;
            if (layer == RenderType.cutoutMipped()) return metal;
            if (layer == RenderType.translucent()) return glass;
            return List.of();
        }
    }

    private record Part(Surfaces[] inputs, Surfaces[] outputs, Surfaces[] disabled) {
        Surfaces get(Direction front, IOSideConfig mode) {
            int index = rotation(front).ordinal();
            if (mode == IOSideConfig.OUTPUT) return outputs[index];
            if (mode == IOSideConfig.NONE) return disabled[index];
            return inputs[index];
        }
    }

    private final Map<BlockPos, Part> parts = new HashMap<>();
    private final Map<String, List<BakedQuad>> motion = new HashMap<>();
    private final List<BakedQuad> resting = new ArrayList<>();

    static MachineMesh bake(JsonObject json, Function<Material, TextureAtlasSprite> spriteGetter) {
        var model = new MachineMesh();
        var sprites = new HashMap<String, TextureAtlasSprite>();
        Function<String, TextureAtlasSprite> texture = key -> sprites.computeIfAbsent(key, name -> {
            var id = name.startsWith("ctc/")
                    ? ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "block/" + name.substring(4))
                    : ResourceLocation.fromNamespaceAndPath("immersiveengineering", "block/" + name);
            return spriteGetter.apply(new Material(InventoryMenu.BLOCK_ATLAS, id));
        });
        for (var entry : json.getAsJsonArray("parts")) {
            var description = entry.getAsJsonObject();
            var faces = description.getAsJsonArray("faces");
            boolean port = false;
            for (var f : faces) port |= isPort(f.getAsJsonArray().get(7).getAsString());
            Surfaces[] inputs = orientations(faces, texture, "in");
            var part = new Part(inputs, port ? orientations(faces, texture, "out") : inputs,
                    port ? orientations(faces, texture, "none") : inputs);
            for (var cell : description.getAsJsonArray("cells")) {
                var xyz = cell.getAsJsonArray();
                model.parts.put(new BlockPos(xyz.get(0).getAsInt(), xyz.get(1).getAsInt(), xyz.get(2).getAsInt()), part);
            }
        }
        json.getAsJsonObject("motion").entrySet().forEach(group -> model.motion.put(group.getKey(),
                faces(group.getValue().getAsJsonArray(), texture, "in", Rotation.NONE).all()));
        for (var group : json.getAsJsonArray("preview")) model.resting.addAll(model.motion.get(group.getAsString()));
        MODELS.put(json.get("machine").getAsString(), model);
        return model;
    }

    private static boolean isPort(String tile) {
        return tile.startsWith("metal_device/capacitor_hv_") && tile.endsWith("_in");
    }

    private static Rotation rotation(Direction front) {
        return switch (front) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static Surfaces[] orientations(JsonArray faces, Function<String, TextureAtlasSprite> tex, String mode) {
        Surfaces[] variants = new Surfaces[4];
        for (Rotation r : Rotation.values()) variants[r.ordinal()] = faces(faces, tex, mode, r);
        return variants;
    }

    private static Surfaces faces(JsonArray entries, Function<String, TextureAtlasSprite> texture, String mode, Rotation r) {
        List<BakedQuad> metal = new ArrayList<>(), glass = new ArrayList<>(), all = new ArrayList<>();
        var buffer = new QuadBakingVertexConsumer();
        for (var entry : entries) {
            JsonArray f = entry.getAsJsonArray();
            String tile = f.get(7).getAsString();
            if (isPort(tile)) tile = tile.substring(0, tile.length() - 2) + mode;
            BakedQuad q = bakeFace(buffer, f, tile, texture.apply(tile), r);
            (tile.equals("window_glass") ? glass : metal).add(q);
            all.add(q);
        }
        return new Surfaces(List.copyOf(metal), List.copyOf(glass), List.copyOf(all));
    }

    private static BakedQuad bakeFace(QuadBakingVertexConsumer buf, JsonArray f, String tile,
                                      TextureAtlasSprite sprite, Rotation rotation) {
        Direction side = Objects.requireNonNull(Direction.byName(f.get(0).getAsString()));
        int x0 = f.get(1).getAsInt(), y0 = f.get(2).getAsInt(), z0 = f.get(3).getAsInt();
        int x1 = f.get(4).getAsInt(), y1 = f.get(5).getAsInt(), z1 = f.get(6).getAsInt();
        int u = f.get(8).getAsInt(), v = f.get(9).getAsInt();
        int width = side.getAxis() == Direction.Axis.X ? z1-z0 : x1-x0;
        int height = side.getAxis() == Direction.Axis.Y ? z1-z0 : y1-y0;
        // Logical atlas dimensions stay fixed when a resource pack increases pixel density.
        int atlas = switch (tile) {
            case "multiblocks/squeezer" -> 48;
            case "multiblocks/metal_press", "multiblocks/assembler", "multiblocks/mixer" -> 64;
            case "ctc/station_numbers" -> 128;
            default -> tile.startsWith("multiblocks/") ? 128 : 16;
        };
        int atlasHeight = tile.equals("ctc/station_numbers") ? 32 : atlas;
        Direction normal = rotation.rotate(side);
        buf.setSprite(sprite);
        buf.setDirection(normal);
        buf.setShade(true);
        buf.setHasAmbientOcclusion(true);
        // TL, BL, BR, TR in the outward-facing plane. Use exact integer quarter turns so
        // neighbouring blocks share identical vertex positions, including negative axes.
        for (int i = 0; i < 4; i++) {
            boolean right = i >= 2, bottom = i == 1 || i == 2;
            int x = (side == Direction.NORTH ? !right : right) ? x1 : x0;
            int y = bottom ? y0 : y1;
            int z = switch (side) {
                case UP -> bottom ? z1 : z0;
                case DOWN -> bottom ? z0 : z1;
                case WEST -> right ? z1 : z0;
                case EAST -> right ? z0 : z1;
                default -> z0;
            };
            int rx = switch (rotation) {
                case NONE -> x;
                case CLOCKWISE_90 -> 16-z;
                case CLOCKWISE_180 -> 16-x;
                case COUNTERCLOCKWISE_90 -> z;
            };
            int rz = switch (rotation) {
                case NONE -> z;
                case CLOCKWISE_90 -> x;
                case CLOCKWISE_180 -> 16-z;
                case COUNTERCLOCKWISE_90 -> 16-x;
            };
            float tu = (u + (right ? width - 0.01F : 0.01F)) / atlas;
            float tv = (v + (bottom ? height - 0.01F : 0.01F)) / atlasHeight;
            buf.addVertex(rx/16f, y/16f, rz/16f).setColor(-1).setUv(sprite.getU(tu), sprite.getV(tv))
                    .setNormal(normal.getStepX(), normal.getStepY(), normal.getStepZ());
        }
        return buf.bakeQuad();
    }

    Surfaces part(BlockPos pos, Direction front, IOSideConfig mode) {
        Part part = parts.get(pos);
        return part == null ? EMPTY : part.get(front, mode);
    }

    public static void draw(String key, String group, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        MachineMesh model = MODELS.get(key);
        if (model == null) return;
        var quads = model.motion.get(group);
        if (quads == null) return;
        var buffer = buffers.getBuffer(RenderType.cutoutMipped());
        for (var quad : quads) buffer.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, overlay);
    }

    static void preview(CtcMultiblockStructure structure, float scale, float x, float y, float z,
                        List<BakedQuad> metal, List<BakedQuad> glass) {
        MachineMesh model = MODELS.get(structure.machineKey());
        if (model == null) return;
        Matrix4f base = new Matrix4f().translation(x,y,z).scale(scale);
        boolean bank = structure instanceof HvCapacitorStructure;
        for (var entry : model.parts.entrySet()) {
            BlockPos pos = entry.getKey();
            var port = bank ? HvCapacitorStructure.findPort(pos) : null;
            var part = entry.getValue().get(Direction.NORTH, port == null ? null : port.defaultMode());
            var tx = QuadTransformers.applying(new Transformation(new Matrix4f(base)
                    .translate(pos.getX(), pos.getY(), pos.getZ())));
            for (var q : part.metal()) metal.add(tx.process(q));
            for (var q : part.glass()) glass.add(tx.process(q));
        }
        var tx = QuadTransformers.applying(new Transformation(base));
        for (var q : model.resting) metal.add(tx.process(q));
    }
}
