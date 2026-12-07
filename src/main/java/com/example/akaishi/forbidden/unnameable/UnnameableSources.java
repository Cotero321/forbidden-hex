package com.example.akaishi.forbidden.unnameable;

import com.example.akaishi.AkaishiMod;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 不可名状来源档案注册表（规格 v2 §2）。内容侧用 {@link #register} 登记自己的来源；
 * 缺失或未知来源一律按 {@link #DEFAULT_PROFILE}（上限 0.6、无色偏）。
 *
 * <p>内置档案（2026-11-26，数值待实景调）：
 * <ul>
 *   <li>母神祭坛：上限 1.0，极淡血红偏色；</li>
 *   <li>仪式完成：上限 1.0，同母神，起手暴露 60 秒；</li>
 *   <li>阿盖托洛丝：上限 0.7，战斗安全；一二阶段银紫、三阶段青蓝（两个来源 ID）；</li>
 *   <li>理智过低：上限 0.5，无色偏；</li>
 *   <li>高压：上限 0.5，无色偏，战斗安全（规格未定档案，代理决定，待用户确认）。</li>
 * </ul>
 */
public final class UnnameableSources {

    public static final ResourceLocation DEFAULT = id("default");
    public static final ResourceLocation MOTHER_ALTAR = id("mother_altar");
    public static final ResourceLocation RITUAL_COMPLETE = id("ritual_complete");
    public static final ResourceLocation AGAITOLOS = id("agaitolos");
    public static final ResourceLocation AGAITOLOS_PHASE_THREE = id("agaitolos_phase_three");
    public static final ResourceLocation LOW_SANITY = id("low_sanity");
    public static final ResourceLocation STRESS = id("stress");

    /** 与效果图标、效果颜色同源的暗血红 */
    public static final int MOTHER_TINT = 0x8C1C2B;
    /** 阿盖托洛丝一二阶段：银紫 */
    public static final int AGAITOLOS_TINT = 0xA99BD0;
    /** 阿盖托洛丝三阶段：青蓝 */
    public static final int AGAITOLOS_PHASE_THREE_TINT = 0x6FB4BE;

    public static final UnnameableProfile DEFAULT_PROFILE =
            new UnnameableProfile(DEFAULT, UnnameableProfile.DEFAULT_CEILING, 0, 0, false);

    private static final Map<ResourceLocation, UnnameableProfile> PROFILES = new ConcurrentHashMap<>();

    static {
        PROFILES.put(DEFAULT, DEFAULT_PROFILE);
        PROFILES.put(MOTHER_ALTAR, new UnnameableProfile(MOTHER_ALTAR, 1.0f, 0, MOTHER_TINT, false));
        PROFILES.put(RITUAL_COMPLETE, new UnnameableProfile(RITUAL_COMPLETE, 1.0f, 60, MOTHER_TINT, false));
        PROFILES.put(AGAITOLOS, new UnnameableProfile(AGAITOLOS, 0.7f, 0, AGAITOLOS_TINT, true));
        PROFILES.put(AGAITOLOS_PHASE_THREE,
                new UnnameableProfile(AGAITOLOS_PHASE_THREE, 0.7f, 0, AGAITOLOS_PHASE_THREE_TINT, true));
        PROFILES.put(LOW_SANITY, new UnnameableProfile(LOW_SANITY, 0.5f, 0, 0, false));
        PROFILES.put(STRESS, new UnnameableProfile(STRESS, 0.5f, 0, 0, true));
    }

    private UnnameableSources() {
    }

    /**
     * 登记或覆盖一个来源档案（模组初始化阶段调用）。默认档案不可覆盖。
     *
     * @throws IllegalArgumentException 试图覆盖默认档案时
     */
    public static void register(UnnameableProfile profile) {
        Objects.requireNonNull(profile, "profile");
        if (DEFAULT.equals(profile.id())) {
            throw new IllegalArgumentException("The default unnameable profile cannot be replaced");
        }
        PROFILES.put(profile.id(), profile);
    }

    /** 查档案；null 或未登记的 ID 返回默认档案（永不为 null） */
    public static UnnameableProfile get(ResourceLocation id) {
        if (id == null) {
            return DEFAULT_PROFILE;
        }
        return PROFILES.getOrDefault(id, DEFAULT_PROFILE);
    }

    public static boolean isRegistered(ResourceLocation id) {
        return id != null && PROFILES.containsKey(id);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}