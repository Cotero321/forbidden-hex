package com.example.akaishi.forbidden.ritual;

import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** 仪式方块共用的方块状态属性。FORMED 只由结构识别写入。 */
public final class RitualProperties {
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    public static final EnumProperty<RitualCategory> CATEGORY = EnumProperty.create("category", RitualCategory.class);

    private RitualProperties() {
    }
}
