package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.familiar.entity.FamiliarMaterialColors;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;

/**
 * 法杖部件按材料染色（2026-12-06 部件 v2）。
 *
 * <p>图标与 3D 部件模型都用灰度底图，tint 0 取目录色；目录色为 -1 时取锻造装甲共用的材料色。
 * 其余 tint（活化叠光）不染色。
 */
public final class WandPartColors {
    private WandPartColors() { }

    public static int colorOf(WandPartCatalog.Entry entry) {
        if (entry.color() != -1) return entry.color();
        int material = FamiliarMaterialColors.colorOf(entry.materialItem());
        return material == -1 ? 0xFFFFFF : material;
    }

    public static void register(RegisterColorHandlersEvent.Item event) {
        for (WandPartCatalog.Entry entry : WandPartCatalog.all().values()) {
            var supplier = AkaishiWandItems.part(entry.id());
            if (supplier == null) continue;
            int color = colorOf(entry);
            Item item = supplier.get();
            event.register((stack, tintIndex) -> tintIndex == 0 ? color : -1, item);
        }
    }
}
