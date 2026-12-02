package com.example.akaishi.forbidden.unnameable;

import net.minecraft.resources.ResourceLocation;

/**
 * 一名玩家当前所有不可名状来源解析后的结果（规格 v2 §2 多来源规则）：
 * 上限取最高，色偏取最近一次<b>新施加</b>的来源（刷新同一来源不改顺序），任一来源战斗安全即战斗安全。
 *
 * <p>服务端解析后搭理智同步包下发（{@link UnnameableSync}），客户端不需要注册表。
 *
 * @param active               是否有任何来源；false 时其余字段为默认档案值
 * @param ceiling              不安度上限 0~1
 * @param tint                 色偏 RGB，0 = 无
 * @param combatSafe           战斗安全
 * @param onsetSeq             起手序号：每次有起手暴露的施加 +1，客户端据其变化抬高暴露
 * @param onsetExposureSeconds 最近一次起手的暴露秒数
 * @param primary              最近一次新施加的来源 ID（以后窥见轮廓、声音池按它选）；没有来源时为 null
 */
public record UnnameableResolved(boolean active, float ceiling, int tint, boolean combatSafe,
                                 int onsetSeq, int onsetExposureSeconds, ResourceLocation primary, int lowSanityGrade) {

    public static final UnnameableResolved NONE =
            new UnnameableResolved(false, UnnameableProfile.DEFAULT_CEILING, 0, false, 0, 0, null, 0);

    public UnnameableResolved {
        ceiling = Float.isFinite(ceiling) ? Math.max(0f, Math.min(1f, ceiling)) : UnnameableProfile.DEFAULT_CEILING;
        tint = tint & 0xFFFFFF;
        lowSanityGrade = active && lowSanityGrade >= 1 && lowSanityGrade <= 3 ? lowSanityGrade : 0;
        onsetSeq = Math.max(0, onsetSeq);
        onsetExposureSeconds = Math.max(0, Math.min(UnnameableProfile.MAX_ONSET_SECONDS, onsetExposureSeconds));
    }
}