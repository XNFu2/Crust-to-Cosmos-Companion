package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.compat.xaero.XaeroWaypointHelper;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import xaero.lib.client.gui.widget.Tooltip;
import xaero.map.element.render.ElementReader;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * World Map element reader providing interaction hitboxes, category-aware multi-line Tooltip
 * (using " \n " delimiter to prevent XaeroLib [LF] glyphs), and native 4-item RightClickOption menu.
 */
public final class IgVeinWorldMapReader extends ElementReader<DiscoveredVein, IgVeinRenderContext, IgVeinWorldMapRenderer> {
    private static final int HALF_BOX = 9;

    @Override
    public boolean isHidden(DiscoveredVein element, IgVeinRenderContext context) {
        return element == null || !ClientVeinCache.isShowOverlay() || !ClientVeinCache.matchesFilter(element);
    }

    @Override
    public double getRenderX(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return element.centerPos().getX() + 0.5D;
    }

    @Override
    public double getRenderY(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return element.centerPos().getY() + 0.5D;
    }

    @Override
    public boolean hasYCoordinate() {
        return true;
    }

    @Override
    public double getRenderZ(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return element.centerPos().getZ() + 0.5D;
    }

    @Override
    public int getInteractionBoxLeft(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return -HALF_BOX;
    }

    @Override
    public int getInteractionBoxRight(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return HALF_BOX;
    }

    @Override
    public int getInteractionBoxTop(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return -HALF_BOX;
    }

    @Override
    public int getInteractionBoxBottom(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return HALF_BOX;
    }

    @Override
    public int getRenderBoxLeft(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return -48;
    }

    @Override
    public int getRenderBoxRight(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return 48;
    }

    @Override
    public int getRenderBoxTop(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return -14;
    }

    @Override
    public int getRenderBoxBottom(DiscoveredVein element, IgVeinRenderContext context, float partialTicks) {
        return 26;
    }

    @Override
    public int getLeftSideLength(DiscoveredVein element, Minecraft mc) {
        return mc.font.width(getMenuName(element));
    }

    @Override
    public String getMenuName(DiscoveredVein element) {
        return VeinDisplayHelper.getDisplayName(element).getString();
    }

    @Override
    public String getFilterName(DiscoveredVein element) {
        return getMenuName(element) + " " + element.key().mineralId();
    }

    @Override
    public int getMenuTextFillLeftPadding(DiscoveredVein element) {
        return 4;
    }

    @Override
    public int getRightClickTitleBackgroundColor(DiscoveredVein element) {
        int rgb = VeinDisplayHelper.getCachedThemeColor(element);
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    @Override
    public boolean shouldScaleBoxWithOptionalScale() {
        return false;
    }

    @Override
    public boolean isInteractable(ElementRenderLocation location, DiscoveredVein element) {
        return location == ElementRenderLocation.WORLD_MAP && element != null;
    }

    @Override
    public boolean isRightClickValid(DiscoveredVein element) {
        return element != null;
    }

    @Override
    public Tooltip getTooltip(DiscoveredVein element, IgVeinRenderContext context, boolean overMenu) {
        if (element == null) {
            return null;
        }
        VeinCategory category = element.key().category();
        Component displayName = VeinDisplayHelper.getDisplayName(element);
        Component categoryName = Component.translatable(category.getTranslationKey());
        BlockPos pos = element.centerPos();

        ChatFormatting titleColor = switch (category) {
            case IE_MINERAL -> ChatFormatting.GOLD;
            case IP_RESERVOIR -> ChatFormatting.AQUA;
            case IG_ORE -> ChatFormatting.GREEN;
        };

        MutableComponent text = Component.empty()
                .append(displayName.copy().withStyle(titleColor, ChatFormatting.BOLD))
                .append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.category", categoryName)
                        .withStyle(ChatFormatting.GRAY));

        if (!element.primaryMineral().isEmpty()) {
            Component primaryName = VeinDisplayHelper.getPrimaryName(element);
            String primaryKey = category == VeinCategory.IP_RESERVOIR
                    ? "veinmap.crust_to_cosmos.tooltip.fluid"
                    : "veinmap.crust_to_cosmos.tooltip.primary";
            text.append(Component.literal(" \n "))
                    .append(Component.translatable(primaryKey, primaryName)
                            .withStyle(ChatFormatting.AQUA));
        }

        List<String> associates = element.associates();
        if (!associates.isEmpty()) {
            StringJoiner joiner = new StringJoiner(", ");
            for (String assoc : associates) {
                joiner.add(VeinDisplayHelper.getAssociateName(category, assoc).getString());
            }
            text.append(Component.literal(" \n "))
                    .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.associates", joiner.toString())
                            .withStyle(ChatFormatting.GRAY));
        }

