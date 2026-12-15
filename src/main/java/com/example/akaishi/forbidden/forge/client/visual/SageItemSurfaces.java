package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.material.SageMaterialIdentity;
import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.ItemSurfaces;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The completed alchemical work: red depth, circulating gold, restrained white-gold highlights. */
public final class SageItemSurfaces {
    private static final ResourceLocation SHADER = id("sage_surface");
    private static final String[] WEAPON_ROLES = {"grip", "head", "wrap", "fastener", "thread"};
    private record Layer(ResourceLocation material, ResourceLocation texture) { }
    private SageItemSurfaces() { }

    public static void registerMaterials() {
        ClientVisualShaders.register(SHADER, Map.of("forbidden_hex_Surface", 0f,
                "forbidden_hex_Derived", 0f, "forbidden_hex_Tiles", 1f, "forbidden_hex_TilesY", 1f,
                "forbidden_hex_GoldSheen", 0f), java.util.Set.of("forbidden_hex_GoldSheen"));
        for (int surface = 0; surface < 4; surface++) {
            for (int derived = 0; derived < 2; derived++) {
                VisualMaterials.register(material(surface, derived != 0, 1),
                        new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA, SHADER,
                                Map.of("forbidden_hex_Surface", (float) surface, "forbidden_hex_Derived", (float) derived)));
            }
            for (int tiles : new int[]{16, 18, 24}) {
                VisualMaterials.register(material(surface, true, tiles),
                        new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA, SHADER,
                                Map.of("forbidden_hex_Surface", (float) surface, "forbidden_hex_Derived", 1f,
                                        "forbidden_hex_Tiles", (float) tiles,
                                        "forbidden_hex_TilesY", tiles == 24 ? 23f : (float) tiles,
                                        "forbidden_hex_GoldSheen", surface == 1 ? .18f : 0f)));
            }
        }
    }

    public static void registerItems() {
        // Selection is per quad, after model overrides. New formal parts using these material identities inherit it.
        BuiltInRegistries.ITEM.forEach(item -> {
            if (!BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(AkaishiMod.MOD_ID)) return;
            boolean selected = SageMaterialIdentity.isSageMaterial(new ItemStack(item))
                    || item instanceof ForgedArmorItem || item instanceof ForgedWeaponItem;
            for (ArmorForgePart part : ArmorForgePart.values()) selected |= item == part.item();
            for (WeaponForgePart part : WeaponForgePart.values()) selected |= item == part.item();
            for (FamiliarPartSlot part : FamiliarPartSlot.ORDER) selected |= item == part.item();
            WandPartCatalog.Entry part = WandPartCatalog.get(BuiltInRegistries.ITEM.getKey(item).getPath());
            selected |= part != null && SageMaterialIdentity.isSageId(part.materialItem());
            if (selected) ItemSurfaces.register(item, new ItemSurfaces.Surface() {
                @Override public void render(ItemSurfaces.Context context) { SageItemSurfaces.render(context); }
            });
        });
    }

    public static ResourceLocation material(int profile, boolean derived, int tiles) {
        return id("sage_surface_" + profile + "_" + (derived ? 1 : 0) + "_" + tiles);
    }

    public static int armorProfile(ItemStack stack, int layer) {
        if (!stack.hasTag()) return -1;
        String key = switch (layer) {
            case 1 -> ForgedArmorItem.METAL;
            case 2 -> stack.getTag().getString(ForgedArmorItem.BACK_PLATE_METAL).isEmpty()
                    ? ForgedArmorItem.METAL : ForgedArmorItem.BACK_PLATE_METAL;
            case 3 -> stack.getTag().getString(ForgedArmorItem.SECONDARY_METAL).isEmpty()
                    ? ForgedArmorItem.METAL : ForgedArmorItem.SECONDARY_METAL;
            case 4 -> ForgedArmorItem.LEATHER;
            case 5 -> ForgedArmorItem.THREAD;
            case 6, 7 -> ForgedArmorItem.SILK;
            default -> null;
        };
        return key == null ? -1 : SageMaterialIdentity.profile(stack.getTag().getString(key));
    }

    private static int profile(ItemStack stack, BakedQuad quad) {
        int raw = SageMaterialIdentity.profile(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (raw >= 0) return raw;
        if (stack.getItem() instanceof ForgedArmorItem) return armorProfile(stack,
                quad.getTintIndex() >= 100 ? quad.getTintIndex() - 100 : SageArmorSurfaces.layer(stack, quad));
        if (stack.getItem() instanceof ForgedWeaponItem) {
            int tint = quad.getTintIndex();
            return tint < 0 || tint >= WEAPON_ROLES.length ? -1
                    : SageMaterialIdentity.profile(itemId(ForgedWeaponItem.componentMaterial(stack, WEAPON_ROLES[tint])));
        }
        WeaponForgePart weaponPart = WeaponForgePart.forPart(stack);
        if (weaponPart != null) return SageMaterialIdentity.profile(itemId(weaponPart.material(stack)));
        for (ArmorForgePart part : ArmorForgePart.values())
            if (part.matches(stack)) return SageMaterialIdentity.profile(itemId(part.material(stack)));
        for (FamiliarPartSlot part : FamiliarPartSlot.ORDER)
            if (stack.is(part.item())) return SageMaterialIdentity.profile(itemId(part.material(stack)));
        WandPartCatalog.Entry part = WandPartCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
        return part == null || quad.getTintIndex() != 0 ? -1 : SageMaterialIdentity.profile(part.materialItem());
    }

    private static String itemId(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static void render(ItemSurfaces.Context context) {
        var random = RandomSource.create();
        var quads = new ArrayList<BakedQuad>();
        for (Direction side : Direction.values()) {
            random.setSeed(42L);
            quads.addAll(context.model().getQuads(null, side, random));
        }
        random.setSeed(42L);
        quads.addAll(context.model().getQuads(null, null, random));
        Map<Layer, List<BakedQuad>> layers = new LinkedHashMap<>();
        for (BakedQuad quad : quads) {
            int profile = profile(context.stack(), quad);
            if (profile < 0) continue;
            ResourceLocation sprite = quad.getSprite().contents().name();
            ResourceLocation texture = new ResourceLocation(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
            boolean derived = !SageMaterialIdentity.isSageMaterial(context.stack());
            int tiles = context.stack().getItem() instanceof ForgedArmorItem && quad.getTintIndex() >= 100 ? 24 : 1;
            layers.computeIfAbsent(new Layer(material(profile, derived, tiles), texture), ignored -> new ArrayList<>()).add(quad);
        }
        for (var entry : layers.entrySet()) {
            SurfaceLayers.draw(entry.getKey().material(), entry.getKey().texture(), context.buffers(),
                    context.display() == ItemDisplayContext.GUI
                            || Math.abs(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m33()) > .5f, out -> {
                        for (BakedQuad quad : entry.getValue()) emit(out, context.pose(), quad, context.overlay(), context.light());
                    });
        }
    }

    private static void emit(com.mojang.blaze3d.vertex.VertexConsumer out, PoseStack pose, BakedQuad quad, int overlay, int light) {
        int[] data = quad.getVertices();
        var sprite = quad.getSprite();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            float x = Float.intBitsToFloat(data[offset]);
            float y = Float.intBitsToFloat(data[offset + 1]);
            float z = Float.intBitsToFloat(data[offset + 2]);
            float u = (Float.intBitsToFloat(data[offset + 4]) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (Float.intBitsToFloat(data[offset + 5]) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            out.vertex(pose.last().pose(), x, y, z).color(255,255,255,255).uv(u,v)
                    .overlayCoords(overlay).uv2(light).normal(pose.last().normal(),
                            quad.getDirection().getStepX(), quad.getDirection().getStepY(), quad.getDirection().getStepZ()).endVertex();
        }
    }

    private static ResourceLocation id(String path) { return new ResourceLocation(AkaishiMod.MOD_ID, path); }
}
