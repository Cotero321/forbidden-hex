package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.post.GravitySceneLensRenderer;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.EnumSet;
import java.util.Random;

import static com.example.akaishi.forbidden.magic.ancient.AncientSpell.*;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.*;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;

public final class AncientFieldActionVisuals implements AncientFxDirector.Effect {
    private static final EnumSet<AncientSpell> RECIPES = EnumSet.of(ICE_ARROW, DRAGON_BOMB, WITHER_BOMB,
            CORE_ERUPTION, METEOR, GRAVITY_WELL, THUNDERCLOUD, MAGMA_RIFT,
            SANCTUARY, KINDLE,
            HEALING_BANE, KILLING_CURSE);
    private final VisualTrail trail = new VisualTrail();
    private AncientSpellFx event;
    private Cue cue;
    private Vec3 previous;
    private long lastTick = Long.MIN_VALUE;
    private int ink;
    private AncientThundercloudVisual.Strike thunderStrike;
    private AncientMagmaRiftVisual magmaRift;
    private AncientDragonBombVisual dragonBreath;
    private AncientFractureVisual fracture;

    public static void register() {
        for (AncientSpell spell : RECIPES) AncientFxDirector.registerRecipe(spell, AncientFieldActionVisuals::new);
    }

    @Override public void onEvent(ClientLevel level, AncientSpellFx next) {
        previous = event == null ? next.a() : event.a();
        cue = Cue.from(next.flags());
        event = next;
        thunderStrike = cue == Cue.LIGHTNING && next.spell() == THUNDERCLOUD
                ? new AncientThundercloudVisual.Strike(level, next) : null;
        if (next.spell() == MAGMA_RIFT && (cue == Cue.FIELD || cue == Cue.FIELD_PULSE)
                && next.phase() != AncientSpellFx.Phase.STOP && next.phase() != AncientSpellFx.Phase.END) {
            if (magmaRift == null || (next.flags() & 65535) % 20 == 0)
                magmaRift = new AncientMagmaRiftVisual(level, next);
        } else magmaRift = null;
        if (next.spell() == DRAGON_BOMB && (cue == Cue.FIELD || cue == Cue.FIELD_PULSE)
                && next.phase() != AncientSpellFx.Phase.STOP && next.phase() != AncientSpellFx.Phase.END) {
            dragonBreath = new AncientDragonBombVisual(level, next);
        } else dragonBreath = null;
        if ((next.spell() == WITHER_BOMB && cue == Cue.FIELD
                || next.spell() == CORE_ERUPTION && (cue == Cue.FIELD || cue == Cue.FIELD_PULSE))
                && next.phase() != AncientSpellFx.Phase.STOP && next.phase() != AncientSpellFx.Phase.END) {
            if (fracture == null || fixedFieldUpdate(next)) fracture = new AncientFractureVisual(level, next);
        } else fracture = null;
        GravityClientProbe.packet(next);
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        if (cue == Cue.BOLT && next.spell() != WITHER_BOMB && next.phase() == AncientSpellFx.Phase.UPDATE) trail.add(next.b(), next.worldTick(), 10);
        if (cue == Cue.FIELD && next.spell() == ARCANE_STORM) trail.add(next.a(), next.worldTick(), 20);
        if (cue == Cue.RESCUE) trail.add(next.b(), next.worldTick(), 8);
    }

    private boolean fixedFieldUpdate(AncientSpellFx next) {
        return cue == Cue.FIELD && next.phase() == AncientSpellFx.Phase.UPDATE;
    }

    private int lifetime() {
        if (cue == null) return 0;
        return switch (cue) {
            case FIELD -> 24;
            case BOLT -> switch (event.phase()) {
                case HIT -> event.spell() == ICE_ARROW && event.targetId() >= 0 ? 60 : 8;
                case BEGIN, UPDATE -> 5;
                default -> 3;
            };
            case ACTION -> switch (event.spell()) {
                case FRENZY_WAVE -> 10 + (int) Math.ceil(event.a().distanceTo(event.b()));
                case CHAIN_LIGHTNING -> 8 + (event.flags() & 3);
                case KILLING_CURSE -> 27;
                case SWAP, BLINK -> 6;
                case PURGE_FIELD, HEALING_BANE -> 14;
                default -> 12;
            };
            case FIELD_PULSE -> event.spell() == CORE_ERUPTION ? 19 : 10;
            case SOUL_RISE -> 20;
            case SIGIL, SIGIL_SPENT -> 0;
            case WALL_HIT -> 12;
            case HEAL -> 14;
            case LIGHTNING -> thunderStrike == null ? 9 : AncientThundercloudVisual.STRIKE_TICKS;
            case FINISH -> 8;
            case THORNS, SPLINTER -> 4;
            case RESCUE -> 3;
        };
    }

