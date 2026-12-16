package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.FxFeedback;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import org.joml.Matrix4f;

final class ReworkDirectVisuals {
    private ReworkDirectVisuals() {}

    static void paint(ClientLevel level, Frame frame, MultiBufferSource.BufferSource buffers,
                      ReworkFxDirector.Cue cue, float age) {
        var event = cue.event();
        var style = cue.style();
        var descriptor = style.descriptor();
        var camera = frame.camera().getPosition();
        var pose = frame.poseStack();
        if (event.phase() == ReworkCastFx.Phase.SCREEN || event.phase() == ReworkCastFx.Phase.SCREEN_RIPPLE) {
            InkScreens.paint(frame, buffers, cue, age);
            return;
        }
        boolean burst = InkFlight.burst(descriptor) && (event.phase()==ReworkCastFx.Phase.COMMIT
                || event.phase()==ReworkCastFx.Phase.PULSE);
        boolean satellites = event.phase() == ReworkCastFx.Phase.APPLIED && descriptor != null
                && descriptor.effects().get(event.effectIndex()).motif().primitive().equals("outlet_satellites");
        boolean atOutlet = satellites || burst || switch (event.phase()) { case CHARGE, HOLD, COMMIT, FAIL -> true; default -> false; };
        float detail = ClientVisualBudget.detailScale(level, atOutlet ? event.a() : event.b());
        if (detail <= 0) return;
        var outlet = event.a();
        if (atOutlet && level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 hand = WandTipEffects.shaderWordOutlet(level, caster.getUUID(), event.hand(), pose, frame.projection(), camera);
            outlet = hand != null ? hand : FxAnchor.outlet(level,caster,event.hand(),pose,frame.projection(),camera,frame.partialTick());
        } else if (atOutlet) return;
        var origin = event.phase()==ReworkCastFx.Phase.ORBIT && level.getEntity(event.casterId()) instanceof LivingEntity owner
                ? owner.getPosition(frame.partialTick()).add(0,owner.getBbHeight()*.55,0) : atOutlet ? outlet : event.b();
        // A server-authorized receipt can still show the contact point. Never track a hidden body.
        boolean hiddenTarget = event.targetId() >= 0 && event.targetId() != event.casterId()
                && switch (event.phase()) {
                    case PULSE, HIT, APPLIED, RESISTED, EROSION, LINK -> true;
                    default -> false;
                } && level.getEntity(event.targetId()) instanceof LivingEntity subject
                && (subject.isInvisible() || subject.isCrouching());
        if (hiddenTarget) {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getId() != event.casterId() && player.getId() != event.targetId()) return;
        }
        if (event.phase() == ReworkCastFx.Phase.EROSION
                && !hiddenTarget
                && level.getEntity(event.targetId()) instanceof LivingEntity target)
            origin = target.getPosition(frame.partialTick()).add(0, target.getBbHeight() * .5, 0);
        if (InkFieldShapes.vortex(descriptor,event) && event.targetId() >= 0) {
            if (!(level.getEntity(event.targetId()) instanceof LivingEntity target)
                    || target.isInvisible() || target.isCrouching() || !target.isAlive() || target.isRemoved()
                    || target.position().distanceToSqr(event.b()) > 100) return;
            origin = target.getPosition(frame.partialTick());
        }
        if (InkContact.followsTarget(style, event)) {
            if (!(level.getEntity(event.targetId()) instanceof LivingEntity target)
                    || !target.isAlive() || target.isRemoved()
                    || target.position().distanceToSqr(event.b()) > 100) return;
            if (!hiddenTarget) origin = target.getPosition(frame.partialTick()).add(0, target.getBbHeight() * .5, 0);
        }
        var relative = origin.subtract(camera);
        float progress = FxEnvelope.smooth(age / cue.ticks());
        float alpha = 1 - progress;
        int ink = style.ink();
        var effect = descriptor == null ? null : descriptor.effects().get(event.effectIndex());
        boolean dark = effect != null && effect.darkBody();
        Vec3 visualOutlet = cue.launchTrace() == null ? null : cue.launchTrace().sample(frame,cue,age);
        // Hand projection needs the unmodified world view, before translating to the paid endpoint.
        WordKey stream = event.phase() == ReworkCastFx.Phase.PULSE && !burst && cue.blast() == null
                && !InkFieldShapes.vortex(descriptor, event)
                ? WordKey.of(style.delivery()) : null;
        Vec3 streamStart = stream == WordKey.ATTACH || stream == WordKey.CHANNEL
                ? InkFlight.streamOutlet(frame, cue) : null;
        pose.pushPose();
        try {
            pose.translate(relative.x,relative.y,relative.z);
            if (event.phase()==ReworkCastFx.Phase.APPLIED && descriptor!=null
                    && InkBlessings.paint(frame,buffers,cue,age,detail)) return;
            if (InkFieldShapes.paint(frame,buffers,cue,origin,age,detail)) return;
            if (event.phase()==ReworkCastFx.Phase.HIT && event.targetId()>=0 && event.amountRatio()>0
                    && descriptor!=null && descriptor.inks().containsKey(WordKey.BREACH.word().id()))
                InkContact.breach(frame,buffers,cue,age);
            if (event.phase().visualOnly() && event.phase()!=ReworkCastFx.Phase.TRACE && event.phase()!=ReworkCastFx.Phase.HOLD) {
                InkStates.paint(frame,buffers,cue,age,detail,origin);
                return;
            }
            if (event.phase()==ReworkCastFx.Phase.TRACE) {
                InkFlight.paint(frame,buffers,cue,visualOutlet,age,detail);
                return;
            }
            if (cue.blast()!=null) {
                if (event.phase()==ReworkCastFx.Phase.PULSE) InkFields.pulse(frame,buffers,cue,age,detail);
                cue.blast().paint(frame,buffers,cue,age,detail);
                return;
            }
            if (InkContact.paint(frame,buffers,cue,age,detail)) return;
            boolean releasing = event.phase() == ReworkCastFx.Phase.COMMIT || burst;
            // The projected hand can be much closer than the physical tip in the world view.
            // Scale only its decoration, keeping the shared launch anchor and flight intact.
            if (releasing && descriptor != null) {
                var mc = Minecraft.getInstance();
                boolean closeHand = mc.player != null && event.casterId() == mc.player.getId()
                        && frame.camera().getEntity() == mc.player && mc.options.getCameraType().isFirstPerson();
                if (closeHand) pose.scale(.59f, .59f, .59f);
                float t = age / Math.min(4, cue.ticks());
                if (t < 1) {
                    var seal = new Matrix4f(pose.last().pose()).rotate(frame.camera().rotation());
                    float opacity = descriptor.inks().containsKey(WordKey.RESTRAIN.word().id()) ? .52f : 1;
                    InkNib.sustain(buffers, seal, style, .315f, t, opacity, detail);
                    InkNib.split(buffers, seal, style, t, opacity * (1 - FxEnvelope.smooth(t)), detail);
                }
            }
            if (burst) {
                var nib = new Matrix4f(pose.last().pose()).rotate(frame.camera().rotation());
                InkFlight.release(buffers,nib,cue,age);
                if (age < 3) {
                    int ramp = InkFlight.accent(descriptor, WordKey.RAMP, ink);
                    int release = InkFlight.accent(descriptor, WordKey.BURST, ink);
                    InkNib.outlet(buffers, nib, InkBrush.Paint.from(ink), ramp, release, age / 3,
                            1 - FxEnvelope.smooth(age / 3), true, detail);
                }
                return;
            }
            if (event.phase()==ReworkCastFx.Phase.PULSE) {
                if (InkFields.pulse(frame,buffers,cue,age,detail)) return;
                if (streamStart != null) InkStream.pulse(frame, buffers, cue, streamStart, age, detail, stream);
                return;
            }
            pose.mulPose(frame.camera().rotation());
            var matrix=pose.last().pose();
            if (descriptor!=null && descriptor.inks().containsKey(WordKey.STEADY.word().id())
                    && (event.phase()==ReworkCastFx.Phase.HOLD || event.phase()==ReworkCastFx.Phase.CHARGE
                    || event.phase()==ReworkCastFx.Phase.COMMIT)) {
                int steady = InkFieldShapes.tint(style,WordKey.STEADY);
                float weight = .74f * Math.min(1,cue.ticks()-age);
                for (int i=0; i<4; i++) arc(buffers,matrix,.068f,.054f,weight,steady,true,90*i-32,64);
            }
            switch (event.phase()) {
                case HOLD -> {
                    float elapsed = event.reason() + age;
                    float held = Math.min(30, elapsed);
                    float fill = held / 30;
                    float opacity = Math.min(1, cue.ticks() - age) * (.48f + .39f * fill);
                    int accent = InkFlight.accent(descriptor, WordKey.CHARGE, ink);
                    InkNib.outlet(buffers, matrix, InkBrush.Paint.from(ink), accent, accent,
                            fill, opacity, false, detail);
                    // Each refresh carries the elapsed time. This closing stroke only fires once.
                    if (elapsed >= 30 && elapsed < 34) {
                        float completion = (elapsed - 30) / 4;
                        var flash = new Matrix4f(matrix).rotateZ(-.56f);
                        InkBrush.glint(InkBrush.paper(buffers), flash, 0, 0, .17f + .13f * completion,
                                1 - completion, InkBrush.Paint.from(accent));
                    }
                }
                case CHARGE, COMMIT -> {
                    boolean charge=event.phase()==ReworkCastFx.Phase.CHARGE;
                    if (charge && InkFlight.burst(descriptor))
                        InkFlight.prepare(buffers,matrix,cue,progress);
                    float opacity = charge ? .42f + .52f * progress : 1 - FxEnvelope.smooth(progress);
                    int source = style.source().isEmpty() ? ink : MagicSource.byIdOrDefault(style.source()).rgb();
                    String tip = style.tip();
                    var tipInk = MagicInkTable.get(ReworkPartCatalog.tipInk(tip));
                    int material = tipInk != null ? tipInk.rgb() : FxFeedback.tipColor(tip.substring(tip.indexOf(':')+1), ink);
                    if (descriptor == null) {
                        legacyOutlet(buffers, matrix, style, material, age, cue.ticks(), charge, progress);
                        return;
                    }
                    if (descriptor.inks().containsKey(WordKey.RESTRAIN.word().id())) opacity *= .52f;
                    InkNib.outlet(buffers, matrix, InkBrush.Paint.from(ink), source, material,
                            progress, opacity, !charge, detail);
                    body(buffers, matrix, style.inkId(), charge ? .04f + .046f*progress : .13f, opacity, ink);
                }
                case RESISTED -> {
                    var surface=buffers.getBuffer(EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                    for(int segment=0;segment<3;segment++) EnergyGeometry.ringBand(surface,matrix,.30f,.36f,8,
                            segment*120,70,.5f*alpha,.5f*alpha,158/255f,158/255f,158/255f);
                }
                case FAIL -> failure(buffers,matrix,event.reason(),age,alpha,detail,
                        style.source().isEmpty()?ink:MagicSource.byIdOrDefault(style.source()).rgb());
                case APPLIED -> {
                    if (event.amountRatio() > 0) dot(buffers,matrix,.06f,alpha,ink,dark);
                }
                case HIT -> dot(buffers,matrix,.08f,alpha,ink,dark);
                default -> { }
            }
        } finally {
            pose.popPose();
        }
    }

