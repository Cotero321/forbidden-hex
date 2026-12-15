package com.example.akaishi.forbidden.forge.boss.agaitolos;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalDuel;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRoyalDuelShape;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class AgaitolosRoyalTelegraph {
    private record Stroke(Vec3 from,Vec3 to) { }
    private record Outline(long start,String clip,Vec3 origin,Vec3 forward,List<Stroke> strokes) { }
    private final Map<AgaitolosEntity,Outline> cache=new WeakHashMap<>();

    boolean visible(AgaitolosEntity boss, Frustum frustum) {
        if (boss.isDeadOrDying() || boss.isInvisible()) return false;
        int impact = AgaitolosRoyalDuel.strikeTick(boss.getVisualAction());
        if (impact < 0 || boss.getVisualActionAge(0) > impact || boss.royalTelegraphFacing().horizontalDistanceSqr() < .9) return false;
        Vec3 origin = boss.royalTelegraphOrigin();
        double reach = AgaitolosRoyalDuelShape.MAX_REACH + .05;
        // The mark can be on screen while the entity itself is outside the camera frustum.
        return frustum.isVisible(new AABB(origin.x - reach, origin.y - 2.1, origin.z - reach,
                origin.x + reach, origin.y + .60, origin.z + reach));
    }

    void paint(AgaitolosEntity boss,PoseStack pose,SurfaceLayers.Layers buffers,Vec3 interpolated,String action,double age) {
        int impact = AgaitolosRoyalDuel.strikeTick(action);
        if (impact < 0 || age > impact) { cache.remove(boss); return; }
        Vec3 origin=boss.royalTelegraphOrigin(), forward=boss.royalTelegraphFacing();
        if (forward.horizontalDistanceSqr()<.9) return;
        Outline mark=cache.get(boss);
        if (mark==null || mark.start!=boss.getVisualActionStart() || !action.equals(mark.clip) || !mark.origin.equals(origin) || !mark.forward.equals(forward)) {
            var strokes=new ArrayList<Stroke>();
            boolean hook=action.equals("q_hook"), sweep=action.equals("q_sweep");
            if (hook || sweep) {
                double inner=hook?AgaitolosRoyalDuelShape.HOOK_INNER:AgaitolosRoyalDuelShape.SWEEP_INNER;
                double outer=hook?AgaitolosRoyalDuelShape.HOOK_OUTER:AgaitolosRoyalDuelShape.MAX_REACH;
                double min=hook?AgaitolosRoyalDuelShape.HOOK_MIN_ANGLE:-AgaitolosRoyalDuelShape.SWEEP_HALF_ANGLE;
                double max=hook?AgaitolosRoyalDuelShape.HOOK_MAX_ANGLE:AgaitolosRoyalDuelShape.SWEEP_HALF_ANGLE;
                for (double radius:new double[]{inner,outer}) for(int i=0;i<14;i++) {
                    Vec3 a=polar(origin,forward,radius,min+(max-min)*i/14), b=polar(origin,forward,radius,min+(max-min)*(i+1)/14);
                    project(boss,strokes,a,b);
                }
                for (double angle:new double[]{min,max}) project(boss,strokes,polar(origin,forward,inner,angle),polar(origin,forward,outer,angle));
            } else {
                double width=action.equals("q_thrust")?AgaitolosRoyalDuelShape.THRUST_HALF_WIDTH:AgaitolosRoyalDuelShape.CHOP_HALF_WIDTH;
                double radius = AgaitolosRoyalDuelShape.MAX_REACH;
                double angle = Math.toDegrees(Math.asin(width / radius));
                Vec3 side = new Vec3(forward.z, 0, -forward.x).scale(width);
                project(boss, strokes, origin.add(side), polar(origin, forward, radius, angle));
                project(boss, strokes, origin.subtract(side), polar(origin, forward, radius, -angle));
                project(boss, strokes, origin.subtract(side), origin.add(side));
                for (int i = 0; i < 6; i++) {
                    project(boss, strokes, polar(origin, forward, radius, -angle + angle * i / 3),
                            polar(origin, forward, radius, -angle + angle * (i + 1) / 3));
                }
            }
            mark=new Outline(boss.getVisualActionStart(),action,origin,forward,List.copyOf(strokes)); cache.put(boss,mark);
        }
        var ink=buffers.energy();
        // Ease just the last six ticks of a confirmed sweep or hook. No second warning between actions.
        double remaining = impact - Math.max(0, age);
        if (remaining < 6 && (action.equals("q_sweep") || action.equals("q_hook"))) {
            remaining *= remaining / 6;
        }
        float alpha = (float) (.94 - .40 * remaining / impact);
        int tint = switch (action) {
            case "q_chop" -> AgaitolosRoyalVfx.SILVER;
            case "q_hook" -> 0xca9bf3;
            case "q_thrust" -> 0xe3badd;
            default -> 0xc3a0f0;
        };
        for (Stroke stroke : mark.strokes) {
            AgaitolosRoyalVfx.boundary(pose, ink, stroke.from, stroke.to, interpolated, .024f, tint, alpha);
        }
    }

    private static Vec3 polar(Vec3 origin,Vec3 forward,double radius,double degrees) {
        double angle=Math.toRadians(degrees);
        return origin.add(forward.scale(radius*Math.cos(angle))).add(new Vec3(forward.z,0,-forward.x).scale(radius*Math.sin(angle)));
    }

    private static void project(AgaitolosEntity boss,List<Stroke> strokes,Vec3 start,Vec3 end) {
        int count=Math.max(1,(int)Math.ceil(start.distanceTo(end)/.40));
        Vec3 previous = null;
        double previousY = 0;
        for (int i=0;i<=count;i++) {
            Vec3 point=start.lerp(end,(double)i/count);
            var ray=boss.level().clip(new ClipContext(point.add(0,.55,0),point.add(0,-2.1,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,boss));
            if (ray.getType() != HitResult.Type.BLOCK || ray.getDirection() != Direction.UP) {
                previous = null;
                continue;
            }
            double collisionY = ray.getLocation().y;
            Vec3 floor = ray.getLocation().add(0, .045, 0);
            // A snow layer renders 1/8 above its collision surface, even for a single layer.
            // Keep the gap test on the original collision hits, independently of that lift.
            if (boss.level().getBlockState(BlockPos.containing(floor)).is(Blocks.SNOW)) {
                floor = floor.add(0, .125, 0);
            }
            if (previous != null && Math.abs(collisionY - previousY) < .35) {
                strokes.add(new Stroke(previous, floor));
            }
            previous = floor;
            previousY = collisionY;
        }
    }
}