        text.append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.coords", pos.getX(), pos.getY(), pos.getZ())
                        .withStyle(ChatFormatting.WHITE));

        Component gradeName = Component.translatable(element.grade().getTranslationKey());
        text.append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.grade", gradeName)
                        .withStyle(ChatFormatting.GREEN));

        switch (category) {
            case IE_MINERAL -> {
                if (element.capacity() > 0L) {
                    int pct = (int) Math.round(element.amount() * 100.0D / element.capacity());
                    text.append(Component.literal(" \n "))
                            .append(Component.translatable(
                                    "veinmap.crust_to_cosmos.tooltip.yield",
                                    element.amount(),
                                    element.capacity(),
                                    pct
                            ).withStyle(ChatFormatting.YELLOW));
                }
            }
            case IP_RESERVOIR -> {
                if (element.isInfinite()) {
                    text.append(Component.literal(" \n "))
                            .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.fluid_infinite")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE));
                } else if (element.capacity() > 0L) {
                    int pct = (int) Math.round(element.amount() * 100.0D / element.capacity());
                    text.append(Component.literal(" \n "))
                            .append(Component.translatable(
                                    "veinmap.crust_to_cosmos.tooltip.fluid_amount",
                                    VeinDisplayHelper.formatAmountCompact(element.amount()),
                                    VeinDisplayHelper.formatAmountCompact(element.capacity()),
                                    pct
                            ).withStyle(ChatFormatting.YELLOW));
                }
            }
            case IG_ORE -> text.append(Component.literal(" \n "))
                    .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.count", element.oreCount())
                            .withStyle(ChatFormatting.YELLOW));
        }

        Component statusComp = Component.translatable(
                element.depleted()
                        ? "veinmap.crust_to_cosmos.status.depleted"
                        : "veinmap.crust_to_cosmos.status.active"
        ).withStyle(element.depleted() ? ChatFormatting.RED : ChatFormatting.GREEN);
        text.append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.status", statusComp)
                        .withStyle(ChatFormatting.GRAY));

        Component sourceComp = Component.translatable(element.source().getTranslationKey());
        text.append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.source", sourceComp)
                        .withStyle(ChatFormatting.DARK_GRAY));

        text.append(Component.literal(" \n "))
                .append(Component.translatable("veinmap.crust_to_cosmos.tooltip.dimension", element.key().dimension().toString())
                        .withStyle(ChatFormatting.DARK_GRAY));

        Tooltip tooltip = new Tooltip(text, true);
        tooltip.setAutoLinebreak(false);
        return tooltip;
    }

    @Override
    public ArrayList<RightClickOption> getRightClickOptions(DiscoveredVein element, IRightClickableElement target) {
        ArrayList<RightClickOption> options = new ArrayList<>(4);
        if (element == null) {
            return options;
        }

        options.add(new RightClickOption("veinmap.crust_to_cosmos.menu.add_waypoint", 0, target) {
            @Override
            public void onAction(Screen screen) {
                XaeroWaypointHelper.addVeinWaypoint(element);
            }
        });

        String depletedKey = element.depleted()
                ? "veinmap.crust_to_cosmos.menu.unmark_depleted"
                : "veinmap.crust_to_cosmos.menu.mark_depleted";
        options.add(new RightClickOption(depletedKey, 1, target) {
            @Override
            public void onAction(Screen screen) {
                ModNetwork.sendSetDepletedToServer(element.key(), !element.depleted());
            }
        });

        boolean alreadyPinned = element.key().mineralId().equals(ClientVeinCache.getPinnedMineral());
        String filterKey = alreadyPinned
                ? "veinmap.crust_to_cosmos.menu.unfilter_mineral"
                : "veinmap.crust_to_cosmos.menu.filter_mineral";
        options.add(new RightClickOption(filterKey, 2, target) {
            @Override
            public void onAction(Screen screen) {
                ClientVeinCache.togglePinnedMineral(element.key().mineralId());
            }
        });

        options.add(new RightClickOption("veinmap.crust_to_cosmos.menu.delete_vein", 3, target) {
            @Override
            public void onAction(Screen screen) {
                ModNetwork.sendDeleteToServer(element.key());
            }
        });

        return options;
    }
}
