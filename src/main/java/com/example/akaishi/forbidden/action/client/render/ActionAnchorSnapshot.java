package com.example.akaishi.forbidden.action.client.render;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * 姿态阶段采集、世界渲染阶段只读消费的有界动作锚点快照。
 *
 * <p>遵循 {@code primary-render.md}：
 * <ul>
 *   <li>阴影阶段（{@code PostComposite.deferred() && ClientShaderCompatibility.shadowPass()}）自动跳过采集。</li>
 *   <li>只存当帧拷贝矩阵与端点坐标，绝不持有活动实体或 {@code MultiBufferSource} 引用。</li>
 * </ul>
 */
public final class ActionAnchorSnapshot {
    private static final int MAX_ENTRIES = 128;

    public record Key(UUID entityId, String anchorId) {
    }

    public record Sample(Matrix4f pose, Vec3 root, Vec3 tip, long gameTime, float partialTick,
                         float intensity, float progress, int variant) {
    }

    private static final Map<Key, Sample> SAMPLES = new LinkedHashMap<>();

    private ActionAnchorSnapshot() {
    }

    public static void capture(UUID entityId, String anchorId, Matrix4f pose, Vec3 root, Vec3 tip,
                               long gameTime, float partialTick, float intensity) {
        capture(entityId, anchorId, pose, root, tip, gameTime, partialTick, intensity, 0.5f, 0);
    }

    public static void capture(UUID entityId, String anchorId, Matrix4f pose, Vec3 root, Vec3 tip,
                               long gameTime, float partialTick, float intensity, float progress, int variant) {
        if (entityId == null || anchorId == null || pose == null || root == null || tip == null) {
            return;
        }
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) {
            return;
        }
        if (!Double.isFinite(root.x) || !Double.isFinite(root.y) || !Double.isFinite(root.z)
                || !Double.isFinite(tip.x) || !Double.isFinite(tip.y) || !Double.isFinite(tip.z)
                || root.distanceToSqr(tip) > 256.0) {
            return;
        }
        float safeProgress = Float.isFinite(progress) ? Math.max(0f, Math.min(1f, progress)) : 0.5f;
        float safeIntensity = Float.isFinite(intensity) ? Math.max(0f, Math.min(1f, intensity)) : 0f;
        Key key = new Key(entityId, anchorId);
        synchronized (SAMPLES) {
            if (!SAMPLES.containsKey(key) && SAMPLES.size() >= MAX_ENTRIES) {
                var it = SAMPLES.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            SAMPLES.put(key, new Sample(new Matrix4f(pose), root, tip, gameTime, partialTick,
                    safeIntensity, safeProgress, variant));
        }
    }

    @Nullable
    public static Sample take(UUID entityId, String anchorId) {
        if (entityId == null || anchorId == null) {
            return null;
        }
        synchronized (SAMPLES) {
            return SAMPLES.remove(new Key(entityId, anchorId));
        }
    }

    @Nullable
    public static Sample peek(UUID entityId, String anchorId) {
        if (entityId == null || anchorId == null) {
            return null;
        }
        synchronized (SAMPLES) {
            return SAMPLES.get(new Key(entityId, anchorId));
        }
    }

    public static boolean hasAnchor(String anchorId) {
        if (anchorId == null) {
            return false;
        }
        synchronized (SAMPLES) {
            for (Key key : SAMPLES.keySet()) {
                if (anchorId.equals(key.anchorId())) {
                    return true;
                }
            }
            return false;
        }
    }

    /** 一次性取走指定 {@code anchorId} 的全部当帧有效快照（自动丢弃过期样本），供 {@link ActionWorldPass} 消费。 */
    public static void drainAnchor(String anchorId, long currentGameTime, int maxAgeTicks,
                                   BiConsumer<Key, Sample> consumer) {
        if (anchorId == null || consumer == null) {
            return;
        }
        int safeAge = Math.max(0, maxAgeTicks);
        synchronized (SAMPLES) {
            Iterator<Map.Entry<Key, Sample>> it = SAMPLES.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Key, Sample> entry = it.next();
                if (!anchorId.equals(entry.getKey().anchorId())) {
                    continue;
                }
                Sample sample = entry.getValue();
                it.remove();
                long dt = currentGameTime - sample.gameTime();
                if (dt >= 0L && dt <= safeAge) {
                    consumer.accept(entry.getKey(), sample);
                }
            }
        }
    }

    public static boolean isEmpty() {
        synchronized (SAMPLES) {
            return SAMPLES.isEmpty();
        }
    }

    public static void clear() {
        synchronized (SAMPLES) {
            SAMPLES.clear();
        }
    }
}
