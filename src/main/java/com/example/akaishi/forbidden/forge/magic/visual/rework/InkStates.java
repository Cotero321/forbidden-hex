package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkProjectiles;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer.Frame;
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
                var span=e.a().subtract(e.b());
                ribbon(buffers,matrix,span,frame.camera().getPosition().subtract(e.b()),rgb,alpha*(1-p),.018f,dark);
                if (detail>.5f)
                    body(buffers,new Matrix4f(matrix).rotate(frame.camera().rotation()),style.inkId(),.08f*(1-p),alpha,rgb);
            }
            case ORBIT -> {
                if (d==null || !(frame.level().getEntity(e.casterId()) instanceof LivingEntity)) return;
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
                    body(buffers,nib,style.inkId(),.13f,alpha,rgb);
                    if (detail>.5f) {
                        var tail=new Vec3(Math.sin(a)*.2,0,-Math.cos(a)*.2);
                        ribbon(buffers,new Matrix4f(matrix).translate((float)(at.x-origin.x),(float)(at.y-origin.y),(float)(at.z-origin.z)),
                                tail,frame.camera().getPosition().subtract(at),rgb,alpha*.5f,.025f,dark);
                    }
                }
            }
            case ARM, ECHO -> {
                if (d==null) return;
                float radius=Math.max(.18f,ReworkWorldAmounts.hp(d.effects().get(0).space().radius()));
                var ground=new Matrix4f(matrix).translate(0,.025f,0).rotateX((float)-Math.PI/2);
                boolean echo=e.phase()==com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase.ECHO;
                float pulse=echo?.85f+.15f*(float)Math.sin(age*.4f):.4f;
                ring(buffers,ground,radius,radius-.022f,alpha*pulse,rgb,dark);
                int count=detail>.5f?8:4;
                for(int i=0;i<count;i++) {
                    float a=(float)(i*Math.PI*2/count);
                    float inward=echo?1-p*.35f:1;
                    var mark=new Matrix4f(ground).translate((float)Math.cos(a)*radius*inward,(float)Math.sin(a)*radius*inward,0).rotateZ(a);
                    body(buffers,mark,"xu",.045f,alpha*pulse,rgb);
                }
            }
            case EROSION -> {
                var at=frame.level().getEntity(e.targetId());
                if (!(at instanceof LivingEntity target)) return;
                var plane = new Matrix4f(matrix).rotate(frame.camera().rotation());
                float radius=(.15f+e.reason()*.035f)*(1-.5f*p);
                for(int i=0;i<(detail>.5f?5:3);i++) {
                    float a=i*2.39996f;
                    var bit=new Matrix4f(plane).translate((float)Math.cos(a)*radius,(float)Math.sin(a)*radius-p*.08f,0).rotateZ(a);
                    body(buffers,bit,style.inkId(),.045f*(1-p),alpha,rgb);
                }
            }
            default -> { }
        }
    }

}
