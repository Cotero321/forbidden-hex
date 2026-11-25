package com.example.akaishi.forbidden.magic.visual;

import net.minecraft.world.phys.Vec3;

/** Ray from the ward's .52-height anchor to its host's box, plus a small outward bias.
 * This estimates a presentation surface; it is not a gameplay collision or a new hit result.
 */
public final class WardVisualMath {
    private WardVisualMath() {}
    public static Vec3 surfaceOffset(Vec3 normal,double width,double height) {
        if(normal.lengthSqr()<.5)return Vec3.ZERO;
        if(!Double.isFinite(width)||!Double.isFinite(height)||width<=0||height<=0) return Vec3.ZERO;
        double d=Double.POSITIVE_INFINITY;
        if(Math.abs(normal.x)>1e-8)d=Math.min(d,width*.5/Math.abs(normal.x));
        if(Math.abs(normal.z)>1e-8)d=Math.min(d,width*.5/Math.abs(normal.z));
        if(Math.abs(normal.y)>1e-8)d=Math.min(d,height*(normal.y>0?.48:.52)/Math.abs(normal.y));
        return Double.isFinite(d)?normal.scale(d+.035):Vec3.ZERO;
    }
}