    // The same director also receives non-word spell sounds with no compiled descriptor.
    private static void legacyOutlet(MultiBufferSource.BufferSource buffers, Matrix4f matrix,
                                     ReworkFxDirector.Style style, int material, float age, int ticks,
                                     boolean charge, float progress) {
        float radius = charge ? .05f + .05f*progress : .10f + .12f*progress;
        float opacity = charge ? .2f + .35f*progress : FxEnvelope.pop(age*4/ticks,1,3);
        if (!style.source().isEmpty()) {
            var source = MagicSource.byIdOrDefault(style.source());
            float halo = radius * 2.4f;
            if (source == MagicSource.SAN) halo *= 1 + .08f*(float)Math.sin(age*.31f);
            ring(buffers,matrix,halo,halo*(source==MagicSource.WHITE?.96f:.82f),
                    opacity*.25f,source.rgb(),source==MagicSource.DARK);
        }
        boolean darkTip = style.tip().endsWith("_netherite") || style.tip().endsWith("_echo");
        ring(buffers,matrix,radius,radius*(style.tip().endsWith("_nether_star")?.96f:.82f),
                opacity*(style.tip().endsWith("_iron")?.8f:1f),material,darkTip);
        if (darkTip) ring(buffers,matrix,radius*1.04f,radius,opacity*.7f,
                style.tip().endsWith("_echo")?0x52D6DC:0xC9B8A6,false);
        body(buffers,matrix,style.inkId(),radius*.65f,opacity,style.ink());
    }