    @Override public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        int elapsed = (int) (now - event.worldTick());
        if (elapsed >= lifetime()) return false;
        if (elapsed < 0 || now == lastTick) return true;
        lastTick = now;
        if (event.spell() == DRAGON_BOMB || event.spell() == WITHER_BOMB || event.spell() == CORE_ERUPTION) {
            if (fracture != null) fracture.particles(level, event.a(), elapsed + (event.flags() & 65535), elapsed,
                    cue == Cue.FIELD_PULSE);
            return true;
        }
        Vec3 at = event.a();
        int age = elapsed + (event.flags() & 65535);
        int count = 0;
        double spread = 0;
        boolean field = cue == Cue.FIELD;
        if (field) {
            switch (event.spell()) {
                case MAGMA_RIFT -> count = age >= 8 && age < 92 && (age & 1) == 0 ? 2 : 0;
                case GRAVITY_WELL -> count = age % 2 == 0 ? 1 : 0;
                case METEOR -> {
                    if (age >= event.p1() - 20) count = 2;
                    if (age < event.p1()) at = meteor(age);
                }
                default -> { }
            }
            spread = event.spell() == METEOR && age < event.p1() ? .6 : event.p0();
        } else if (cue == Cue.FIELD_PULSE && elapsed == 0) {
            count = switch (event.spell()) {
                case METEOR -> age == (int) event.p1() ? 32 : 4;
                case FROST_TRAP -> 10;
                default -> 4;
            };
            spread = event.p0() * .7;
        } else if (cue == Cue.ACTION && event.spell() == FRENZY_WAVE && elapsed >= 4) {
            Vec3 path = event.b().subtract(event.a());
            Vec3 axis = path.normalize();
            int endTick = 4 + (int) Math.ceil(path.length());
            if (elapsed > endTick) return true;
            at = at.add(axis.scale(Math.min(elapsed - 4, path.length())));
            float detail = ClientVisualBudget.detailScale(level, at);
            if (detail <= .5f) return true;
            int bubbles = elapsed == endTick ? 8 : 2;
            Random random = new Random(now ^ event.instance());
            for (int index = 0; index < (detail <= .72f ? bubbles / 2 : bubbles); index++) {
                Vec3 point = at.add(side(axis).scale(random.nextDouble() * 4 - 2)).add(0, -.5 + random.nextDouble(), 0);
                if (!AkaishiMagicParticles.allowLocal(level, point.x, point.y, point.z)) break;
                var mote = net.minecraft.client.Minecraft.getInstance().particleEngine.createParticle(
                        AkaishiMagicParticles.options(event.spell().source(), event.spell().ink(), SpellCarrierForm.ORB, ink),
                        point.x, point.y, point.z, 0, .045, 0);
                if (mote != null) mote.setLifetime(12);
            }
            return true;
        } else if (elapsed == 0 && (cue == Cue.SPLINTER && event.p0() == 2 || cue == Cue.ACTION && event.spell() == KINDLE && !AncientKindleVisual.ready())) {
            at = event.b(); count = 6; spread = .18;
        } else if (cue == Cue.ACTION && event.spell() == SELF_BURST && elapsed == 3) {
            count = 16; spread = 1.5;
        }
        float detail = ClientVisualBudget.detailScale(level, at);
        if (count == 0 || detail <= .5f) return true;
        if (detail <= .72f) count /= 2;
        Random random = new Random(now ^ event.instance());
        for (int index = 0; index < count; index++) {
            Vec3 offset = radial(random.nextDouble() * 2 * Math.PI, spread * Math.sqrt(random.nextDouble()), 0);
            if (event.spell() == MAGMA_RIFT) {
                offset = magmaRift == null ? null : magmaRift.mote(random);
                if (offset == null) continue;
            }
            Vec3 point = at.add(offset).add(0, .12, 0);
            if (field && event.spell() == GRAVITY_WELL) {
                Vec3 velocity = offset.normalize().scale(-.2);
                if (!AkaishiMagicParticles.allowLocal(level, point.x, point.y, point.z)) break;
                net.minecraft.client.Minecraft.getInstance().particleEngine.createParticle(
                        AkaishiMagicParticles.options(event.spell().source(), event.spell().ink(), SpellCarrierForm.FIELD, ink),
                        point.x, point.y, point.z, velocity.x, velocity.y, velocity.z);
            } else AkaishiMagicParticles.trail(level, event.spell().source(), event.spell().ink(), SpellCarrierForm.FIELD,
                    ink, point.x, point.y, point.z, 1, .08);
        }
        return true;
    }

    private Vec3 meteor(float age) {
        float fraction = Mth.clamp((age - event.p1() + 20) / 20f, 0, 1);
        return event.b().lerp(event.a(), fraction * fraction);
    }

    @Override public GravitySceneLensRenderer.Field gravityLens(ClientLevel level, float partialTick) {
        if (cue != Cue.FIELD || event.spell() != GRAVITY_WELL) return null;
        float elapsed = level.getGameTime() - event.worldTick() + partialTick;
        if (elapsed >= -1 && elapsed < 0 && event.phase() == AncientSpellFx.Phase.UPDATE) elapsed = 0;
        if (elapsed < 0 || elapsed >= lifetime()) return null;
        return AncientGravityVisual.lens(event.a(), (event.flags() & 65535) + elapsed);
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (cue == null) return;
        float elapsed = level.getGameTime() - event.worldTick() + frame.partialTick();
        // A field refresh or its final pulse can arrive one tick ahead of the local render clock.
        // The anchor is fixed, so keep the geometry visible across that handoff.
        boolean fixedFieldRefresh = fixedFieldUpdate(event);
        if (elapsed >= -1 && elapsed < 0
                && (event.spell() == GRAVITY_WELL && (fixedFieldRefresh || cue == Cue.FIELD_PULSE)
                    || event.spell() == SANCTUARY && (fixedFieldRefresh || cue == Cue.FINISH)
                    || event.spell() == THUNDERCLOUD && fixedFieldRefresh
                    || event.spell() == MAGMA_RIFT && (fixedFieldRefresh || cue == Cue.FIELD_PULSE)
                    || event.spell() == DRAGON_BOMB || event.spell() == WITHER_BOMB || event.spell() == CORE_ERUPTION)) {
            elapsed = 0;
        }
        if (elapsed < 0 || elapsed >= lifetime()) return;
        Vec3 camera = frame.camera().getPosition();
        Vec3 origin = event.a();
        if (cue == Cue.FIELD && event.spell() == ARCANE_STORM) origin = previous.lerp(origin, Mth.clamp(elapsed / 3, 0, 1));
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        var brush = new AncientFieldBrush(frame.poseStack(), buffers, ink, detail, frame.camera().rotation());
        Vec3 outlet = origin;
        boolean shaderHandBridge = false;
        boolean longBridge = event.spell() == DRAGON_BOMB || event.spell() == WITHER_BOMB;
        boolean boltBridge = cue == Cue.BOLT && event.p0() < (longBridge ? 4 : 3)
                && (event.flags() & 1) == 0;
        boolean bridge = boltBridge
                || cue == Cue.SPLINTER || cue == Cue.RESCUE || cue == Cue.ACTION && switch (event.spell()) {
                    case STUPEFY, KINDLE, KILLING_CURSE, SONIC_BOOM, FRENZY_WAVE -> true;
                    case CHAIN_LIGHTNING -> (event.flags() & 3) == 0;
                    default -> false;
                };
        if (bridge && level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            boolean witherBolt = cue == Cue.BOLT && event.spell() == WITHER_BOMB;
            var mc = Minecraft.getInstance();
            shaderHandBridge = witherBolt && mc.getCameraEntity() == caster && caster == mc.player
                    && mc.options.getCameraType().isFirstPerson()
                    && ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE;
            if (shaderHandBridge) {
                Vec3 ray = WandTipEffects.shaderCrystalRay(level, caster.getUUID(), event.hand(),
                        frame.poseStack(), frame.projection());
                outlet = ray == null ? null : camera.add(ray.scale(1.38));
            } else {
                Vec3 crystal = witherBolt ? WandTipEffects.worldCrystalTip(level, caster.getUUID(), event.hand(),
                        frame.poseStack(), frame.projection(), camera, frame.partialTick()) : null;
                outlet = crystal != null ? crystal : FxAnchor.outlet(level, caster, event.hand(),
                        frame.poseStack(), frame.projection(), camera, frame.partialTick());
            }
        }
        // Ⅰ-C：I04 寒冰箭 / I13 引火咒着色器可用时走专用写法（世界坐标、未平移的视图矩阵），否则回到原写法。
        Matrix4f view = new Matrix4f(brush.pose.last().pose());
        boolean iceShader = cue == Cue.BOLT && event.spell() == ICE_ARROW && AncientIceArrowVisual.ready();
        brush.pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
        float age = (event.flags() & 65535) + elapsed;
        Vec3 end = event.b().subtract(origin);
        switch (cue) {
            case FIELD, FIELD_PULSE, FINISH -> {
                if (dragonBreath != null) dragonBreath.render(brush, age, elapsed, cue == Cue.FIELD_PULSE, event.a().hashCode());
                else if (magmaRift != null) magmaRift.render(brush, age, elapsed, cue == Cue.FIELD_PULSE);
                else if (fracture != null) fracture.render(brush, age, elapsed, event.p1(), cue == Cue.FIELD_PULSE);
                else if (event.spell() != WITHER_BOMB && event.spell() != CORE_ERUPTION)
                    AncientGroundRecipes.paint(brush, event, cue, age, elapsed, end, camera.distanceTo(origin));
            }
            case BOLT -> {
                if (event.spell() == DRAGON_BOMB) {
                    AncientDragonBombVisual.bolt(brush, level, event, trail, end, outlet.subtract(origin),
                            camera.subtract(origin), elapsed);
                } else if (event.spell() == WITHER_BOMB) {
                    AncientFractureVisual.bolt(brush, level, event, end, outlet == null ? null : outlet.subtract(origin),
                            camera.subtract(origin), elapsed, shaderHandBridge);
                } else if (!(iceShader && AncientIceArrowVisual.bolt(level, buffers, view, camera, event, trail,
                        outlet.subtract(origin), elapsed, frame.partialTick(), detail)))
                    bolt(brush, level, end, outlet.subtract(origin), elapsed, frame.partialTick());
            }
            default -> {
                if (thunderStrike != null) thunderStrike.render(brush, elapsed);
                else if (!(cue == Cue.ACTION && event.spell() == KINDLE
                        && AncientKindleVisual.paint(level, buffers, view, camera, event, outlet, elapsed, detail)))
                    AncientActionRecipes.paint(brush, event, cue, elapsed, outlet.subtract(origin), end);
            }
        }
        if (cue == Cue.RESCUE || cue == Cue.FIELD && event.spell() == ARCANE_STORM || cue == Cue.BOLT && !iceShader && event.spell() != DRAGON_BOMB && event.spell() != WITHER_BOMB && event.phase() == AncientSpellFx.Phase.UPDATE) {
            Vec3 last = null;
            for (var sample : trail.samples()) {
                float fade = 1 - (level.getGameTime() - sample.tick() + frame.partialTick()) / (event.spell() == ARCANE_STORM ? 20f : event.spell() == ICE_ARROW ? 6f : 10f);
                Vec3 next = sample.position().subtract(origin);
                if (last != null && fade > 0) brush.tube(last, next, .012f, (event.spell() == ARCANE_STORM ? .2f : .055f) * fade, brush.rim, .52f * fade);
                last = next;
            }
        }
    }

    private void bolt(AncientFieldBrush brush, ClientLevel level, Vec3 end, Vec3 outlet, float elapsed, float partial) {
        boolean ice = event.spell() == ICE_ARROW;
        if (event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.RESIST) {
            if (elapsed < 8) brush.arc(Vec3.ZERO, end.normalize(), .08f + elapsed * .08f, .045f, 0,
                    event.phase() == AncientSpellFx.Phase.RESIST ? 220 : 360, .8f * (1 - elapsed / 8), brush.rim);
            if (ice && event.phase() == AncientSpellFx.Phase.HIT) {
                if (elapsed < 8) for (int index = 0; index < 4; index++) {
                    Vec3 normal = end.normalize(), side = side(normal);
                    double angle = index * Math.PI / 2 + event.instance();
                    Vec3 shards = side.scale(Math.cos(angle)).add(normal.cross(side).scale(Math.sin(angle)));
                    brush.crystal(normal.add(shards).scale(.10 * elapsed).add(0, -.007 * elapsed * elapsed, 0), .05f, .1f, elapsed * 8, brush.rim, .7f);
                }
                if ((event.flags() & 1) == 0 && level.getEntity(event.targetId()) instanceof LivingEntity target && target.isAlive()) {
                    Vec3 feet = target.getPosition(partial).subtract(event.a()).add(0, .06, 0);
                    brush.ring(feet, .5f, .04f, .3f, brush.rim);
                    for (int index = 0; index < 6; index++) brush.crystal(feet.add(radial(index * Math.PI / 3, .48, .06)), .04f, .06f, 0, brush.rim, .55f);
                }
            }
            return;
        }
        if (event.phase() != AncientSpellFx.Phase.BEGIN && event.phase() != AncientSpellFx.Phase.UPDATE) return;
        Vec3 point = event.phase() == AncientSpellFx.Phase.BEGIN ? Vec3.ZERO : end.scale(Mth.clamp(elapsed, 0, 1));
        if ((event.flags() & 1) == 0) point = FxAnchor.bridge(outlet, point, event.p0() + elapsed);
        if (ice) {
            Vec3 axis = end.normalize();
            brush.tube(point.subtract(axis.scale(.28)), point, .002f, .065f, brush.rim, .8f);
            brush.tube(point, point.add(axis.scale(.28)), .065f, .002f, brush.rim, .8f);
        } else {
            brush.orb(point, .22f, .2f, elapsed, .75f, brush.ink);
        }
    }
}
