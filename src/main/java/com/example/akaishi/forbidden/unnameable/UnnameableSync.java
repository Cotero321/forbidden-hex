package com.example.akaishi.forbidden.unnameable;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.api.sanity.SyncPayloadTool;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 不可名状解析结果与理智同步包附加载荷（{@link SyncPayloadTool}）之间的编解码。
 * 无新增网络包：随 {@code SanitySyncS2C} 的尾段下发，客户端从 {@code ClientSanityData.attached()} 读回。
 *
 * <p>键（值均为整数）：
 * <ul>
 *   <li>{@code forbidden_hex:unnameable_ceiling}：上限 × 1000；</li>
 *   <li>{@code forbidden_hex:unnameable_tint}：色偏 RGB；</li>
 *   <li>{@code forbidden_hex:unnameable_flags}：bit0 = 战斗安全；</li>
 *   <li>{@code forbidden_hex:unnameable_onset_seq} / {@code unnameable_onset_exposure}：起手序号与秒数（有起手时才写）；</li>
 *   <li>{@code forbidden_hex:unnameable_primary/<命名空间>/<路径>}：主来源 ID，值恒为 1。</li>
 * </ul>
 * 没有来源时不写任何键；客户端读不到 {@code ceiling} 即视为无来源，按默认档案。
 */
public final class UnnameableSync {

    public static final ResourceLocation LOW_SANITY_GRADE = id("unnameable_low_sanity_grade");
    public static final ResourceLocation CEILING = id("unnameable_ceiling");
    public static final ResourceLocation TINT = id("unnameable_tint");
    public static final ResourceLocation FLAGS = id("unnameable_flags");
    public static final ResourceLocation ONSET_SEQ = id("unnameable_onset_seq");
    public static final ResourceLocation ONSET_EXPOSURE = id("unnameable_onset_exposure");
    public static final String PRIMARY_PREFIX = "unnameable_primary/";

    private static final int FLAG_COMBAT_SAFE = 1;

    private UnnameableSync() {
    }

    public static Map<ResourceLocation, Integer> encode(UnnameableResolved resolved) {
        if (resolved == null || !resolved.active()) {
            return Map.of();
        }
        Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
        out.put(CEILING, Math.round(resolved.ceiling() * 1000f));
        out.put(TINT, resolved.tint());
        out.put(FLAGS, resolved.combatSafe() ? FLAG_COMBAT_SAFE : 0);
        if (resolved.lowSanityGrade() > 0) {
            out.put(LOW_SANITY_GRADE, resolved.lowSanityGrade());
        }
        if (resolved.onsetSeq() > 0) {
            out.put(ONSET_SEQ, resolved.onsetSeq());
            out.put(ONSET_EXPOSURE, resolved.onsetExposureSeconds());
        }
        ResourceLocation key = primaryKey(resolved.primary());
        if (key != null) {
            out.put(key, 1);
        }
        return out;
    }

    public static UnnameableResolved decode(Map<ResourceLocation, Integer> payload) {
        if (payload == null) {
            return UnnameableResolved.NONE;
        }
        Integer ceiling = payload.get(CEILING);
        if (ceiling == null) {
            return UnnameableResolved.NONE;
        }
        int tint = payload.getOrDefault(TINT, 0);
        int flags = payload.getOrDefault(FLAGS, 0);
        int seq = payload.getOrDefault(ONSET_SEQ, 0);
        int exposure = payload.getOrDefault(ONSET_EXPOSURE, 0);
        ResourceLocation primary = null;
        for (ResourceLocation key : payload.keySet()) {
            if (!AkaishiMod.MOD_ID.equals(key.getNamespace()) || !key.getPath().startsWith(PRIMARY_PREFIX)) {
                continue;
            }
            String rest = key.getPath().substring(PRIMARY_PREFIX.length());
            int slash = rest.indexOf('/');
            if (slash > 0 && slash < rest.length() - 1) {
                primary = ResourceLocation.tryParse(rest.substring(0, slash) + ":" + rest.substring(slash + 1));
            }
            break;
        }
        return new UnnameableResolved(true, ceiling / 1000f, tint, (flags & FLAG_COMBAT_SAFE) != 0,
                seq, exposure, primary, payload.getOrDefault(LOW_SANITY_GRADE, 0));
    }

    /** 主来源的载荷键；ID 过长（超过载荷单键上限）时不下发主来源 */
    static ResourceLocation primaryKey(ResourceLocation primary) {
        if (primary == null) {
            return null;
        }
        String full = AkaishiMod.MOD_ID + ":" + PRIMARY_PREFIX + primary.getNamespace() + "/" + primary.getPath();
        if (full.length() > SyncPayloadTool.MAX_ID_BYTES) {
            return null;
        }
        return ResourceLocation.tryParse(full);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}