package com.xnfu.crust_to_cosmos.client.multiblock;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcStructureRegistry;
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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Dynamic 3D miniature item {@link BakedModel} for JEI Multiblocks and inventory icons.
 * Loader ID: {@code crust_to_cosmos:multiblock_item}.
 * Lazily bakes a culled, normalized miniature mesh of the real formed multiblock
 * (including IE/IG native block textures, glass windows, and directional port collars)
 * and invalidates automatically on resource pack reloads.
 */
public final class CtcMultiblockItemBakedModel implements BakedModel {
    public static final ResourceLocation LOADER_ID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "multiblock_item");

    private static final Map<String, CtcMultiblockItemBakedModel> ACTIVE_BY_KEY =
            new ConcurrentHashMap<>();

    private final String machineKey;
    private final ItemTransforms transforms;
    private final TextureAtlasSprite particleSprite;

    private volatile @Nullable BakedMesh cachedMesh;
    private @Nullable BakedModel cutoutPassModel;
    private @Nullable BakedModel translucentPassModel;

    private record BakedMesh(List<BakedQuad> cutoutQuads, List<BakedQuad> translucentQuads) {
    }

    public CtcMultiblockItemBakedModel(String machineKey, ItemTransforms transforms, TextureAtlasSprite particleSprite) {
        this.machineKey = machineKey;
        this.transforms = transforms;
        this.particleSprite = particleSprite;
        ACTIVE_BY_KEY.put(machineKey, this);
    }

    public static void invalidateAllCaches() {
        for (CtcMultiblockItemBakedModel model : ACTIVE_BY_KEY.values()) {
            model.cachedMesh = null;
        }
    }

    private BakedMesh getOrBuildMesh() {
        BakedMesh mesh = cachedMesh;
        if (mesh != null) {
            return mesh;
        }
        synchronized (this) {
            mesh = cachedMesh;
            if (mesh != null) {
                return mesh;
            }
            CtcMultiblockStructure structure = CtcStructureRegistry.get(machineKey);
            if (structure == null) {
                mesh = new BakedMesh(List.of(), List.of());
                cachedMesh = mesh;
                return mesh;
            }
            List<BakedQuad> cutout = new ArrayList<>();
            List<BakedQuad> translucent = new ArrayList<>();

            int maxDim = Math.max(structure.sizeX(), Math.max(structure.sizeY(), structure.sizeZ()));
            float scale = 1.0F / Math.max(1, maxDim);
            float originX = 0.5F - (structure.sizeX() * 0.5F) * scale;
            float originY = 0.5F - (structure.sizeY() * 0.5F) * scale;
            float originZ = 0.5F - (structure.sizeZ() * 0.5F) * scale;

            MachineMesh.preview(structure, scale, originX, originY, originZ, cutout, translucent);
            mesh = new BakedMesh(List.copyOf(cutout), List.copyOf(translucent));
            cachedMesh = mesh;
            return mesh;
        }
    }

    private BakedModel getCutoutPass() {
        if (cutoutPassModel == null) {
            cutoutPassModel = new PassModel(this, false);
        }
        return cutoutPassModel;
    }

    private BakedModel getTranslucentPass() {
        if (translucentPassModel == null) {
            translucentPassModel = new PassModel(this, true);
        }
        return translucentPassModel;
    }

    @Override
    public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
        BakedMesh mesh = getOrBuildMesh();
        if (mesh.translucentQuads().isEmpty()) {
            return List.of(getCutoutPass());
        }
        return List.of(getCutoutPass(), getTranslucentPass());
    }

    @Override
    public List<RenderType> getRenderTypes(ItemStack itemStack, boolean fabulous) {
        return List.of(Sheets.cutoutBlockSheet());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return side == null ? getOrBuildMesh().cutoutQuads() : List.of();
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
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

    @Override
    public ItemTransforms getTransforms() {
        return transforms;
    }

    private static final class PassModel implements BakedModel {
        private final CtcMultiblockItemBakedModel parent;
        private final boolean translucent;

        PassModel(CtcMultiblockItemBakedModel parent, boolean translucent) {
            this.parent = parent;
            this.translucent = translucent;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            if (side != null) {
                return List.of();
            }
            BakedMesh mesh = parent.getOrBuildMesh();
            return translucent ? mesh.translucentQuads() : mesh.cutoutQuads();
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack itemStack, boolean fabulous) {
            return List.of(translucent ? Sheets.translucentCullBlockSheet() : Sheets.cutoutBlockSheet());
        }

        @Override
        public boolean useAmbientOcclusion() {
            return false;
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
            return parent.particleSprite;
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }

        @Override
        public ItemTransforms getTransforms() {
            return parent.transforms;
        }
    }

    public static final class Loader implements IGeometryLoader<Geometry> {
        public static final Loader INSTANCE = new Loader();

        @Override
        public Geometry read(JsonObject json, JsonDeserializationContext ctx) {
            String machine = json.has("machine") ? json.get("machine").getAsString() : "hv_capacitor_bank";
            return new Geometry(machine);
        }
    }

    public static final class Geometry implements IUnbakedGeometry<Geometry> {
        private final String machineKey;

        public Geometry(String machineKey) {
            this.machineKey = machineKey;
        }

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
            return new CtcMultiblockItemBakedModel(machineKey, context.getTransforms(), sprite);
        }
    }
}
