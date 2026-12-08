package com.example.akaishi.forbidden.forge.compat.jei;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.codex.CodexIdentification;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** A separate JEI ingredient keeps registry names, item tags and translation keys out of anonymous searches. */
record UnidentifiedMaterial(ItemStack specimen, ResourceLocation id) {
    static final IIngredientType<UnidentifiedMaterial> TYPE = new IIngredientType<>() {
        @Override public Class<UnidentifiedMaterial> getIngredientClass() { return UnidentifiedMaterial.class; }
        @Override public String getUid() { return "forbidden_hex:unidentified_material"; }
    };

    static UnidentifiedMaterial of(ItemStack stack, String subtypeUid) {
        var uuid = UUID.nameUUIDFromBytes(subtypeUid.getBytes(StandardCharsets.UTF_8));
        return new UnidentifiedMaterial(stack.copyWithCount(1), new ResourceLocation(AkaishiMod.MOD_ID, "specimen/" + uuid));
    }

    static final class Helper implements IIngredientHelper<UnidentifiedMaterial> {
        @Override public IIngredientType<UnidentifiedMaterial> getIngredientType() { return TYPE; }
        @Override public String getDisplayName(UnidentifiedMaterial value) {
            return CodexIdentification.name(value.specimen()).getString();
        }
        @Override public String getUniqueId(UnidentifiedMaterial value, UidContext context) { return value.id().toString(); }
        @Override public ResourceLocation getResourceLocation(UnidentifiedMaterial value) { return value.id(); }
        @Override public UnidentifiedMaterial copyIngredient(UnidentifiedMaterial value) {
            return new UnidentifiedMaterial(value.specimen().copy(), value.id());
        }
        @Override public String getErrorInfo(UnidentifiedMaterial value) { return value.id().toString(); }
    }

    static final class Renderer implements IIngredientRenderer<UnidentifiedMaterial> {
        @Override public void render(GuiGraphics graphics, UnidentifiedMaterial value) {
            graphics.renderItem(value.specimen(), 0, 0);
        }
        @Override public List<Component> getTooltip(UnidentifiedMaterial value, TooltipFlag flag) {
            return List.of(CodexIdentification.name(value.specimen()), CodexIdentification.description(value.specimen()));
        }
    }
}
