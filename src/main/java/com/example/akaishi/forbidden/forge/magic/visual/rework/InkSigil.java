package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Spatial;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** Fixed ornaments of a footprint. The light travels, the four marks never rotate with it. */
final class InkSigil {
    // ReworkPlacements.LINE_ELEVATION: ARM sends the footprint ends at ground level.
    private static final float LINE_HEIGHT = .5f;
    private InkSigil() {}

    static void anchors(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Vec3 at, Spatial space, float radius,
                        float age, float alpha, float detail, int ink) {
        if (alpha <= 0 || radius < .36f) return;
        var paint = Paint.from(ink);
        float unit = Math.min(.31f,radius*.122f);
        boolean fine = detail > .5f;
        boolean ring = space.footprint()==Footprint.RING;
        boolean filled = space.footprint()==Footprint.VOLUME && space.selectedVariants().isEmpty();
        float inner = ring ? ReworkWorldAmounts.hp(space.dimensions().get("innerRadius")) : 0;
        var out = paper(buffers);
        for (int i = 0; i < 4; i++) {
            float angle = i*1.5707964f;
            float light = (float)Math.pow(.5+.5*Math.cos(age*.19-angle),3);
            float pulse = alpha*(.58f+.42f*light);
            // The raised keystone occupies the gap between seals. No crossing the hollow centre.
            float turn = angle + (ring || filled ? .7853982f : 0);
            float distance = radius - unit*1.51f;
            float x = (float)Math.cos(turn)*distance, z = -(float)Math.sin(turn)*distance;
            float y = InkFields.groundLift(frame,at.add(x,0,z))+.012f;
            var mark = new Matrix4f(base).translate(x,y,z).rotateX(-1.5707964f).rotateZ(turn).scale(unit);
            gem(out,mark,0,0,1.37f,.46f,paint.bank(),paint.body(),alpha);
            gem(out,mark,0,0,.74f,.24f,paint.body(),paint.silk(),alpha);
            glint(out,mark,0,0,.52f+.23f*light,pulse,paint);
            if (!fine || ring || filled) continue;
            // The plate is the decoration on a filled seal. Only bare anchors get side cuts.
            for (int sign = -1; sign <= 1; sign += 2) {
                var wing = new Matrix4f(mark).scale(1,sign,1).rotateZ(-.55f);
                gem(out,wing,-.06f,.86f,.29f,.132f,paint.body(),paint.light(),pulse);
            }
        }
        if (!ring && !filled) return;
        var leaf = InkLeaf.surface(buffers);
        float depth = Math.min(radius*.395f,radius*.981f - inner);
        if (depth <= 0) return;
        float unfold = FxEnvelope.smooth((age+.45f)*.82f);
        for (int i=0; i<4; i++) {
            double axis = i*Math.PI/2;
            float flash = (float)Math.pow(.5+.5*Math.cos(age*.19-axis),3);
            float span = (.58f+.64f*unfold)*(.73f+.27f*alpha);
            float skirt = depth*(.38f+.62f*unfold);
            InkLeaf.LUNE.mesh(leaf,base,fine ? 10 : 6,2,(u,v) -> {
                double a = axis+(u-.5)*span;
                double reach = radius*.989 - v*skirt;
                double x = reach*Math.cos(a), z = -reach*Math.sin(a);
                float h = InkFields.groundLift(frame,at.add(x,0,z));
                float lift = Math.min(.28f,unit)*(.33f+.48f*flash)*alpha;
                double bow = 4*v*(1-v);
                double y = h + .006 + lift*bow*(.45+.55*Math.sin(Math.PI*u));
                float gleam = (float)Math.pow(.5+.5*Math.cos(a*2-age*.38),3);
                int hue = VisualMath.mixRgb(paint.body(),paint.light(),.17f+.38f*gleam+.24f*v);
                return new PathRibbon.Edge(new Vec3(x,y,z),hue,alpha*(.82f+.18f*flash));
            });
        }
        if (filled) {
            float size = radius*(.39f+.16f*unfold)*(.78f+.22f*alpha);
            InkLeaf.SEAL.mesh(leaf,base,fine ? 4 : 2,fine ? 4 : 2,(u,v) -> {
                float x = (2*u-1)*size, z = (2*v-1)*size;
                float h = InkFields.groundLift(frame,at.add(x,0,z))+.01f;
                double dist = Math.sqrt(x*x+z*z)/size;
                float light = (float)(.5+.5*Math.cos(age*.34-dist*6.4));
                int rgb = VisualMath.mixRgb(paint.body(),paint.silk(),light);
                return new PathRibbon.Edge(new Vec3(x,h,z),rgb,alpha*(.49f+.20f*light));
            });
        }
    }

