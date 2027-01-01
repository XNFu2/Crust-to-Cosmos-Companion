package com.xnfu.crust_to_cosmos.compat.jei;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * Standalone JEI info category for {@code crust_to_cosmos:ig_associated_vein} placements.
 * IG's own geology tab is bound to {@code GeologyMaterial} / {@code IGGeoRecipe}, so these
 * material-less supplement veins are rendered from their KubeJS JSON definitions instead.
 */
public class AssociatedVeinJeiCategory implements IRecipeCategory<AssociatedVeinInfo> {
    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "associated_vein");
    public static final RecipeType<AssociatedVeinInfo> RECIPE_TYPE =
            new RecipeType<>(UID, AssociatedVeinInfo.class);

    private static final int WIDTH = 224;
    private static final int HEIGHT = 136;
    private static final int HOST_X = 6;
    private static final int ORE_X = 30;
    private static final int ORE_STEP = 22;
    private static final int MAX_ORES = 5;
    private static final int ROW_START = 64;
    private static final int ROW_STEP = 38;
    private static final int MAX_ROWS = 2;

    private final IDrawable icon;
    private final IDrawable slotDrawable;

    public AssociatedVeinJeiCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(ModRegistry.GEOLOGICAL_RADAR_ITEM.get()));
        this.slotDrawable = guiHelper.getSlotDrawable();
    }

    @Override
    public RecipeType<AssociatedVeinInfo> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.crust_to_cosmos.associated_vein");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(AssociatedVeinInfo recipe) {
        ResourceLocation parsed = ResourceLocation.tryParse(recipe.id());
        return parsed != null ? parsed : UID;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AssociatedVeinInfo recipe, IFocusGroup focuses) {
        int rows = Math.min(MAX_ROWS, recipe.hosts().size());
        for (int row = 0; row < rows; row++) {
            AssociatedVeinInfo.Host host = recipe.hosts().get(row);
            int y = ROW_START + row * ROW_STEP;
            ItemStack hostStack = stackFor(host.block());
            if (!hostStack.isEmpty()) {
                builder.addSlot(RecipeIngredientRole.INPUT, HOST_X, y)
                        .setBackground(slotDrawable, -1, -1)
                        .addItemStack(hostStack)
                        .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                                Component.translatable("jei.crust_to_cosmos.associated_vein.host_tooltip",
                                        hostStack.getHoverName()).withStyle(ChatFormatting.GRAY)));
            }
            int total = Math.max(1, host.totalWeight());
            int slot = 0;
            for (AssociatedVeinInfo.Ore ore : host.ores()) {
                if (slot >= MAX_ORES) break;
                ItemStack oreStack = stackFor(ore.block());
                if (oreStack.isEmpty()) continue;
                int x = ORE_X + slot * ORE_STEP;
                String percent = String.format(Locale.ROOT, "%.1f%%", ore.weight() * 100.0 / total);
                builder.addSlot(RecipeIngredientRole.OUTPUT, x, y)
                        .setBackground(slotDrawable, -1, -1)
                        .addItemStack(oreStack)
                        .addRichTooltipCallback((view, tooltip) -> {
                            tooltip.add(Component.translatable("jei.crust_to_cosmos.associated_vein.ore_tooltip",
                                    oreStack.getHoverName(), ore.weight(), total, percent)
                                    .withStyle(ChatFormatting.GOLD));
                            tooltip.add(Component.translatable("jei.crust_to_cosmos.associated_vein.weight_hint")
                                    .withStyle(ChatFormatting.GRAY));
                        });
                slot++;
            }
        }
    }

    @Override
    public void draw(AssociatedVeinInfo recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g,
                     double mouseX, double mouseY) {
        g.fill(0, 0, WIDTH, HEIGHT, 0xFF2B2F36);
        g.fill(1, 1, WIDTH - 1, HEIGHT - 1, 0xFF383E47);

        Font font = Minecraft.getInstance().font;
        g.drawString(font, veinName(recipe), 6, 4, 0xFFFFB74D, false);
        g.drawString(font, Component.translatable("jei.crust_to_cosmos.associated_vein.dimension",
                dimensionName(recipe.dimension())).getString(), 6, 16, 0xFFB0BEC5, false);
        String rarity = recipe.rarityChance() > 0
                ? Component.translatable("jei.crust_to_cosmos.associated_vein.rarity", recipe.rarityChance()).getString()
                : Component.translatable("jei.crust_to_cosmos.associated_vein.rarity_unknown").getString();
        g.drawString(font, rarity, 6, 27, 0xFFB0BEC5, false);
        g.drawString(font, heightText(recipe.height()), 6, 38, 0xFFB0BEC5, false);
        g.drawString(font, shapeText(recipe), 6, 49, 0xFFB0BEC5, false);

        int rows = Math.min(MAX_ROWS, recipe.hosts().size());
        for (int row = 0; row < rows; row++) {
            AssociatedVeinInfo.Host host = recipe.hosts().get(row);
            int y = ROW_START + row * ROW_STEP;
            drawScaled(g, font, displayName(host.block()).getString(), 140, y + 4, 0.72f, 0xFF90A4AE);
            int total = Math.max(1, host.totalWeight());
            int slot = 0;
            for (AssociatedVeinInfo.Ore ore : host.ores()) {
                if (slot >= MAX_ORES) break;
                if (stackFor(ore.block()).isEmpty()) continue;
                int x = ORE_X + slot * ORE_STEP;
                String percent = Math.round(ore.weight() * 100.0 / total) + "%";
                drawScaled(g, font, percent, x + 1, y + 19, 0.58f, 0xFFB0BEC5);
                slot++;
            }
        }
    }

    private static void drawScaled(GuiGraphics g, Font font, String text, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private static Component veinName(AssociatedVeinInfo recipe) {
        String name = recipe.name();
        String fallback = prettify(name);
        return Component.translatableWithFallback(
                "jei.crust_to_cosmos.associated_vein.vein." + name, fallback);
    }

    private static String prettify(String name) {
        String[] parts = name.split("_");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!builder.isEmpty()) builder.append(' ');
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) builder.append(part.substring(1));
        }
        return builder.isEmpty() ? name : builder.toString();
    }

    private static Component dimensionName(String id) {
        return Component.translatableWithFallback(
                "jei.crust_to_cosmos.associated_vein.dimension." + id.replace(':', '.'), id);
    }

    private static Component patternName(String pattern) {
        return Component.translatableWithFallback(
                "jei.crust_to_cosmos.associated_vein.pattern." + pattern, pattern);
    }

    private static Component heightmapName(String heightmap) {
        return Component.translatableWithFallback(
                "jei.crust_to_cosmos.associated_vein.heightmap." + heightmap, heightmap);
    }

    private static String heightText(AssociatedVeinInfo.Height height) {
        return switch (height.kind()) {
            case ABSOLUTE -> Component.translatable("jei.crust_to_cosmos.associated_vein.height_absolute",
                    height.min(), height.max()).getString();
            case HEIGHTMAP_OFFSET -> Component.translatable("jei.crust_to_cosmos.associated_vein.height_offset",
                    heightmapName(height.heightmap()), height.min(), height.max()).getString();
            case UNKNOWN -> Component.translatable("jei.crust_to_cosmos.associated_vein.height_unknown").getString();
        };
    }

    private static String shapeText(AssociatedVeinInfo recipe) {
        double percent = recipe.density() * 100.0;
        String density = String.format(Locale.ROOT, "%.1f", percent);
        if (density.endsWith(".0")) density = density.substring(0, density.length() - 2);
        density += "%";
        return Component.translatable("jei.crust_to_cosmos.associated_vein.shape",
                patternName(recipe.pattern()), recipe.size(), recipe.halfHeight(), density).getString();
    }

    private static ItemStack stackFor(String id) {
        try {
            ResourceLocation location = ResourceLocation.tryParse(id);
            if (location == null) return ItemStack.EMPTY;
            Item item = BuiltInRegistries.ITEM.getOptional(location).orElse(null);
            return item != null ? new ItemStack(item) : ItemStack.EMPTY;
        } catch (RuntimeException ignored) {
            return ItemStack.EMPTY;
        }
    }

    private static Component displayName(String id) {
        ItemStack stack = stackFor(id);
        return stack.isEmpty() ? Component.literal(id) : stack.getHoverName();
    }
}
