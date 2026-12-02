package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingIngredient;
import com.example.akaishi.forbidden.brewing.BrewingItems;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

abstract class JeiCategory<T> implements IRecipeCategory<T> {
    private final RecipeType<T> type;
    private final Component title;
    private final IDrawable icon;
    private final int width;
    private final int height;
    protected final IDrawable arrow;

    JeiCategory(IGuiHelper gui, RecipeType<T> type, ItemLike machine, Component title, int width, int height) {
        this.type = type;
        this.title = title;
        this.icon = gui.createDrawableItemLike(machine);
        this.width = width;
        this.height = height;
        this.arrow = gui.getRecipeArrow();
    }

    @Override public final RecipeType<T> getRecipeType() { return type; }
    @Override public final Component getTitle() { return title; }
    @Override public final IDrawable getIcon() { return icon; }
    @Override public final int getWidth() { return width; }
    @Override public final int getHeight() { return height; }

    protected static MutableComponent text(String key, Object... args) {
        return Component.translatable("jei.forbidden_hex." + key, args);
    }

    protected static void label(GuiGraphics graphics, Component text, int x, int y) {
        graphics.drawString(Minecraft.getInstance().font, text, x, y, 0x404040, false);
    }

    protected static String sourcePoints(long halfUnits) {
        return halfUnits / 2 + (halfUnits % 2 == 0 ? "" : ".5");
    }

    protected static String percent(double chance) {
        return BigDecimal.valueOf(chance).movePointRight(2).stripTrailingZeros().toPlainString();
    }

    protected static List<ItemStack> displayStacks(BrewingIngredient input) {
        var stacks = new ArrayList<ItemStack>();
        var tag = input.requiredTag();
        for (ItemStack original : input.ingredient().getItems()) {
            if (original.is(BrewingItems.FUME.get())) {
                Stream.concat(Stream.concat(BrewingFumes.NON_EVIL.stream(), BrewingFumes.REFINED.stream()),
                                Stream.of(BrewingFumes.EVIL_BREATH))
                        .map(kind -> {
                            var stack = BrewingFumeItem.create(kind);
                            var tagWithoutKind = tag.copy();
                            tagWithoutKind.remove(BrewingFumeItem.FUME_ID);
                            stack.getOrCreateTag().merge(tagWithoutKind);
                            return stack;
                        })
                        .filter(input::test)
                        .forEach(stacks::add);
            } else {
                ItemStack stack = original.copy();
                if (!tag.isEmpty()) {
                    stack.getOrCreateTag().merge(tag);
                }
                if (input.test(stack)) {
                    stacks.add(stack);
                }
            }
        }
        return stacks;
    }
}
