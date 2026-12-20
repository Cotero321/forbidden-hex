package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** The server owns protection and recovery. This effect reads the aura and its confirmed events. */
final class AncientStasisVisual implements AncientFxDirector.GraphEffect {
    private static final int SEALS = 8;
    private static final int HIT_TICKS = 9;
    private static final int RELEASE_TICKS = 12;
    private static final int GOLD = 0xf5ae4c;
    private static final int AMBER = 0xb76429;
    private static final int BRONZE = 0x894718;
    private static final int IVORY = 0xffe5a9;
    private static final int RESTORE = 0xfff2cc;
    private static final Vec3[] RIM = new Vec3[SEALS];

    static {
        for (int i = 0; i < SEALS; ++i)
            RIM[i] = AncientFieldBrush.radial((i + .5) * Math.PI * 2 / SEALS, 1, 0);
    }

    private int subject = -1;
    private long born, expires;
    private long hit = Long.MIN_VALUE;
    private long released = Long.MIN_VALUE;
    private Vec3 contact = Vec3.ZERO;
    private Vec3 releaseFeet = Vec3.ZERO;
    private boolean stopped, healed;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        switch (event.phase()) {
            case BEGIN, UPDATE -> {
                if (stopped || released != Long.MIN_VALUE) return;
                int remaining = Mth.clamp(event.flags() & 0xffff, 0, AncientStatusFx.STASIS_TICKS);
                expires = event.worldTick() + remaining;
                born = expires - AncientStatusFx.STASIS_TICKS;
                subject = event.targetId();
            }
            case HIT -> {
                if (stopped || subject != event.targetId() || event.worldTick() >= expires || released != Long.MIN_VALUE) return;
                hit = level.getGameTime();
                contact = event.b().subtract(event.a()).normalize();
            }
            case END -> {
                if (stopped || subject != event.targetId() || released != Long.MIN_VALUE) return;
                released = level.getGameTime();
                releaseFeet = event.b();
                healed = event.p0() > 0;
            }
            case STOP -> stopped = true;
            default -> { }
        }
    }

    @Override public boolean tick(ClientLevel level) {
        if (stopped || subject < 0) return false;
        if (released != Long.MIN_VALUE) return level.getGameTime() < released + RELEASE_TICKS;
        // Keep a short event grace window and hide the shell at the actual protection boundary.
        return level.getGameTime() < expires + 8;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (stopped || !(level.getEntity(subject) instanceof LivingEntity entity) || !entity.isAlive()) return;
        Minecraft client = Minecraft.getInstance();
        boolean inside = client.getCameraEntity() == entity && client.options.getCameraType().isFirstPerson();
        int tick = (int) (level.getGameTime() - born);
        float partial = frame.partialTick();
        float age = tick + partial;
        Vec3 feet = released == Long.MIN_VALUE ? entity.getPosition(partial) : releaseFeet;
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0 || age < 0) return;
        Vec3 viewOffset = feet.subtract(frame.camera().getPosition());
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) viewOffset.x, (float) viewOffset.y, (float) viewOffset.z);
        float radius = Math.max(.56f, entity.getBbWidth() * .72f + .15f);
        float height = Math.max(1.25f, entity.getBbHeight() + .22f);
        pass.material(ForbiddenVisualMaterials.STASIS_GOLD, out -> {
            if (released != Long.MIN_VALUE) {
                release(out, matrix, radius, height, level.getGameTime() - released + partial, inside, detail);
                return;
            }
            if (age >= AncientStatusFx.STASIS_TICKS) return;
            float close = FxEnvelope.smooth(age / 7);
            float strike = hitStrength(level.getGameTime(), partial);
            ring(out, matrix, new Vec3(0, .055, 0), radius * (1.18f - .14f * close), .034f,
                    (.22f + .18f * close) * (inside ? .64f : 1), GOLD, detail);
            if (inside) return;
            float progress = strike > 0 ? (level.getGameTime() - hit + partial) / HIT_TICKS : 0;
            shell(out, matrix, radius, height, age, close, strike, progress, viewOffset.reverse(), detail);
            if (strike > 0) {
                Vec3 at = new Vec3(contact.x * radius, height * .57 + contact.y * height * .35, contact.z * radius);
                float wave = .085f + .35f * progress;
                arc(out, matrix, at, contact, wave, .022f, 0, 360, strike * .72f, IVORY, detail);
                if (detail > .5f) arc(out, matrix, at, contact, wave * .68f, .012f, 23, 300,
                        strike * .35f, GOLD, detail);
            }
        });
    }

    private void shell(EnergyGeometry.Sink out, Matrix4f matrix, float radius, float height, float age, float close,
                       float strike, float progress, Vec3 eye, float detail) {
        Vec3 view = eye.subtract(0, height * .58, 0).normalize();
        float spread = radius * (1.33f - .30f * close);
        float clampY = height * (.66f + .34f * close);
        float topY = clampY * .88f;
        for (int i = 0; i < SEALS; ++i) {
            Vec3 left = RIM[i], right = RIM[(i + 1) % SEALS];
            Vec3 mid = left.lerp(right, .5), normal = mid.normalize();
            float front = Mth.clamp(.55f + .45f * (float) view.dot(normal), .25f, 1);
            float pulse = surfaceHit(normal, strike, progress);
            // Vertex colour keeps the folds and impact visible on the vanilla fallback.
            float glint = .5f + .5f * Mth.cos(age * .18f - i * Mth.TWO_PI / SEALS);
            float alpha = close * (.23f + .09f * glint) * front + .36f * pulse * front;
            int dark = tint(BRONZE, GOLD, .20f + .16f * glint + .56f * pulse);
            int light = tint(GOLD, IVORY, .15f + .28f * glint + .53f * pulse);
            Vec3 l = left.lerp(right, .035), r = left.lerp(right, .965);
            Vec3 a = at(l, spread, clampY * .49), b = at(r, spread, clampY * .49);
            Vec3 c = at(r, spread * .86, topY), d = at(l, spread * .86, topY);
            Vec3 foldLo = at(mid, spread * 1.052, clampY * .49);
            Vec3 foldHi = at(mid, spread * .912, topY);
            panel(out, matrix, a, foldLo, foldHi, d, 0, .5f, dark, alpha);
            panel(out, matrix, foldLo, b, c, foldHi, .5f, 1, light, alpha);
            quad(out, matrix, d, c, at(r, spread * .59, clampY), at(l, spread * .59, clampY), light, alpha * .76f);
            quad(out, matrix, at(l, spread * .84, clampY * .14), at(r, spread * .84, clampY * .14),
                    b, a, dark, alpha * .66f);
        }
        for (int i = 0; i < SEALS; ++i) {
            Vec3 left = RIM[i], right = RIM[(i + 1) % SEALS];
            Vec3 mid = left.lerp(right, .5);
            float pulse = Math.max(surfaceHit(mid.normalize(), strike, progress),
                    surfaceHit(RIM[(i + SEALS - 1) % SEALS].lerp(left, .5).normalize(), strike, progress));
            float seam = close * (.39f + .11f * Mth.sin(age * .23f - i * .78f)) + pulse * .34f;
            Vec3 waist = at(left, spread * 1.009, clampY * .49);
            Vec3 shoulder = at(left, spread * .87, topY);
            Vec3 crown = at(left, spread * .59, clampY + .006);
            strip(out, matrix, at(left, spread * .84, clampY * .14), waist, mid, .014f, AMBER, seam * .79f);
            strip(out, matrix, waist, shoulder, mid, .016f, GOLD, seam);
            strip(out, matrix, shoulder, crown, mid, .014f, IVORY, seam);
            strip(out, matrix, crown, at(right, spread * .59, clampY + .006), AncientFieldBrush.UP, .018f, IVORY, seam);
            if (detail <= .5f && pulse < .12f) continue;
            Vec3 edge = at(mid, spread * .923, topY);
            Vec3 end = edge.lerp(at(mid, spread * 1.058, clampY * .49), .53);
            strip(out, matrix, edge, end, mid, .011f + .009f * pulse, IVORY, seam * .63f + pulse * .23f);
        }
        AncientAegis.stasis(AncientInlay.local(out, matrix, detail), spread, clampY, age, close);
    }

    private float surfaceHit(Vec3 normal, float strength, float progress) {
        float distance = 1 - (float) normal.dot(contact);
        return strength * (1 - FxEnvelope.smooth(Math.abs(distance - progress * 1.46f) / .49f));
    }

    private void release(EnergyGeometry.Sink out, Matrix4f matrix, float radius, float height, float age,
                         boolean inside, float detail) {
        if (age < 0 || age >= RELEASE_TICKS) return;
        float progress = age / RELEASE_TICKS;
        float fade = 1 - FxEnvelope.smooth(progress);
        ring(out, matrix, new Vec3(0, .055, 0), radius * (1.03f + .65f * progress), .043f * fade,
                .56f * fade, healed ? RESTORE : GOLD, detail);
        if (inside) return;
        AncientInlay facets = AncientInlay.local(out, matrix, detail);
        for (int i = 0; i < SEALS; i += detail > .5f ? 1 : 2) {
            double drift = Math.sin(i * 2.4) * progress * .18;
            Vec3 shard = at(RIM[i], radius * (1.04f + .68f * progress) + drift,
                    height * (.48 + .093 * (i % 4)) - progress * progress * .68);
            Vec3 axis = AncientFieldBrush.side(shard.lengthSqr() < .01 ? AncientFieldBrush.UP : shard.normalize());
            facets.solid().gem(shard.add(0, -.12, 0), shard.add(0, .12, 0),
                    axis.scale(.055f * fade), shard.normalize().scale(.045f * fade), .45,
                    i % 3 == 0 || healed ? IVORY : GOLD, IVORY, .75f * fade);
        }
    }

    private static void ring(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 center, float radius, float width,
                             float alpha, int rgb, float detail) {
        if (radius <= 0 || width <= 0 || alpha <= .005f) return;
        Matrix4f ring = new Matrix4f(matrix).translate((float) center.x, (float) center.y, (float) center.z)
                .rotateX((float) (-Math.PI / 2));
        int segments = detail > .72f ? 32 : detail > .5f ? 20 : 12;
        EnergyGeometry.ringBand(out, ring, Math.max(0, radius - width), radius, segments, 0, 360,
                alpha, alpha * .85f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f);
    }

    private static void arc(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 center, Vec3 normal, float radius,
                            float width, float start, float sweep, float alpha, int rgb, float detail) {
        if (radius <= 0 || width <= 0 || alpha <= .005f || normal.lengthSqr() < 1e-8) return;
        Matrix4f arc = new Matrix4f(matrix).translate((float) center.x, (float) center.y, (float) center.z)
                .rotate(new org.joml.Quaternionf().rotationTo(0, 0, 1,
                        (float) normal.x, (float) normal.y, (float) normal.z));
        int segments = detail > .72f ? 32 : detail > .5f ? 20 : 12;
        EnergyGeometry.ringBand(out, arc, Math.max(0, radius - width), radius, segments, start, sweep,
                alpha, alpha * .85f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f);
    }

    void renderGui(LivingEntity player, GuiGraphics gui, float partial) {
        if (stopped || player.getId() != subject || !player.isAlive()) return;
        long now = player.level().getGameTime();
        float remaining = expires - now - partial;
        float close = FxEnvelope.smooth((now - born + partial) / 5);
        float strike = hitStrength(now, partial);
        int w = gui.guiWidth(), h = gui.guiHeight();
        int inset = Math.max(5, Math.min(w, h) / 22);
        int length = Math.max(13, Math.min(w, h) / 7);
        float restore = released == Long.MIN_VALUE ? 0 : 1 - FxEnvelope.smooth((now - released + partial) / 6);
        if (released == Long.MIN_VALUE && remaining <= 0 || released != Long.MIN_VALUE && restore <= 0) return;
        Vec3 left = AncientFieldBrush.UP.cross(player.getViewVector(partial)).normalize();
        float side = (float) left.dot(contact);
        for (int sign = -1; sign <= 1; sign += 2) {
            float localHit = remaining > 0 ? strike * Mth.clamp(.58f - side * sign * .48f, .10f, 1) : 0;
            float opacity = released == Long.MIN_VALUE ? close * (.69f + .24f * localHit) : restore * (healed ? .69f : .44f);
            int x = sign < 0 ? inset : w - inset;
            int x2 = x - sign * length;
            int y = inset;
            int color = argb(opacity, localHit > .28f || healed ? IVORY : GOLD);
            gui.hLine(Math.min(x, x2), Math.max(x, x2), y, color);
            gui.vLine(x, y, y + length / 2, color);
            int dim = argb(opacity * .46f, AMBER);
            gui.hLine(Math.min(x, x2) + 3, Math.max(x, x2) - 3, y + 3, dim);
            if (released == Long.MIN_VALUE) {
                int count = Mth.ceil(5 * Mth.clamp(remaining / AncientStatusFx.STASIS_TICKS, 0, 1));
                for (int j = 0; j < count; ++j) {
                    int offset = (j + 1) * (length / 5);
                    int mark = x - sign * offset;
                    gui.fill(mark, y + 7, mark + 1, y + 10, color);
                }
            }
            if (localHit > .04f) {
                int edge = sign < 0 ? inset : w - inset - 2;
                int middle = h * 4 / 9;
                int reach = (int) (length * (.54 + (1 - strike) * .35));
                gui.fill(edge, middle - reach, edge + 2, middle + reach, argb(localHit * .89f, IVORY));
                gui.fill(edge - sign * 4, middle - reach / 2, edge - sign * 4 + 1, middle + reach / 2, argb(localHit * .47f, GOLD));
            }
        }
    }

    private float hitStrength(long tick, float partial) {
        if (hit == Long.MIN_VALUE) return 0;
        float age = tick - hit + partial;
        return age < 0 ? 0 : 1 - FxEnvelope.smooth(age / HIT_TICKS);
    }

    private static int argb(float alpha, int rgb) {
        return ((int) (255 * Mth.clamp(alpha, 0, 1)) << 24) | rgb;
    }

    private static Vec3 at(Vec3 direction, double radius, double y) {
        return new Vec3(direction.x * radius, y, direction.z * radius);
    }

    private static void strip(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 normal,
                              float width, int rgb, float alpha) {
        Vec3 offset = normal.cross(b.subtract(a)).normalize().scale(width);
        quad(out, matrix, a.subtract(offset), b.subtract(offset), b.add(offset), a.add(offset), rgb, alpha);
    }

    private static void quad(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        panel(out, matrix, a, b, c, d, 0, 1, rgb, alpha);
    }

    private static void panel(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                              float u0, float u1, int rgb, float alpha) {
        vertex(out, matrix, a, u0, 0, rgb, alpha);
        vertex(out, matrix, b, u1, 0, rgb, alpha);
        vertex(out, matrix, c, u1, 1, rgb, alpha);
        vertex(out, matrix, d, u0, 1, rgb, alpha);
    }

    private static int tint(int from, int to, float mix) {
        return Mth.lerpInt(mix, from >> 16, to >> 16) << 16
                | Mth.lerpInt(mix, from >> 8 & 255, to >> 8 & 255) << 8
                | Mth.lerpInt(mix, from & 255, to & 255);
    }

    private static void vertex(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 point, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
