package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

/**
 * IV11 钻心剜骨（第01轮重做）。
 *
 * <p>两类实例：场（Cue.FIELD，半径 4、持续 120t，服务端每 20t 刷新一次，flags 低 16 位为 age，结束发 STOP）
 * 与内刺（Cue.THORNS，每次伤害脉冲对每个命中目标单独发一次，a = 胸口，targetId = 目标）。
 * 伤害脉冲在 age ≡ 1 (mod 20)，本类只据此做增亮节拍，不推算伤害。
 *
 * <p>层次：四层法环（每层外环、内环、刻度与 4 枚印；内层先成形，逐层收拢，相邻层反转）→ 4 根向内倾的地刺
 * （随脉冲猛长再回落）→ 命中目标胸口 3 根由外向内的锥刺（长 .4，4t）+ 痛点闪光。
 *
 * <p>折磨场与内刺统一提交到本 Mod 的材质管线，按细节等级调整层数与尖刺数量。
 * 画面同第01轮前（场结束即消失）。预算：细节 ≤ .5 只画外两层法环；内刺始终保留（命中反馈）。
 */
final class AncientTormentVisual implements AncientFxDirector.GraphEffect {
    private static final int GREY = 0xB9B4C8;
    private static final int PALE = 0xE8E4FF;
    private static final float GROUND = .06f;
    private static final int FIELD_TICKS = 24;
    private static final int THORN_TICKS = 4;
    private static final float CLOSE_TICKS = 8f;
    private static final float LAYER_RING = .92f;
    private static final float MIN_ANGLE = .0045f;

    private AncientSpellFx event;
    private Cue cue;
    private long stop = Long.MAX_VALUE;
    private int ink = 0x7A6FE8;

