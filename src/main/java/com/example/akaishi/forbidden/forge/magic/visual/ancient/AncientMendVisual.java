package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I11 短愈术（第01轮重做）。服务端只在实际回血 &gt; 0 时发一次 vital HIT：targetId = 施法者，p0 = 12t，
 * p1 = 实际回血量（≤ 64）。满血在施放前即被拒绝（no_target 反馈），本类收不到事件，“无效”提示仍由原反馈写法负责。
 * <ul>
 *   <li>起势地环（verdant_weave 模式 2）：脚下 .05，半径 .55 → 1.0，6t 内扩散淡出。</li>
 *   <li>愈环（模式 2）：主环带绕环细藤与 12 颗芽点，由脚下升到头顶上方 .1，半径 max(.42, .7·bbW) 收到 80%；7t 起淡出。</li>
 *   <li>愈光点（模式 3）：clamp(round(2·回血), 2, 12) 颗，自身周 1.1 格不同高度起，螺旋汇入胸口，逐颗错开；
 *       细节 ≤ .5 减半。最后一颗抵达时胸口一次柔光。</li>
 * </ul>
 * 施法者第一人称时光点与胸口柔光压到 40%，两环保持。着色器不可用时整件交给原 {@link AncientVitalVisual}（含汇聚粒子与圆环）。
 */
final class AncientMendVisual implements AncientFxDirector.Effect {
    private static final float RING_UV = .78f;

    private final AncientVitalVisual fallback = new AncientVitalVisual();
    private AncientSpellFx event;
    private int ink = 0x4CAF50, pale;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        pale = mix(ink, 0xFFFFFF, .5f);
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.VERDANT_WEAVE)) return fallback.tick(level);
        return level.getGameTime() - event.worldTick() < life();
    }

    private float life() { return Math.max(1, event.p0()); }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.VERDANT_WEAVE)) {
            fallback.render(level, frame, buffers);
            return;
        }
        if (event.phase() != AncientSpellFx.Phase.HIT) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        float life = life();
        if (age < 0 || age >= life) return;
        LivingEntity target = level.getEntity(event.targetId()) instanceof LivingEntity living ? living : null;
        if (target == null) return;
        Vec3 camera = frame.camera().getPosition();
        Vec3 feet = target.getPosition(partial);
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        var minecraft = Minecraft.getInstance();
        boolean self = target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float near = self ? .4f : 1f;
        float height = target.getBbHeight(), width = target.getBbWidth();
        float spin = (float) (event.instance() * .53);

        VertexConsumer ring = buffer(buffers, ForbiddenVisualMaterials.VERDANT_RING);
        if (age < 6) {
            float g = smooth(age / 6);
            quad(ring, view, camera, feet.add(0, .05, 0), UP, (.55f + .45f * g) / RING_UV, spin,
                    .6f * (1 - g) * smooth(age), ink);
        }
        float rise = smooth(age / life);
        float fade = 1 - smooth((age - 7) / Math.max(1, life - 7));
        float radius = Math.max(.42f, width * .7f) * (1 - .2f * rise);
        quad(ring, view, camera, feet.add(0, .08 + (height + .1) * rise, 0), UP, radius / RING_UV, spin + .1f * age,
                .85f * fade * smooth(age / 1.5f), ink);

        int count = Mth.clamp(Math.round(2 * event.p1()), 2, 12);
        if (detail <= .5f) count = Math.max(1, count / 2);
        Vec3 chest = feet.add(0, height * .57, 0);
        float arrive = Math.max(2, life - 3);
        VertexConsumer glow = buffer(buffers, ForbiddenVisualMaterials.VERDANT_MOTE);
        for (int i = 0; i < count; i++) {
            float delay = i * arrive * .45f / count;
            if (age < delay) continue;
            float s = smooth((age - delay) / (arrive - delay));
            double angle = event.instance() * .618 + i * 2.4;
            Vec3 from = feet.add(Math.cos(angle) * 1.1, .2 + 1.4 * (i + .5) / count, Math.sin(angle) * 1.1);
            Vec3 swirl = new Vec3(-Math.sin(angle), 0, Math.cos(angle)).scale(.25 * Math.sin(Math.PI * s));
            float a = .9f * near * smooth((age - delay) / 1.5f) * (1 - smooth((s - .85f) / .15f));
            facing(glow, view, camera, from.lerp(chest, s).add(swirl), .1f, (float) angle + age * .15f, a, pale);
        }
        float flash = smooth((age - arrive + 1) / 1.5f) * (1 - smooth((age - arrive - .5f) / 2.5f));
        if (flash > 0) facing(glow, view, camera, chest, .32f, 0, .55f * flash * near, pale);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