    /** Two broad, inverted chips curl back to the last paid position. They do not track a target. */
    static void recall(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 origin, float radius, float t,
                       float alpha, float detail, int ink, int source) {
        var leaf = InkLeaf.surface(buffers);
        var paint = Paint.from(ink);
        float open = FxEnvelope.smooth((t-.12f)*4.6f);
        float fade = alpha*(.14f+.86f*open);
        float pull = FxEnvelope.smooth((t-.28f)/.72f);
        float scale = Math.min(1,radius*.6f);
        for (int i = 0; i < 2; i++) {
            double angle = i*Math.PI+.33-4.9*pull;
            InkLeaf.SHEAR.mesh(leaf,matrix,detail > .5f ? 14 : 8,3,(u,v) -> {
                double a = angle+(1-u)*(2.06-.38*pull);
                double fold = Math.sin(Math.PI*u);
                double tip = FxEnvelope.smooth((t-.18f-.34f*(1-u))/.54f);
                double reach = radius*(.96-.19*tip-.49*pull);
                double w = reach*(.31+.17*open)*fold;
                double r = reach-w*v;
                double x = r*Math.cos(a), z = -r*Math.sin(a);
                double y = InkFields.groundLift(frame,origin.add(x,0,z))
                        +scale*open*(.047+.51*fold*(1-.62*pull)*(.41+v)+.09*u);
                int color = VisualMath.mixRgb(v < .5f ? paint.light() : source,ink,v*.77f);
                return new PathRibbon.Edge(new Vec3(x,y,z),color,fade);
            });
        }
    }

    /** Empty the four raised segments clockwise. The clock hand runs along the paid radius. */
    static void countdown(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 origin, float radius,
                          float inner, float t, float detail, int ink) {
        var paint = Paint.from(ink);
        var out = paper(buffers);
        float depth = Math.min(.25f*radius,Math.max(0,(radius-inner)*.82f));
        for (int i=0; i<4; i++) {
            float remaining = Math.min(1,1+i-4*t);
            if (remaining <= 0 || depth <= 0) continue;
            double start = Math.toRadians(6-i*90);
            int steps = Math.max(3,Math.round((detail > .5f ? 11 : 7)*remaining));
            for (int j=0;j<2;j++) {
                boolean top = j==0;
                PathRibbon.emit(out,matrix,steps,1,0,u -> {
                    double a = start+u*remaining*1.414;
                    var radial = new Vec3(Math.cos(a),0,-Math.sin(a));
                    double fold = Math.min(1,Math.min(3.8*u,2.7*(1-u)));
                    double w = depth*fold*Math.min(1,remaining*3);
                    var outer = radial.scale(radius-.015);
                    double y = InkFields.groundLift(frame,origin.add(outer))+.018;
                    var ridge = outer.subtract(radial.scale(.37*w)).add(0,y+.51*w,0);
                    var edge = outer.subtract(radial.scale(top ? 0 : w)).add(0,y,0);
                    float light = (float)(u*u)*(remaining < 1 ? 1 : .41f);
                    int face = top ? VisualMath.mixRgb(paint.silk(),paint.light(),light) : ink;
                    return new PathRibbon.Section(new PathRibbon.Edge(ridge,face,.96f),
                            new PathRibbon.Edge(edge,top ? ink : paint.bank(),.86f));
                });
            }
        }
        double a = 2*Math.PI*t;
        Vec3 offset = new Vec3(radius*Math.sin(a),0,-radius*Math.cos(a));
        var tip = new Matrix4f(matrix).translate((float)offset.x,InkFields.groundLift(frame,origin.add(offset))+.075f,
                (float)offset.z).rotate(frame.camera().rotation()).rotateZ((float)-a);
        float size = Math.min(radius*.2f,.16f+.06f*t);
        gem(out,tip,0,0,size*.5f,size*.72f,paint.body(),paint.light(),1);
        glint(out,tip,0,0,size,1,paint);
    }

