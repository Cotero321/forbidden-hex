package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The held OBJ meshes share the original Geo face UVs; those UVs identify their material regions. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SageArmorSurfaces {
    private record Region(float u0, float v0, float u1, float v1, int layer) { }
    private static final Map<ArmorStyle, List<Region>> REGIONS = new EnumMap<>(ArmorStyle.class);
    private SageArmorSurfaces() { }

    @SubscribeEvent public static void reload(ModelEvent.ModifyBakingResult event) { REGIONS.clear(); }

    public static int layer(ItemStack stack, BakedQuad quad) {
        if (!(stack.getItem() instanceof ForgedArmorItem armor)) return 0;
        var sprite = quad.getSprite();
        float u0 = Float.POSITIVE_INFINITY, v0 = u0, u1 = Float.NEGATIVE_INFINITY, v1 = u1;
        int[] vertices = quad.getVertices();
        for (int vertex = 0; vertex < 4; vertex++) {
            float u = (Float.intBitsToFloat(vertices[vertex * 8 + 4]) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (Float.intBitsToFloat(vertices[vertex * 8 + 5]) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            u0 = Math.min(u0,u); v0 = Math.min(v0,v); u1 = Math.max(u1,u); v1 = Math.max(v1,v);
        }
        for (Region region : REGIONS.computeIfAbsent(armor.style(), SageArmorSurfaces::load)) {
            if (Math.abs(region.u0()-u0)<.0012f && Math.abs(region.v0()-v0)<.0012f
                    && Math.abs(region.u1()-u1)<.0012f && Math.abs(region.v1()-v1)<.0012f) return region.layer();
        }
        return 0;
    }

    private static List<Region> load(ArmorStyle style) {
        var id = new ResourceLocation(AkaishiMod.MOD_ID, "geo/armor/forged_" + style.id() + ".geo.json");
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(id)) {
            var geometry = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            var description = geometry.getAsJsonObject("description");
            float width = description.get("texture_width").getAsFloat(), height = description.get("texture_height").getAsFloat();
            var result = new ArrayList<Region>();
            for (var element : geometry.getAsJsonArray("bones")) {
                var bone = element.getAsJsonObject();
                String name = bone.get("name").getAsString();
                int layer = name.endsWith("_secondary") ? 3 : name.endsWith("_metal") ? 1
                        : name.endsWith("_leather") ? 4 : name.endsWith("_thread") ? 5 : name.endsWith("_silk") ? 6 : 0;
                if (!bone.has("cubes")) continue;
                for (var cube : bone.getAsJsonArray("cubes")) {
                    var uv = cube.getAsJsonObject().get("uv");
                    if (!uv.isJsonObject()) continue;
                    for (var face : uv.getAsJsonObject().entrySet()) {
                        var value = face.getValue().getAsJsonObject();
                        var origin = value.getAsJsonArray("uv");
                        var size = value.getAsJsonArray("uv_size");
                        float x = origin.get(0).getAsFloat(), y = origin.get(1).getAsFloat();
                        float w = size.get(0).getAsFloat(), h = size.get(1).getAsFloat();
                        int faceLayer = style == ArmorStyle.HEAVY && name.equals("armorBody_metal") && face.getKey().equals("south") ? 2 : layer;
                        result.add(new Region(Math.min(x,x+w)/width,Math.min(y,y+h)/height,
                                Math.max(x,x+w)/width,Math.max(y,y+h)/height,faceLayer));
                    }
                }
            }
            return List.copyOf(result);
        } catch (java.io.IOException | RuntimeException exception) {
            com.mojang.logging.LogUtils.getLogger().warn("Sage held-armor regions unavailable for {}; base retained", style, exception);
            return List.of();
        }
    }
}
