package com.xnfu.crust_to_cosmos.client.multiblock;

import blusunrize.immersiveengineering.api.multiblocks.ClientMultiblocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcMultiblockStructure;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified {@link ClientMultiblocks.MultiblockManualData} for all five Crust to Cosmos IE multiblocks.
 * Caches total material counts and a culled 1:1 formed-structure quad mesh (invalidated on resource reload)
 * so Engineer's Manual and jeimultiblocks render smoothly with true formed-state overlays.
 */
public final class CtcMultiblockManualData implements ClientMultiblocks.MultiblockManualData {
    private static final Set<CtcMultiblockManualData> ACTIVE_INSTANCES =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final CtcMultiblockStructure structure;
    private @Nullable NonNullList<ItemStack> cachedMaterials;
    private volatile @Nullable CachedMesh cachedMesh;

    private record CachedMesh(List<BakedQuad> cutoutQuads, List<BakedQuad> translucentQuads) {
    }

    public CtcMultiblockManualData(CtcMultiblockStructure structure) {
        this.structure = structure;
        ACTIVE_INSTANCES.add(this);
    }

    public static void invalidateAllCaches() {
        for (CtcMultiblockManualData data : ACTIVE_INSTANCES) {
            data.cachedMesh = null;
        }
    }

    @Override
    public NonNullList<ItemStack> getTotalMaterials() {
        if (cachedMaterials == null) {
            cachedMaterials = NonNullList.create();
            Map<Item, Integer> counts = new LinkedHashMap<>();
            for (BlockPos pos : structure.getBlueprint().keySet()) {
                BlockState state = structure.getTemplateState(pos);
                if (state.isAir()) {
                    continue;
                }
                Item item = state.getBlock().asItem();
                if (item != Items.AIR) {
                    counts.merge(item, 1, Integer::sum);
                }
            }
            for (Map.Entry<Item, Integer> e : counts.entrySet()) {
                cachedMaterials.add(new ItemStack(e.getKey(), e.getValue()));
            }
        }
        return cachedMaterials;
    }

    @Override
    public boolean canRenderFormedStructure() {
        return true;
    }

    private CachedMesh getOrBuildMesh() {
        CachedMesh mesh = cachedMesh;
        if (mesh != null) {
            return mesh;
        }
        synchronized (this) {
            mesh = cachedMesh;
            if (mesh != null) {
                return mesh;
            }
            List<BakedQuad> cutout = new ArrayList<>();
            List<BakedQuad> translucent = new ArrayList<>();
            MachineMesh.preview(structure, 1.0F, 0.0F, 0.0F, 0.0F, cutout, translucent);
            mesh = new CachedMesh(List.copyOf(cutout), List.copyOf(translucent));
            cachedMesh = mesh;
            return mesh;
        }
    }

    @Override
    public void renderFormedStructure(PoseStack poseStack, MultiBufferSource bufferSource) {
        CachedMesh mesh = getOrBuildMesh();
        PoseStack.Pose last = poseStack.last();
        if (!mesh.cutoutQuads().isEmpty()) {
            VertexConsumer cutoutBuf = bufferSource.getBuffer(RenderType.cutoutMipped());
            for (BakedQuad quad : mesh.cutoutQuads()) {
                cutoutBuf.putBulkData(last, quad, 1.0F, 1.0F, 1.0F, 1.0F,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
        if (!mesh.translucentQuads().isEmpty()) {
            VertexConsumer transBuf = bufferSource.getBuffer(RenderType.translucent());
            for (BakedQuad quad : mesh.translucentQuads()) {
                transBuf.putBulkData(last, quad, 1.0F, 1.0F, 1.0F, 1.0F,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
    }
}