    /** Span the clipped ends with a raised cord or a full-height curtain. */
    static void ends(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Vec3 origin, Vec3 line, float half,
                     float height, float age, float alpha, float detail, int ink) {
        double distance = line.length();
        if (distance < .06 || half <= .01) return;
        var dir = line.normalize();
        var y = new Vec3(0,1,0);
        var paint = Paint.from(ink);
        var brush = paper(buffers);
        float lift = height*FxEnvelope.smooth(.18f+.19f*age);
        float cord = height > 0 ? 0 : LINE_HEIGHT;
        var axis = plane(base,dir,y);
        if (lift > .08f && distance > .24)
            curtain(brush, axis, (float)distance, lift, half, age, alpha, detail, paint);
        for (int i = 0; i < 2; i++) {
            var at = origin.add(line.scale(i));
            float ground = InkFields.groundLift(frame,at);
            var post = new Matrix4f(axis).translate((float)distance*i,ground,0).scale(1-2*i,1,1);
            if (height > 0 && lift > ground) {
                float span = Math.min((float)distance*.16f,.28f);
                float high = lift-ground;
                curve(brush,post,8,paint.bank(),paint.silk(),alpha,.041,
                        .015,0,.052,high*.41,0,high*.95,span,high);
                gem(brush,post,.04f,high*.6f,.052f,Math.min(high*.3f,.33f),paint.body(),paint.light(),alpha);
            }
            if (cord > 0 && cord > ground) {
                float clasp = Math.min(half, (float)distance*.21f);
                var knot = new Matrix4f(post).translate(0,cord-ground,0);
                gem(brush,knot,0,(ground-cord)*.5f,clasp*.34f,(cord-ground)*.5f,paint.bank(),paint.silk(),alpha);
                gem(brush,knot,0,0,clasp*.72f,clasp,paint.bank(),paint.light(),alpha);
                glint(brush,knot,0,0,clasp*.75f,alpha,paint);
                knot.rotateY(1.5708f);
                gem(brush,knot,0,0,clasp*.7f,clasp,paint.body(),paint.silk(),alpha);
            }
            var seal = new Matrix4f(post).rotateX(-1.5708f);
            float len = Math.min(.18f,(float)distance*.22f);
            gem(brush,seal,len,0,len,half*.82f,paint.bank(),paint.body(),alpha);
            glint(brush,seal,len,0,Math.min(len,half),alpha,paint);
        }
        // A single load-bearing stroke joins the knots. Its width survives both the side and top view.
        if (cord > 0) {
            Vec3 eye = frame.camera().getPosition().subtract(origin).subtract(0, cord, 0);
            Vec3 width = across(dir, eye);
            var band = new Matrix4f(base).translate(0, cord, 0);
            int lit = VisualMath.mixRgb(paint.body(), paint.silk(), .66f);
            PathRibbon.emit(brush, band, 1, 1, 0, u -> stroke(line.scale(u), width.scale(Math.min(.022, half*.15)),
                    paint.body(), lit, .93f*alpha));
        }
        double pulse = .5 + .5*Math.cos(age*.18);
        float along = (float)(distance*(.16+.68*pulse));
        float level = cord > 0 ? cord : InkFields.groundLift(frame,origin.add(dir.scale(along)))+.112f;
        var center = new Matrix4f(axis).translate(along,level,0);
        if (cord == 0) center.rotateX(-1.5708f);
        gem(brush,center,0,0,Math.min(.24f,(float)distance*.14f),half*.37f,paint.body(),paint.silk(),alpha);
        glint(brush,center,0,0,Math.min(.14f,(float)distance*.13f),alpha,paint);
        if (distance <= .24) return;
        var out = InkLeaf.surface(buffers);
        weave(out,frame,axis,origin,dir,(float)distance,half,cord,along,age,alpha,detail,paint);
        if (lift > .08f)
            hang(out, axis, (float)distance, lift, half, age, alpha, detail, paint);
    }

    /** Follow the clipped centreline. Lift each knot where the shuttle passes, never add another endpoint. */
    private static void weave(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, VisualPipelineFrame frame, Matrix4f axis, Vec3 origin, Vec3 dir, float length,
                              float half, float cord, float along, float age, float alpha, float detail, Paint ink) {
        float gap = Math.min(cord > 0 ? half*.41f : .24f,length*.18f);
        int knots = Math.max(1,Math.min(14,Math.round((length-2*gap)/.72f)));
        float span = (length-2*gap)/knots;
        Vec3 across = dir.cross(new Vec3(0,1,0));
        for (int i=0;i<knots;i++) {
            float from = gap + i*span;
            float show = FxEnvelope.smooth(.48f + age*1.11f - .79f*i/knots);
            if (show <= 0) break;
            InkLeaf.BRAID.mesh(out,axis,detail > .5f ? 4 : 2,2,(u,v) -> {
                float x = from + span*u;
                float z = half*(v*2-1)*.92f*show;
                float flash = Math.max(0,1-Math.abs(along-x)/.79f);
                int color = VisualMath.mixRgb(ink.body(),ink.light(),.30f+.53f*flash+.15f*v);
                float opacity = alpha*show*(.92f+.08f*flash);
                if (cord > 0) {
                    double roll = .45*Math.sin(x*3.67-age*.27) + .72;
                    double crest = half*(.06+.24*flash)*4*v*(1-v);
                    var p = new Vec3(x,cord + z*Math.sin(roll) + crest*Math.cos(roll),
                            z*Math.cos(roll) - crest*Math.sin(roll));
                    return new PathRibbon.Edge(p,color,opacity);
                }
                float floor = InkFields.groundLift(frame,origin.add(dir.scale(x)).add(across.scale(z)));
                float peak = (.042f+.073f*flash)*4*v*(1-v)*show;
                return new PathRibbon.Edge(new Vec3(x,floor+.008f+peak,z),color,opacity);
            });
        }
    }

