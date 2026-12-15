package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkProjectiles;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

final class InkStates {
    private InkStates() {}

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue,
                      float age, float detail, Vec3 origin) {
        var e = cue.event();
        var style = cue.style();
        int rgb = style.ink();
        boolean dark = com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.darkBody(style.inkId());
        float p = age / cue.ticks(), alpha = Math.min(1,(cue.ticks()-age)/2);
        var matrix = frame.poseStack().last().pose();
        var d = style.descriptor();
        switch (e.phase()) {
            case LINK -> {
                // The server resolves the chain in one tick. Only stagger confirmed segments.
                float travel = Math.min(1, age/ReworkFxDirector.LINK_TRAVEL);
                float drain = Math.max(0, (age-ReworkFxDirector.LINK_TRAVEL)/3);
                var path = e.b().subtract(e.a());
                var head = path.scale(travel-1);
                var tip = new Matrix4f(matrix).translate((float)head.x,(float)head.y,(float)head.z);
                String ink = d == null ? style.inkId()
                        : d.inks().getOrDefault(WordKey.CHAIN.word().id(), style.inkId());
                var entry = MagicInkTable.get(ink);
                int edge = entry == null ? rgb : entry.rgb();
                boolean darkEdge = ReworkFxDescriptor.darkBody(ink);
                inkStroke(buffers,tip,path.scale(drain-travel),frame.camera().getPosition().subtract(e.b()).subtract(head),
                        edge,alpha*(1-drain),.061f,darkEdge);
                if (drain < 1) {
                    tip.rotate(frame.camera().rotation());
                    dot(buffers,tip,.035f*(1-drain),alpha,edge,darkEdge);
                    if (detail>.5f) body(buffers,tip,ink,.095f*(1-drain),alpha,edge);
                }
            }
            case ORBIT -> {
                if (d==null || !(frame.level().getEntity(e.casterId()) instanceof LivingEntity owner)) return;
                double radius=ReworkWorldAmounts.hp(d.effects().get(0).space().range());
                var offset=e.b().subtract(e.a());
                double phase=Math.atan2(offset.z,offset.x)+age*Math.PI*2/ReworkProjectiles.ORBIT_PERIOD;
                int branches=d.effects().get(0).space().branches();
                for(int i=0;i<branches;i++) {
                    if ((e.reason() & 1<<i)==0) continue;
                    double a=phase+Math.PI*2*i/branches;
                    Vec3 at=origin.add(Math.cos(a)*radius,0,Math.sin(a)*radius);
                    BlockPos block = BlockPos.containing(at);
                    if (!frame.level().hasChunkAt(block)) continue;
                    var shape = frame.level().getBlockState(block).getCollisionShape(frame.level(),block);
                    Vec3 local = at.subtract(block.getX(),block.getY(),block.getZ());
                    if (shape.toAabbs().stream().anyMatch(box -> box.inflate(1e-7).contains(local))) continue;
                    var nib=new Matrix4f(matrix).translate((float)(at.x-origin.x),(float)(at.y-origin.y),(float)(at.z-origin.z))
                            .rotate(frame.camera().rotation()).rotateZ((float)a);
                    body(buffers,nib,style.inkId(),.145f,alpha,rgb);
                    dot(buffers,nib,.041f,alpha*.87f,rgb,dark);
                    var tangent = new Vec3(-Math.sin(a), 0, Math.cos(a));
                    InkFlight.crystal(frame,buffers,at.subtract(origin),tangent,.94f,1.17f,alpha,rgb);
                    if (detail>.5f) InkFlight.orbitTail(frame,buffers,owner,at,origin,rgb,alpha);
                }
            }
            case ARM, ECHO -> {
                if (d==null) return;
                if (InkFields.linearBoundary(frame,buffers,cue,age,alpha)) return;
                if (e.phase()==com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase.ECHO
                        && d.singleTarget() && d.delivery().equals(WordKey.PROJECT.label())) {
                    // 你投爆回 has no splash. Only the original contact can echo.
                    var seal = new Matrix4f(matrix).rotate(frame.camera().rotation()).rotateZ(p*2.1f);
                    float r = InkBlast.SINGLE_RADIUS * (1 - .7f*p*p);
                    for (int i=0; i<3; i++) arc(buffers,seal,r,r*.83f,alpha*.8f,rgb,true,i*120,84-48*p);
                    return;
                }
                float radius=Math.max(.18f,ReworkWorldAmounts.hp(d.effects().get(0).space().radius()));
                var ground=new Matrix4f(matrix).translate(0,InkFields.groundLift(frame,origin),0).rotateX((float)-Math.PI/2);
                boolean echo=e.phase()==com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase.ECHO;
                WordKey timing = echo ? WordKey.ECHO : WordKey.TRIGGER;
                String ink = d.inks().getOrDefault(timing.word().id(), style.inkId());
                var entry = MagicInkTable.get(ink);
                int accent = entry == null ? rgb : entry.rgb();
                boolean shade = ReworkFxDescriptor.darkBody(ink);
                float gap = echo ? 180 : 90 * Math.max(0, 1 - age);
                InkFields.groundArc(frame,buffers,matrix,origin,radius,.082f,alpha*(echo?.96f:.87f),
                        rgb,dark,gap/2,360-gap,detail);
                if (!echo && d.effects().get(0).space().dimensions().containsKey("innerRadius")) {
                    float inner = ReworkWorldAmounts.hp(d.effects().get(0).space().dimensions().get("innerRadius"));
                    InkFields.groundArc(frame,buffers,matrix,origin,inner+.055f,.055f,alpha*.73f,
                            accent,shade,gap/2,360-gap,detail);
                }
                // Keep the original footprint still while the opposite stroke curls back.
                float curl = echo ? p*p : 0;
                float reach = radius * (1 - curl);
                if (echo && reach > .035f)
                    InkFields.groundArc(frame,buffers,matrix,origin,reach,.053f,alpha*(.56f+.4f*p),
                            accent,shade,-90+135*curl,180-120*curl,detail);
                int count=detail>.5f?8:4;
                for(int i=0;i<count;i++) {
                    if (!echo && i==0 && gap>0) continue;
                    float t = i/(float)(count-1);
                    float a = echo ? (float)Math.toRadians(-90+135*curl+t*(180-120*curl))
                            : (float)(i*Math.PI*2/count);
                    var mark = new Matrix4f(ground).translate((float)Math.cos(a)*reach,
                            (float)Math.sin(a)*reach,0).rotateZ(a);
                    float size = echo ? Math.min(.032f + .045f*t, reach * .12f) : .05f;
                    body(buffers,mark,ink,size,alpha*(echo ? .8f : .55f),accent);
                }
            }
            case EROSION -> {
                var at=frame.level().getEntity(e.targetId());
                if (!(at instanceof LivingEntity target)) return;
                if (!target.isAlive() || target.isRemoved()) return;
                float width=target.getBbWidth(), height=target.getBbHeight();
                float fade=1-p*p;
                float ease=1-(1-p)*(1-p);
                float strength=Math.min(1,age/1.2f)*fade;
                float size=Math.max(.11f,Math.min(.26f,Math.min(width*.24f,height*.18f)));
                var rotation=frame.camera().rotation();
                // Project the box onto the billboard normal, including oblique views.
                var n=rotation.transform(new org.joml.Vector3f(0,0,1));
                float depth=(width*(Math.abs(n.x)+Math.abs(n.z))+height*Math.abs(n.y))*.5f+.04f;
                // Muzzles and animated limbs can extend beyond the collision box.
                float distance=(float)frame.camera().getPosition().distanceTo(origin);
                depth=Math.min(depth+Math.min(.62f,width*.68f),distance*.48f);
                float perspective=1-depth/Math.max(.01f,distance);
                var towards=frame.camera().getPosition().subtract(origin).scale(1-perspective);
                var plane=new Matrix4f(matrix).translate((float)towards.x,(float)towards.y,(float)towards.z)
                        .rotate(rotation).scale(size*perspective);
                var foot=new Matrix4f(matrix).translate(0,.025f-height*.5f,0).rotateX((float)-Math.PI/2);
                float radius=Math.max(.36f,width*.78f)*(1.15f-.3f*ease);
                ring(buffers,foot,radius,radius-.032f,.58f*fade,rgb,true);

                // Each confirmed hit cuts a new gap into the contracting ink seal.
                float start=e.reason()*83f+ease*25;
                var inkSurface=buffers.getBuffer(com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes.material(
                        com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.EMISSIVE,
                        com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.WHITE));
                float rim=1.16f-.42f*ease;
                for(int i=0;i<3;i++)
                    com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.ringBand(inkSurface,plane,
                            rim-.14f,rim,12,start+120*i,106-32*ease,strength,.64f*strength,
                            (rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f);
                var view=new Vec3(0,0,1);
                int edge=com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.photonRgb(rgb);
                var glyph=new Matrix4f(plane).scale(rim);
                var split=new Matrix4f(glyph).translate(-.23f,.77f,0);
                ribbon(buffers,split,new Vec3(.26,-.71,0),view,edge,strength,.17f,false);
                var fork=new Matrix4f(glyph).translate(.03f,.06f,0);
                ribbon(buffers,fork,new Vec3(-.58,-.35,0),view,rgb,strength,.16f,dark);
                ribbon(buffers,fork,new Vec3(.26,-.82,0),view,edge,strength,.135f,false);
                for(int i=0;i<(detail>.5f?3:1);i++) {
                    float a=(float)Math.toRadians(start+i*120);
                    float fall=Math.max(0,p-i*.055f);
                    float r=(rim+.27f)*(1-.65f*fall);
                    var bit=new Matrix4f(plane).translate((float)Math.cos(a)*r,
                            (float)Math.sin(a)*r-1.55f*fall*fall,0).rotateZ(a).scale(.78f,1.35f,1);
                    body(buffers,bit,style.inkId(),.32f-.14f*p,strength,rgb);
                }
            }
            default -> { }
        }
    }
}