    static int failureTicks(short reason) {
        if (reason==ReworkCastSessions.Stop.NO_RESOURCES.ordinal()) return 8;
        if (reason==ReworkCastSessions.Stop.COOLDOWN_CHANGED.ordinal() || reason==ReworkCastSessions.Stop.RELEASED.ordinal()) return 6;
        return 4;
    }

    private static void failure(MultiBufferSource.BufferSource buffers,Matrix4f matrix,short reason,float age,float alpha,float detail,int source) {
        boolean released=reason==ReworkCastSessions.Stop.RELEASED.ordinal();
        boolean resource=reason==ReworkCastSessions.Stop.NO_RESOURCES.ordinal();
        boolean cooldown=reason==ReworkCastSessions.Stop.COOLDOWN_CHANGED.ordinal();
        if (!released && !resource && !cooldown) {
            dot(buffers,matrix,.12f,.3f*alpha,0x716D73,true);
            return;
        }
        if (released || detail<=.5f) ring(buffers,matrix,.12f*alpha,.10f*alpha,alpha*.5f,0xA2A0A0,false);
        if (detail<=.5f || released && age<4) return;
        int grey=((source>>16&255)+(source>>8&255)+(source&255))/3;
        int tint=resource?((source&0xFEFEFE)>>>1)+((grey>>>1)*0x010101):0x9E9E9E;
        int count=detail<1?1:cooldown?2:3;
        for (int index=0;index<count;index++) {
            double angle=(index+.5)*2*Math.PI/count;
            float radius=released?(age-4)*.045f:.055f;
            var mote=new Matrix4f(matrix).translate((float)Math.cos(angle)*radius,
                    (float)Math.sin(angle)*radius-(released?0:age*.02f),0);
            dot(buffers,mote,.025f,alpha,tint,false);
        }
    }

