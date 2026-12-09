package com.example.akaishi.forbidden.equipment;

import com.google.gson.JsonPrimitive;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class EquipmentTraitText {
    private EquipmentTraitText() { }

    public static Component name(String trait) {
        String key = EquipmentBalance.table("traitKeys").get(trait).getAsString();
        return Component.translatable("trait.forbidden_hex." + key);
    }

    public static void armorDetails(String trait, List<Component> tooltip) {
        String key = EquipmentBalance.table("traitKeys").get(trait).getAsString();
        tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_armor.when." + key)
                .withStyle(ChatFormatting.GRAY));
        var name = new JsonPrimitive(trait);
        for (var entry : EquipmentBalance.table("sharedPools").entrySet()) {
            var pool = entry.getValue().getAsJsonObject();
            var members = pool.getAsJsonArray("members");
            if (members == null || !members.contains(name)) continue;
            String label = "tooltip.forbidden_hex.forged_armor.pool." + entry.getKey();
            String limit = pool.get("cap").getAsString();
            var line = pool.has("trait_subcap") ? Component.translatable(label, pool.get("trait_subcap").getAsString(), limit)
                    : pool.has("total_cap") ? Component.translatable(label, limit, pool.get("total_cap").getAsString())
                    : Component.translatable(label, limit);
            tooltip.add(line.withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
