package com.xnfu.crust_to_cosmos.client.multiblock;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.IEProperties;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorState;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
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
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/** A single, already rotated block from the baked machine. */
public final class CtcMultiblockPartBakedModel implements IDynamicBakedModel {
    public static final ResourceLocation LOADER_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblock_part");

    private static final ModelProperty<MachineMesh.Surfaces> PART = new ModelProperty<>();

    private final boolean capacitor;
    private final MachineMesh mesh;
    private final TextureAtlasSprite particleSprite;

    private CtcMultiblockPartBakedModel(String key, MachineMesh mesh, TextureAtlasSprite sprite) {
        capacitor = "hv_capacitor_bank".equals(key);
        this.mesh = mesh;
        particleSprite = sprite;
    }

    @Override
    public ModelData getModelData(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            ModelData modelData
    ) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof IMultiblockBE<?> part) || !state.hasProperty(IEProperties.FACING_HORIZONTAL)) {
            return modelData;
        }
        var helper = part.getHelper();
        if (helper == null) {
            return modelData;
        }
        // A dummy's offset and facing are local. Its master may be in an unloaded chunk.
        BlockPos offset = helper.getPositionInMB();
        if (offset == null) {
            return modelData;
        }
        IOSideConfig mode = null;
        if (capacitor) {
            var port = HvCapacitorStructure.findPort(offset);
            if (port != null) {
                mode = helper.getState() instanceof HvCapacitorState bank
                        ? bank.clientPortConfigs[port.index()] : port.defaultMode();
            }
        }
        return modelData.derive().with(PART,
                mesh.part(offset, state.getValue(IEProperties.FACING_HORIZONTAL), mode)).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        var surfaces = data.get(PART);
        return (surfaces == null ? MachineMesh.EMPTY : surfaces).layers();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        if (side != null) return List.of();
        var surfaces = data.get(PART);
        return surfaces == null ? List.of() : surfaces.forLayer(renderType);
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return particleSprite;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }

    public static final class Loader implements IGeometryLoader<Geometry> {
        public static final Loader INSTANCE = new Loader();

        @Override
        public Geometry read(JsonObject json, JsonDeserializationContext ctx) {
            return new Geometry(json);
        }
    }

    public record Geometry(JsonObject json) implements IUnbakedGeometry<Geometry> {
        @Override
        public BakedModel bake(
                IGeometryBakingContext context,
                ModelBaker baker,
                Function<Material, TextureAtlasSprite> spriteGetter,
                ModelState modelState,
                ItemOverrides overrides
        ) {
            TextureAtlasSprite sprite = spriteGetter.apply(new Material(
                    InventoryMenu.BLOCK_ATLAS,
                    ResourceLocation.fromNamespaceAndPath("immersiveengineering", "block/metal/sheetmetal_steel")
            ));
            return new CtcMultiblockPartBakedModel(json.get("machine").getAsString(), MachineMesh.bake(json, spriteGetter), sprite);
        }
    }
}
