package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellImpactVfx;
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
import com.example.akaishi.forbidden.magic.visual.SpellVisual;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import org.joml.Matrix4f;

import java.util.List;

final class ReworkDirectVisuals {
    private ReworkDirectVisuals() {}

    static SpellVisual impact(ReworkFxDirector.Style style, ReworkCastFx event) {
        var descriptor = style.descriptor();
        if (descriptor == null || event.phase() != ReworkCastFx.Phase.HIT) return null;
        var effect = descriptor.effects().get(event.effectIndex());
        if (!effect.motif().primitive().equals("contact_cone")) return null;
        return SpellVisual.assemble(effect.word(), "instant", effect.ink(), descriptor.source(), 1, 1, 1, List.of(effect.word()));
    }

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
        boolean atOutlet = burst || switch (event.phase()) { case CHARGE, HOLD, COMMIT, FAIL -> true; default -> false; };
        float detail = ClientVisualBudget.detailScale(level, atOutlet ? event.a() : event.b());
        if (detail <= 0) return;
        var outlet = event.a();
        boolean attachedPulse = event.phase()==ReworkCastFx.Phase.PULSE && style.delivery().equals(WordKey.ATTACH.label());
        if ((atOutlet || attachedPulse) && level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 hand = WandTipEffects.shaderWordOutlet(level, caster.getUUID(), event.hand(), pose, frame.projection(), camera);
            outlet = hand != null ? hand : FxAnchor.outlet(level,caster,event.hand(),pose,frame.projection(),camera,frame.partialTick());
        } else if (atOutlet) return;
        var origin = event.phase()==ReworkCastFx.Phase.ORBIT && level.getEntity(event.casterId()) instanceof LivingEntity owner
                ? owner.getPosition(frame.partialTick()).add(0,owner.getBbHeight()*.55,0) : atOutlet ? outlet : event.b();
        if (event.phase() == ReworkCastFx.Phase.EROSION
                && level.getEntity(event.targetId()) instanceof LivingEntity target)
            origin = target.getPosition(frame.partialTick()).add(0, target.getBbHeight() * .5, 0);
        if (InkContact.followsTarget(style, event)) {
            if (!(level.getEntity(event.targetId()) instanceof LivingEntity target)
                    || !target.isAlive() || target.isRemoved() || target.isInvisible()
                    || target.position().distanceToSqr(event.b()) > 100) return;
            origin = target.getPosition(frame.partialTick()).add(0, target.getBbHeight() * .5, 0);
        }
        var relative = origin.subtract(camera);
        float progress = FxEnvelope.smooth(age / cue.ticks());
        float alpha = 1 - progress;
        int ink = style.ink();
        var effect = descriptor == null ? null : descriptor.effects().get(event.effectIndex());
        boolean dark = effect != null && effect.darkBody();
        Vec3 visualOutlet = cue.launchTrace() == null ? null : cue.launchTrace().sample(frame,cue,age);
        pose.pushPose();
        try {
            pose.translate(relative.x,relative.y,relative.z);
            if (event.phase().visualOnly() && event.phase()!=ReworkCastFx.Phase.TRACE && event.phase()!=ReworkCastFx.Phase.HOLD) {
                InkStates.paint(frame,buffers,cue,age,detail,origin);
                return;
            }
            if (event.phase()==ReworkCastFx.Phase.TRACE) {
                InkFlight.paint(frame,buffers,cue,visualOutlet,age,detail);
                return;
            }
            if (cue.blast()!=null) {
                cue.blast().paint(frame,buffers,cue,age,detail);
                return;
            }
            if (InkContact.paint(frame,buffers,cue,age,detail)) return;
            if (burst) {
                var nib = new Matrix4f(pose.last().pose()).rotate(frame.camera().rotation());
                InkFlight.release(buffers,nib,cue,age);
                if (age < 3) body(buffers,nib,style.inkId(),.12f,1-age/3,ink);
                return;
            }
            if (event.phase()==ReworkCastFx.Phase.PULSE) {
                if (InkFields.pulse(frame,buffers,cue,age,detail)) return;
                if (style.delivery().equals(WordKey.ATTACH.label()))
                    ribbon(buffers,pose.last().pose(),outlet.subtract(origin),camera.subtract(origin),ink,alpha,.015f,dark);
                if (style.delivery().equals(WordKey.CHANNEL.label()))
                    channel(buffers,pose.last().pose(),event.a().subtract(origin),camera.subtract(origin),ink,dark,age,detail);
                return;
            }
            if (cue.impact()!=null) {
                pose.pushPose();
                try {
                    float scale=InkFlight.rain(descriptor) ? .105f*InkFlight.rainWeight(descriptor,event.reason()) : .18f;
                    pose.scale(scale,scale,scale);
                    SpellImpactVfx.paint(pose,buffers,cue.impact(),age/20f,frame.camera().rotation(),detail);
                } finally {
                    pose.popPose();
                }
                if (style.delivery().equals(WordKey.PROJECT.label()) || style.delivery().equals(WordKey.SWEEP.label())
                        || style.delivery().equals(WordKey.ORBIT.label()))
                    InkContact.strike(frame,buffers,cue,age,detail);
                else if (detail>.5f && !InkFlight.rain(descriptor)) sparks(frame,buffers,event,age,detail,ink);
                return;
            }
            pose.mulPose(frame.camera().rotation());
            var matrix=pose.last().pose();
            switch (event.phase()) {
                case HOLD -> {
                    float elapsed = event.reason() + age;
                    float held = Math.min(30, elapsed);
                    float fill = held / 30;
                    float radius = .15f - .07f * fill;
                    float opacity = Math.min(1, cue.ticks() - age) * (.35f + .4f * fill);
                    var chargeBuffer = buffers.getBuffer(dark
                            ? EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE, EnergyGeometry.WHITE)
                            : EnergyGeometry.energyType());
                    EnergyGeometry.ringBand(chargeBuffer, matrix, radius*.88f, radius, 24,
                            -90, 60+300*fill, opacity, opacity*.7f, red(ink), green(ink), blue(ink));
                    if (elapsed >= 30 && elapsed < 34) {
                        // Use total held time so refreshed HOLD cues cannot restart the completion pulse.
                        float completion = (elapsed-30)/4;
                        float accentRadius = radius+.035f*completion;
                        ring(buffers,matrix,accentRadius,accentRadius*.94f,
                                opacity*.55f*(1-completion),ink,dark);
                    }
                    body(buffers,matrix,style.inkId(),.025f+.035f*fill,opacity,ink);
                    if (detail>.5f) {
                        for (int index=0; index<3; index++) {
                            float angle=index*2.0944f+held*.065f;
                            var nib=new Matrix4f(matrix).translate((float)Math.cos(angle)*radius,(float)Math.sin(angle)*radius,0).rotateZ(angle);
                            body(buffers,nib,style.inkId(),.022f,opacity*.7f,ink);
                        }
                    }
                }
                case CHARGE, COMMIT -> {
                    boolean charge=event.phase()==ReworkCastFx.Phase.CHARGE;
                    if (charge && InkFlight.burst(descriptor))
                        InkFlight.prepare(buffers,matrix,cue,progress);
                    float radius=charge?.05f+.05f*progress:.10f+.12f*progress;
                    float opacity=charge?.2f+.35f*progress:FxEnvelope.pop(age*4/cue.ticks(),1,3);
                    if (!style.source().isEmpty()) {
                        var source=MagicSource.byIdOrDefault(style.source());
                        float halo=radius*2.4f;
                        if (source==MagicSource.SAN) halo*=1+.08f*(float)Math.sin(age*.31f);
                        ring(buffers,matrix,halo,halo*(source==MagicSource.WHITE?.96f:.82f),opacity*.25f,source.rgb(),source==MagicSource.DARK);
                    }
                    String tip=style.tip();
                    var tipInk=MagicInkTable.get(ReworkPartCatalog.tipInk(tip));
                    int material=tipInk!=null?tipInk.rgb():FxFeedback.tipColor(tip.substring(tip.indexOf(':')+1),ink);
                    boolean darkTip=style.tip().endsWith("_netherite") || style.tip().endsWith("_echo");
                    ring(buffers,matrix,radius,radius*(style.tip().endsWith("_nether_star")?.96f:.82f),
                            opacity*(style.tip().endsWith("_iron")?.8f:1f),material,darkTip);
                    if (darkTip) ring(buffers,matrix,radius*1.04f,radius,opacity*.7f,style.tip().endsWith("_echo")?0x52D6DC:0xC9B8A6,false);
                    body(buffers,matrix,style.inkId(),radius*.65f,opacity,ink);
                }
                case RESISTED -> {
                    var surface=buffers.getBuffer(EnergyRenderTypes.material(com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                    for(int segment=0;segment<3;segment++) EnergyGeometry.ringBand(surface,matrix,.30f,.36f,8,
                            segment*120,70,.5f*alpha,.5f*alpha,158/255f,158/255f,158/255f);
                }
                case FAIL -> failure(buffers,matrix,event.reason(),age,alpha,detail,
                        style.source().isEmpty()?ink:MagicSource.byIdOrDefault(style.source()).rgb());
                case APPLIED -> {
                    if (effect!=null && effect.motif().primitive().equals("inward_motes") && event.amountRatio()>0) {
                        float radius=(float)effect.motif().size()*(1-progress);
                        var rising=new Matrix4f(matrix).translate(0,.32f*progress-.16f,0);
                        for (int i = 0; i < 3; i++) {
                            float angle = 120*i + progress*64;
                            arc(buffers,rising,.05f+radius,.018f+radius,alpha*.74f,ink,dark,angle,96);
                            var leaf = new Matrix4f(rising).rotateZ((float)Math.toRadians(angle)).translate(radius+.032f,0,0);
                            dot(buffers,leaf,.025f+.013f*progress,alpha*.83f,ink,dark);
                        }
                        if (detail>.5f) {
                            int count=Math.max(1,Math.round((detail<1?3:6)*event.amountRatio()));
                            for (int index=0;index<count;index++) {
                                float angle=(float)(Math.PI*2*index/count+progress);
                                var mote=new Matrix4f(matrix).translate((float)Math.cos(angle)*radius,(float)Math.sin(angle)*radius,0);
                                body(buffers,mote,effect.ink(),.025f+.018f*progress,alpha,ink);
                            }
                        }
                    } else dot(buffers,matrix,.06f,alpha,ink,dark);
                }
                case HIT -> dot(buffers,matrix,.08f,alpha,ink,dark);
                default -> { }
            }
        } finally {
            pose.popPose();
        }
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

    private static void sparks(Frame frame, MultiBufferSource.BufferSource buffers, ReworkCastFx event,
                               float age, float detail, int ink) {
        var axis=event.b().subtract(event.a()).normalize();
        var side=axis.cross(Math.abs(axis.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();
        var up=side.cross(axis);
        var pose=frame.poseStack();
        int count=detail<1?2:5;
        for (int index=0; index<count; index++) {
            float local=age-index/(detail<1?1:2);
            if (local<0) continue;
            double angle=(event.session().getLeastSignificantBits()&255)*.025+index*2.4;
            var direction=axis.add(side.scale(Math.cos(angle)*.5)).add(up.scale(Math.sin(angle)*.5)).normalize();
            var offset=direction.scale(.06+.1*local);
            var matrix=new Matrix4f(pose.last().pose()).translate((float)offset.x,(float)offset.y,(float)offset.z).rotate(frame.camera().rotation());
            dot(buffers,matrix,.023f,1-age/4,ink,false);
        }
    }

    static void ribbon(MultiBufferSource.BufferSource buffers,Matrix4f matrix,Vec3 span,Vec3 view,int rgb,float alpha,float width) {
        ribbon(buffers,matrix,span,view,rgb,alpha,width,false);
    }

    /** One paid pulse. Both endpoints stay on the server-confirmed, collision-clipped segment. */
    private static void channel(MultiBufferSource.BufferSource buffers, Matrix4f matrix, Vec3 span,
                                Vec3 view, int rgb, boolean dark, float age, float detail) {
        double length = span.length();
        if (length < .001) return;
        float strength = Math.min(1, (10-age)/2);
        inkStroke(buffers,matrix,span,view,rgb,strength*.68f,.058f,dark);
        int count = detail > .5f ? Math.min(12,Math.max(2,(int)Math.ceil(length/1.5))) : 2;
        for (int index = 0; index < count; index++) {
            // span points back towards the outlet, so decreasing fractions travel towards the endpoint.
            double fraction = 1 - (index + age*.12)/count;
            if (fraction <= 0) continue;
            double tail = Math.min(1,fraction + .35/length);
            Vec3 position = span.scale(fraction);
            var nib = new Matrix4f(matrix).translate((float)position.x,(float)position.y,(float)position.z);
            inkStroke(buffers,nib,span.scale(tail-fraction),view.subtract(position),rgb,strength*.83f,.085f,dark);
        }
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