    /** The dark valance is also the attachment line for the folded panels. */
    private static void curtain(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f axis, float width, float height, float half,
                                float age, float alpha, float detail, Paint ink) {
        float reach = width * .5f;
        var top = new Matrix4f(axis).translate(reach,height,0).scale(reach,height,1);
        float drop = .105f + .018f * (float)Math.sin(.17f * age);
        float fade = alpha * FxEnvelope.smooth((height - .08f) * 2);
        for (int sign = -1; sign <= 1; sign += 2) {
            var side = new Matrix4f(top).scale(sign,1,1);
            curve(out,side,detail > .5f ? 13 : 6,ink.bank(),ink.silk(),fade,.049,
                    0,-.031, .29,-drop, .73,-.051, .99,-.011);
            if (detail <= .5f) continue;
            var edge = new Matrix4f(side).translate(.973f,-.024f,0).rotateY(1.5708f).scale(half/reach,1,1);
            gem(out,edge,0,-.28f,.77f,.29f,ink.bank(),ink.silk(),fade);
        }
        glint(out,top,0,-.081f,.108f,fade,ink);
    }

    /** Each gusset folds inside the paid thickness. Weight stays at the sides, leaving the sight line open. */
    private static void hang(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out, Matrix4f axis, float width, float height, float half,
                             float age, float alpha, float detail, Paint ink) {
        float reach = width * .5f;
        float open = FxEnvelope.smooth((height - .08f)*1.8f);
        boolean fine = detail > .5f;
        var top = new Matrix4f(axis).translate(reach,height,0).scale(reach,height,half);
        int slices = fine ? 6 : 3;
        int rows = fine ? 4 : 2;
        for (int side = -1; side <= 1; side += 2) {
            var face = new Matrix4f(top).scale(side,1,1);
            for (int i = 0; i < (fine ? 3 : 2); i++) {
                float phase = age*.17f + side*.6f - i*1.12f;
                float hem = .84f - .246f*i + .042f*(float)Math.sin(phase);
                float drop = hem * FxEnvelope.smooth((age + .7f - .62f*i)/4f) * (.26f+.74f*alpha);
                if (drop < .01f) continue;
                var panel = new Matrix4f(face).translate(.785f-i*.268f,-.025f-i*.015f,0)
                        .scale(.405f-i*.054f,drop,1);
                int edge = i == 1 ? ink.light() : ink.silk();
                InkLeaf.DRAPE.mesh(out,panel,slices,rows,(u,v) -> fold(u,v,phase,ink,edge,alpha*open));
            }
        }
        float size = FxEnvelope.smooth((age-1)*.49f)*alpha;
        var clasp = new Matrix4f(top).translate(0,-.079f-.178f*size,.56f);
        InkLeaf.LUNE.stamp(out,clasp,.396f,.428f*size,ink.silk(),ink.light(),size);
    }

    private static PathRibbon.Edge fold(float u, float v, float phase, Paint ink, int edge, float fade) {
        double wave = phase - 4*v;
        double crease = Math.sin(u*8.64 + .53*Math.sin(wave));
        double x = (u - .5)*(1-.46*v) + v*(.109*Math.sin(wave) + .11);
        double z = .48*crease + .39*v*Math.sin(wave);
        float flash = (float)Math.pow(.5+.5*Math.cos(6*v-phase),4);
        int hue = VisualMath.mixRgb(ink.body(),edge,
                .19f+.41f*flash+.20f*(float)(1+crease));
        return new PathRibbon.Edge(new Vec3(x,-v,z),hue,fade*(.71f+.23f*flash));
    }
}
