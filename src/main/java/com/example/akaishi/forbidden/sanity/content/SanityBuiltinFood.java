package com.example.akaishi.forbidden.sanity.content;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.api.sanity.ISanityFoodProfile;
import com.example.akaishi.forbidden.api.sanity.SanityFoodRegistry;
import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 内置食补档位（理智系统的"内容层"）：进食后理智在窗口内被分批补回，并携带保护/即时回补。
 *
 * <p><b>口径</b>（对齐 {@link ISanityFoodProfile} 的对外承诺）：
 * <ul>
 *   <li>{@code totalSan} 是<b>窗口内总量</b>，由 {@link SanityFoodSettlement} 按"剩余总量 / 剩余 tick"
 *       逐 tick 分摊（除不尽的部分自动落到后续 tick，不会因浮点截断而少补）；</li>
 *   <li>{@code instantSan} <b>立刻</b>施加，不参与分摊（附魔金苹果的"立刻 5"）；</li>
 *   <li>补量在<b>食用时</b>一次性乘好两个系数：连续食用衰减档位 × COG 食补效力系数
 *       （食用后写进窗口的是"最终生效量"，窗口分摊阶段不再二次乘系数 ⇒ 途中 COG 变化不会让窗口量突变）；</li>
 *   <li>{@code refreshTicks} 一律填 0（"跟随配置/内置默认"），使
 *       {@code sanity.foodRefreshTicks} 这一项配置真正可调而不是摆设（第三方档案填正数则以其自述为准）。</li>
 * </ul>
 *
 * <p>所有数值均为<b>待调手感值</b>（冻结自设计稿，未做平衡验证）。
 */
public final class SanityBuiltinFood {

    private static final int EXPECTED_PROFILES = 6;

    /** 食补衰减重置时间的内置默认（tick）：18000 = 15 分钟（待调手感值） */
    public static final int DEFAULT_REFRESH_TICKS = 18_000;

    // ===== 物品 id（原版物品为主；金西瓜为本模组自有物品，见 SanityBuiltinFood.GOLDEN_MELON_SLICE）=====

    public static final ResourceLocation HONEY_BOTTLE = item("honey_bottle");
    public static final ResourceLocation GOLDEN_APPLE = item("golden_apple");
    public static final ResourceLocation ENCHANTED_GOLDEN_APPLE = item("enchanted_golden_apple");
    public static final ResourceLocation GOLDEN_CARROT = item("golden_carrot");
    /**
     * 金西瓜：<b>本模组自有</b>食物（原版 {@code minecraft:glistering_melon_slice} 不可食用，
     * 故 P2 改为新建物品承载该档位，原版物品不再注册）。
     */
    public static final ResourceLocation GOLDEN_MELON_SLICE =
            new ResourceLocation(AkaishiMod.MOD_ID, ForbiddenMaterialItems.GOLDEN_MELON_SLICE_ID);
    public static final ResourceLocation SUSPICIOUS_STEW = item("suspicious_stew");

    /** 重复注册保护（init 被重复调用时只注册一次） */
    private static boolean registered;
    private static Set<ResourceLocation> activeBuiltinIds = Set.of();

    private static final ReloadableEngineTable<List<ISanityFoodProfile>> TABLE = ReloadableEngineRegistry.register(
            "sanity_food", "sanity_food.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, true,
            (bytes, strict) -> StartupTable.parse("sanity_food.json", bytes,
                    strict ? EXPECTED_PROFILES : StartupTable.OPEN_COUNT, SanityBuiltinFood::decode),
            List::size,
            profiles -> {
                if (registered) {
                    syncToRegistry(profiles);
                }
            });

    private SanityBuiltinFood() {
    }

    /** 离线安全的内置食补档位声明列表（从 {@code data/forbidden_hex/engine/sanity_food.json} 加载；热重载/同步实时更新）。 */
    public static List<ISanityFoodProfile> loadProfiles() {
        return TABLE.get();
    }

    private static ISanityFoodProfile decode(StartupTable.Row row) {
        ResourceLocation itemId = row.location("id");
        int windowTicks = row.count("window_ticks", 72_000);
        float totalSan = row.positive("total_san");
        float protection = row.optionalNonNegative("protection", 0f);
        float instantSan = row.optionalNonNegative("instant_san", 0f);
        float[] decayTiers = row.nonNegativeFloats("decay_tiers");
        if (decayTiers.length == 0) throw row.invalid("decay_tiers", "must declare at least one tier");
        if (decayTiers[0] <= 0f) throw row.invalid("decay_tiers", "first decay tier must be > 0");
        for (int i = 0; i < decayTiers.length; i++) {
            if (decayTiers[i] > 1.0f) {
                throw row.invalid("decay_tiers", "decay factor > 1.0 at index " + i);
            }
        }
        return new Profile(itemId, windowTicks, totalSan, protection, instantSan, decayTiers);
    }

    /** 注册全部内置食补档位（由 {@code AkaishiMod.init} 调用；幂等） */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        syncToRegistry(TABLE.get());
    }

    /** 将当前生效的内置/数据包食补表同步至 {@link SanityFoodRegistry}，不覆写第三方模组通过 API 注册的自定义实现。 */
    private static synchronized void syncToRegistry(List<ISanityFoodProfile> profiles) {
        Set<ResourceLocation> nextIds = new LinkedHashSet<>();
        for (ISanityFoodProfile profile : profiles) {
            nextIds.add(profile.itemId());
        }
        for (ResourceLocation oldId : activeBuiltinIds) {
            if (!nextIds.contains(oldId) && SanityFoodRegistry.get(oldId) instanceof Profile) {
                SanityFoodRegistry.unregister(oldId);
            }
        }
        for (ISanityFoodProfile profile : profiles) {
            ISanityFoodProfile existing = SanityFoodRegistry.get(profile.itemId());
            if (existing == null || existing instanceof Profile) {
                SanityFoodRegistry.override(profile);
            }
        }
        activeBuiltinIds = Set.copyOf(nextIds);
    }

    /**
     * 食补衰减的重置时间（tick）：档案自述优先；自述 0 = 跟随配置；配置写 0 = 用内置默认。
     *
     * <p>三级回退保证"任何一个环节没配"都不会退化成"永不重置"（那会让衰减档位永久停在低效档）。
     */
    public static int refreshTicksOf(ISanityFoodProfile profile) {
        if (profile != null && profile.refreshTicks() > 0) {
            return profile.refreshTicks();
        }
        return ModConfig.sanityFoodRefreshTicks > 0 ? ModConfig.sanityFoodRefreshTicks : DEFAULT_REFRESH_TICKS;
    }

    private static ResourceLocation item(String path) {
        return new ResourceLocation("minecraft", path);
    }

    /** 通用食补档位：窗口/总量/保护/即时量/档位表五位一体 */
    private record Profile(ResourceLocation itemId, int windowTicks, float totalSan, float protection,
                           float instantSan, float[] decayTiers) implements ISanityFoodProfile {

        @Override
        public float[] decayTiers() {
            // 返回副本：调用方（结算层/第三方）拿到的是快照，改不动本档位内部的数组
            return decayTiers.clone();
        }

        @Override
        public int refreshTicks() {
            return 0; // 0 = 跟随配置/内置默认，见 refreshTicksOf
        }
    }
}