    @Override
    public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, next.worldTick());
            return;
        }
        Cue nextCue = Cue.from(next.flags());
        if (nextCue != Cue.FIELD && nextCue != Cue.THORNS) return;
        event = next;
        cue = nextCue;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        long elapsed = now - event.worldTick();
        if (cue == Cue.THORNS) return elapsed < THORN_TICKS;
        if (stop != Long.MAX_VALUE) return now < stop + (long) CLOSE_TICKS;
        return elapsed < FIELD_TICKS;
    }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null || cue == null) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float elapsed = (float) (now - event.worldTick());
        if (elapsed < 0) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        if (cue == Cue.THORNS) {
            if (elapsed >= THORN_TICKS) return;
            Vec3 chest = level.getEntity(event.targetId()) instanceof LivingEntity target && target.isAlive()
                    ? target.getPosition(partial).add(0, target.getBbHeight() * .5, 0) : event.a();
            pass.facets(out -> AncientDread.constrict(AncientInlay.at(out, view, camera, chest, detail),
                    smooth(elapsed / 2.5f), 1 - smooth((elapsed - 2) / 2f), event.instance() * .9));
            pass.material(ForbiddenVisualMaterials.TORMENT_THORN,
                    out -> thorns(out, view, camera, chest, elapsed));
            pass.material(ForbiddenVisualMaterials.TORMENT_FLASH,
                    out -> thornFlash(out, view, frame.camera().rotation(), camera, chest, elapsed));
            return;
        }
        float close = stop == Long.MAX_VALUE ? 0 : Mth.clamp((float) (now - stop) / CLOSE_TICKS, 0, 1);
        if (close >= 1 || stop == Long.MAX_VALUE && elapsed >= FIELD_TICKS) return;
        float age = (event.flags() & 65535) + elapsed;
        field(pass, view, camera, event.a(), age, 1 - smooth(close), detail);
    }

    // ==================== 材质场 ====================

    // ==================== 场 ====================

    private void field(AncientPass pass, Matrix4f view, Vec3 camera, Vec3 origin, float age, float fade,
                       float detail) {
        float radius = event.p0();
        Vec3 center = origin.add(0, GROUND, 0);
        // 伤害脉冲在 age ≡ 1 (mod 20)：该刻整体增亮，6t 回落。
        float beat = age >= 1 ? 1 - smooth(((age - 1) % 20) / 6f) : 0;
        int first = detail <= .5f ? 2 : 0;
        for (int layer = first; layer < 4; layer++) {
            float formed = smooth((age - 3 * layer) / 6f);
            if (formed <= 0) continue;
            float size = radius * (.34f + .22f * layer) * (1 + .5f * (1 - formed));
            float spin = (layer % 2 == 0 ? 1 : -1) * age * .03f * (1 + .25f * layer) + layer * .7f
                    + (float) (event.instance() * .37);
            float alpha = (.55f + .3f * beat) * formed * fade;
            int rgb = layer >= 2 ? mix(ink, GREY, .35f) : ink;
            final int layerId = layer;
            pass.material(ForbiddenVisualMaterials.TORMENT_SIGIL, out -> groundQuad(out, view, camera,
                    center.add(0, .004 * layerId, 0), size / LAYER_RING, spin, alpha, rgb, layerId * 2f));
        }
        float grow = smooth(age / 10f);
        pass.facets(out -> AncientDread.bramble(AncientInlay.at(out, view, camera, center, detail),
                radius, grow, beat, fade, ink));
        pass.material(ForbiddenVisualMaterials.TORMENT_THORN, out -> {
            for (int index = 0; index < 4; index++) {
                double angle = Math.PI / 4 + index * Math.PI / 2;
                Vec3 dir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
                Vec3 root = center.add(dir.scale(radius * .7 * .93));
                float height = (.55f + .45f * beat) * grow;
                if (height <= .02f) continue;
                Vec3 tip = root.add(0, height, 0).subtract(dir.scale(.25 * height));
                spike(out, view, camera, root, tip, .24f, ink, PALE, .8f * fade);
            }
        });
    }

    /** 贴地方片；U 自 u0 起 0..1（着色器据此区分层号），按 spin 旋转。 */
    private static void groundQuad(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                                   float alpha, int rgb, float u0) {
        if (half <= .01f || alpha <= .005f) return;
        Vec3 ex = new Vec3(Math.cos(spin), 0, Math.sin(spin)).scale(half);
        Vec3 ez = new Vec3(-Math.sin(spin), 0, Math.cos(spin)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ez), u0, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).subtract(ez), u0 + 1, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).add(ez), u0 + 1, 1, rgb, alpha);
        emit(out, view, camera, center.subtract(ex).add(ez), u0, 1, rgb, alpha);
    }

    // ==================== 内刺 ====================

    /** 胸口 3 根锥刺：刺根在外，刺尖 2.5t 内由 .46 刺入到 .06；长 .4；末 2t 淡出。外加痛点闪光。 */
    private void thorns(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 chest,
                        float elapsed) {
        float drive = smooth(elapsed / 2.5f);
        float fade = 1 - smooth((elapsed - 2) / 2f);
        double spin = event.instance() * .9;
        for (int index = 0; index < 3; index++) {
            double angle = spin + index * 2.094;
            Vec3 dir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 tip = chest.add(dir.scale(.06 + .4 * (1 - drive))).add(0, .04, 0);
            Vec3 root = tip.add(dir.scale(.4)).add(0, .11, 0);
            spike(out, view, camera, root, tip, .1f, ink, PALE, .9f * fade);
        }
    }

    private void thornFlash(EnergyGeometry.Sink out, Matrix4f view, org.joml.Quaternionf cameraRotation,
                            Vec3 camera, Vec3 chest, float elapsed) {
        Matrix4f pose = new Matrix4f(view).translate((float) (chest.x - camera.x),
                (float) (chest.y - camera.y), (float) (chest.z - camera.z)).rotate(cameraRotation);
        float drive = smooth(elapsed / 2.5f);
        float size = .35f * (.6f + .4f * drive);
        float alpha = .7f * (1 - elapsed / THORN_TICKS);
        if (alpha <= .01f) return;
        int rgb = mix(ink, PALE, .3f);
        EnergyGeometry.texturedQuad(out, pose, size, alpha, red(rgb), green(rgb), blue(rgb));
    }

    // ==================== 工具 ====================

    /** 面向相机的锥刺方片：U = 刺根 0 → 刺尖 1，V = 横向；收尖在着色器里做。颜色由根到尖渐亮。 */
    private static void spike(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 root, Vec3 tip, float width,
                              int rootRgb, int tipRgb, float alpha) {
        if (alpha <= .005f) return;
        Vec3 axis = tip.subtract(root);
        if (axis.lengthSqr() < 1e-8) return;
        Vec3 mid = root.add(axis.scale(.5));
        Vec3 side = axis.cross(camera.subtract(mid));
        if (side.lengthSqr() < 1e-10) side = axis.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-10) side = new Vec3(1, 0, 0);
        side = side.normalize().scale(Math.max(width, MIN_ANGLE * 3 * mid.distanceTo(camera)) / 2);
        emit(out, view, camera, root.subtract(side), 0, 0, rootRgb, alpha);
        emit(out, view, camera, root.add(side), 0, 1, rootRgb, alpha);
        emit(out, view, camera, tip.add(side), 1, 1, tipRgb, alpha);
        emit(out, view, camera, tip.subtract(side), 1, 0, tipRgb, alpha);
    }

    private static void emit(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                             float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, red(rgb), green(rgb), blue(rgb), Mth.clamp(alpha, 0, 1));
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static int mix(int from, int to, float amount) {
        float t = Mth.clamp(amount, 0, 1);
        int r = Math.round(Mth.lerp(t, from >> 16 & 255, to >> 16 & 255));
        int g = Math.round(Mth.lerp(t, from >> 8 & 255, to >> 8 & 255));
        int b = Math.round(Mth.lerp(t, from & 255, to & 255));
        return r << 16 | g << 8 | b;
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
