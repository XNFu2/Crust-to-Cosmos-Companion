package com.xnfu.crust_to_cosmos.compat.xaero;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.set.WaypointSet;
import xaero.hud.minimap.world.MinimapWorld;
import xaero.hud.minimap.world.MinimapWorldManager;
import xaero.hud.path.XaeroPath;

import java.io.IOException;
import java.util.Locale;

/**
 * One-click Xaero Minimap waypoint creation helper with dimension coordinate handling and duplicate detection.
 */
public final class XaeroWaypointHelper {
    private XaeroWaypointHelper() {
    }

    public static void addVeinWaypoint(DiscoveredVein vein) {
        Minecraft mc = Minecraft.getInstance();
        if (vein == null || mc.player == null) {
            return;
        }
        if (!XaeroCompat.isMinimapLoaded()) {
            mc.player.displayClientMessage(
                    Component.translatable("message.crust_to_cosmos.veinmap.waypoint_no_minimap")
                            .withStyle(ChatFormatting.RED),
                    false
            );
            return;
        }
        try {
            Impl.addWaypoint(mc, vein);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Failed to create Xaero waypoint", t);
            mc.player.displayClientMessage(
                    Component.translatable("message.crust_to_cosmos.veinmap.waypoint_failed")
                            .withStyle(ChatFormatting.RED),
                    false
            );
        }
    }

    private static final class Impl {
        private static void addWaypoint(Minecraft mc, DiscoveredVein vein) {
            MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
            if (session == null) {
                mc.player.displayClientMessage(
                        Component.translatable("message.crust_to_cosmos.veinmap.waypoint_failed")
                                .withStyle(ChatFormatting.RED),
                        false
                );
                return;
            }

            MinimapWorldManager worldManager = session.getWorldManager();
            ResourceKey<Level> veinDimKey = ResourceKey.create(Registries.DIMENSION, vein.key().dimension());
            MinimapWorld targetWorld = resolveTargetWorld(session, worldManager, veinDimKey);
            if (targetWorld == null) {
                mc.player.displayClientMessage(
                        Component.translatable("message.crust_to_cosmos.veinmap.waypoint_failed")
                                .withStyle(ChatFormatting.RED),
                        false
                );
                return;
            }

            WaypointSet set = targetWorld.getCurrentWaypointSet();
            if (set == null) {
                targetWorld.addWaypointSet(MinimapWorld.DEFAULT_SET);
                set = targetWorld.getCurrentWaypointSet();
            }
            if (set == null) {
                return;
            }

            BlockPos pos = vein.centerPos();
            int wx = pos.getX();
            int wy = pos.getY();
            int wz = pos.getZ();

            // Dimension coordinate conversion if target world dimension differs from vein dimension
            ResourceKey<Level> worldDim = targetWorld.getDimId();
            if (worldDim != null && !worldDim.equals(veinDimKey)) {
                double veinScale = veinDimKey.equals(Level.NETHER) ? 8.0D : 1.0D;
                double targetScale = session.getDimensionHelper().getDimCoordinateScale(targetWorld);
                if (targetScale > 0.0D && veinScale != targetScale) {
                    double factor = veinScale / targetScale;
                    wx = (int) Math.round(wx * factor);
                    wz = (int) Math.round(wz * factor);
                }
            }

            String mineralName = VeinDisplayHelper.getDisplayName(vein).getString();
            String gradeName = Component.translatable(vein.grade().getTranslationKey()).getString();
            String wpName = mineralName + " (" + gradeName + ")";

            // Duplicate check within 8 blocks horizontally
            for (Waypoint existing : set.getWaypoints()) {
                if (existing == null) {
                    continue;
                }
                int dx = Math.abs(existing.getX() - wx);
                int dz = Math.abs(existing.getZ() - wz);
                if (dx <= 8 && dz <= 8 && existing.getName() != null
                        && existing.getName().toLowerCase(Locale.ROOT).contains(mineralName.toLowerCase(Locale.ROOT))) {
                    mc.player.displayClientMessage(
                            Component.translatable("message.crust_to_cosmos.veinmap.waypoint_exists", wpName)
                                    .withStyle(ChatFormatting.YELLOW),
                            false
                    );
                    return;
                }
            }

            String initials = buildInitials(mineralName);
            WaypointColor color = pickNearestWaypointColor(VeinDisplayHelper.getCachedThemeColor(vein));
            Waypoint waypoint = new Waypoint(wx, wy, wz, wpName, initials, color, WaypointPurpose.NORMAL);
            set.add(waypoint);

            try {
                session.getWorldManagerIO().saveWorld(targetWorld);
            } catch (IOException e) {
                CrustToCosmosCompanion.LOGGER.warn("[CTC VeinMap] Saved waypoint in memory, but failed writing file", e);
            }

            mc.player.displayClientMessage(
                    Component.translatable("message.crust_to_cosmos.veinmap.waypoint_added", wpName, wx, wy, wz)
                            .withStyle(ChatFormatting.GREEN),
                    false
            );
        }

        private static MinimapWorld resolveTargetWorld(
                MinimapSession session,
                MinimapWorldManager worldManager,
                ResourceKey<Level> veinDimKey
        ) {
            MinimapWorld current = worldManager.getCurrentWorld();
            if (current != null && veinDimKey.equals(current.getDimId())) {
                return current;
            }
            try {
                XaeroPath rootPath = session.getWorldState().getCurrentRootContainerPath();
                if (rootPath != null) {
                    String dimDir = session.getDimensionHelper().getDimensionDirectoryName(veinDimKey);
                    if (dimDir != null && !dimDir.isEmpty()) {
                        XaeroPath dimContainerPath = rootPath.resolve(dimDir);
                        MinimapWorld dimWorld = worldManager.getCurrentWorld(dimContainerPath);
                        if (dimWorld != null) {
                            return dimWorld;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return current;
        }

        private static String buildInitials(String name) {
            if (name == null || name.isBlank()) {
                return "V";
            }
            String trimmed = name.trim();
            int firstCp = trimmed.codePointAt(0);
            String first = new String(Character.toChars(firstCp)).toUpperCase(Locale.ROOT);
            // For CJK single-character initials look cleanest; for ASCII take up to 2 letters
            if (Character.UnicodeScript.of(firstCp) == Character.UnicodeScript.HAN) {
                return first;
            }
            if (trimmed.length() >= 2) {
                return trimmed.substring(0, 2).toUpperCase(Locale.ROOT);
            }
            return first;
        }

        private static WaypointColor pickNearestWaypointColor(int rgb) {
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            WaypointColor best = WaypointColor.GOLD;
            int bestDist = Integer.MAX_VALUE;
            for (WaypointColor wc : WaypointColor.values()) {
                int hex = wc.getHex();
                int wr = (hex >> 16) & 0xFF;
                int wg = (hex >> 8) & 0xFF;
                int wb = hex & 0xFF;
                int dist = (r - wr) * (r - wr) + (g - wg) * (g - wg) + (b - wb) * (b - wb);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = wc;
                }
            }
            return best;
        }
    }
}