    static void body(MultiBufferSource.BufferSource buffers,Matrix4f matrix,String inkId,float radius,float alpha,int rgb) {
        if (inkId.isEmpty()) {
            dot(buffers,matrix,radius,alpha,rgb,false);
            return;
        }
        ResourceLocation texture=switch(ReworkFxDescriptor.texture(inkId)) {
            case "comet" -> SpellVfx.COMET;
            case "shard" -> SpellVfx.SHARD;
            case "streak" -> SpellVfx.STREAK;
            case "wisp" -> SpellVfx.WISP;
            case "spray" -> SpellVfx.SPRAY;
            case "rune" -> SpellVfx.RUNE;
            case "spark" -> SpellVfx.SPARK;
            case "filament" -> SpellVfx.FILAMENT;
            default -> SpellVfx.GLOW;
        };
        boolean dark=ReworkFxDescriptor.darkBody(inkId);
        var surface=dark?EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE,texture):EnergyRenderTypes.glow(texture);
        EnergyGeometry.texturedQuad(buffers.getBuffer(surface),matrix,radius,alpha,red(rgb),green(rgb),blue(rgb));
        if (dark) ring(buffers,matrix,radius,radius*.94f,alpha*.7f,
                com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.photonRgb(rgb),false);
    }

    static void ribbon(MultiBufferSource.BufferSource buffers,Matrix4f matrix,Vec3 span,Vec3 view,int rgb,float alpha,float width) {
        ribbon(buffers,matrix,span,view,rgb,alpha,width,false);
    }

    /** The solid centre keeps short or foreshortened strokes connected through the dry-brush texture. */
    static void inkStroke(MultiBufferSource.BufferSource buffers, Matrix4f matrix, Vec3 span, Vec3 view,
                          int rgb, float alpha, float width, boolean dark) {
        ribbon(buffers, matrix, span, view, rgb, alpha * .68f, width * .24f, dark, EnergyGeometry.WHITE);
        ribbon(buffers, matrix, span, view, rgb, alpha, width, dark);
    }

    static void ribbon(MultiBufferSource.BufferSource buffers,Matrix4f matrix,Vec3 span,Vec3 view,
                               int rgb,float alpha,float width,boolean dark) {
        ribbon(buffers, matrix, span, view, rgb, alpha, width, dark, SpellVfx.STREAK);
    }

    static void ribbon(MultiBufferSource.BufferSource buffers, Matrix4f matrix, Vec3 span, Vec3 view,
                       int rgb, float alpha, float width, boolean dark, ResourceLocation texture) {
        double length=span.length();
        if (length<.001) return;
        var axis=span.scale(1/length);
        var normal=axis.cross(view);
        if (normal.lengthSqr()<1e-8) normal=axis.cross(Math.abs(axis.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0));
        var side=normal.normalize();
        var midpoint=new Matrix4f(matrix).translate((float)span.x*.5f,(float)span.y*.5f,(float)span.z*.5f);
        var surface = dark ? EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE,texture)
                : EnergyRenderTypes.glow(texture);
        EnergyGeometry.texturedRibbon(buffers.getBuffer(surface),midpoint,
                (float)axis.x,(float)axis.y,(float)axis.z,(float)side.x,(float)side.y,(float)side.z,(float)length*.5f,width,alpha,
                red(rgb),green(rgb),blue(rgb));
    }

    static void dot(MultiBufferSource.BufferSource buffers,Matrix4f matrix,float radius,float alpha,int rgb,boolean dark) {
        EnergyGeometry.disc(buffers.getBuffer(dark?EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE,EnergyGeometry.WHITE):EnergyGeometry.energyType()),matrix,radius,8,alpha,0,red(rgb),green(rgb),blue(rgb));
        if (dark) ring(buffers,matrix,radius,radius*.9f,alpha*.7f,
                com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.photonRgb(rgb),false);
    }

    static void ring(MultiBufferSource.BufferSource buffers,Matrix4f matrix,float outer,float inner,float alpha,int rgb,boolean dark) {
        arc(buffers,matrix,outer,inner,alpha,rgb,dark,0,360);
    }

    static void arc(MultiBufferSource.BufferSource buffers, Matrix4f matrix, float outer, float inner,
                    float alpha, int rgb, boolean dark, float start, float span) {
        EnergyGeometry.ringBand(buffers.getBuffer(dark?EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE,EnergyGeometry.WHITE):EnergyGeometry.energyType()),matrix,
                inner,outer,24,start,span,alpha,alpha*.7f,red(rgb),green(rgb),blue(rgb));
    }

    private static float red(int rgb) { return ((rgb>>16)&255)/255f; }
    private static float green(int rgb) { return ((rgb>>8)&255)/255f; }
    private static float blue(int rgb) { return (rgb&255)/255f; }
}
