#version 150

// II13 除你武器：序墨缴械。顶点复用 umbralib:energy。序 0xB9C6D8 为亮墨，三个模式全部加色。
// 模式（材质 forbidden_hex_DisarmMode）：
//   0 断刃 X：面向相机方片；两道对角刃光，中段断开留缝，断口两侧碎光。
//   1 爆环：面向相机方片；0.75 处冲击环 + 内侧闪光 + 12 道放射碎芒。
//   2 缴械印：面向相机方片；外圆 + 一柄竖剑剪影，被一道斜杠贯穿（禁持记号），外缘缓转 6 齿。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_DisarmMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;

float forbidden_hex_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

float forbidden_hex_box(vec2 q, vec2 b) {
    vec2 d = abs(q) - b;
    return length(max(d, vec2(0.0))) + min(max(d.x, d.y), 0.0);
}

// 一道对角刃光：沿 axis 方向，长 0.8，中段 |along| < gap 断开；刃身两端收尖。
float forbidden_hex_blade(vec2 p, vec2 axis, float gap, float aa) {
    float along = dot(p, axis);
    float across = abs(dot(p, vec2(-axis.y, axis.x)));
    float len = abs(along);
    float width = 0.05 * (1.0 - smoothstep(0.55, 0.8, len));
    float body = forbidden_hex_stroke(across, width, aa) * (1.0 - smoothstep(0.78, 0.8, len));
    return body * smoothstep(gap, gap + 0.03, len);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.97, 0.99, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_DisarmMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        vec2 a1 = vec2(0.70710678, 0.70710678);
        vec2 a2 = vec2(0.70710678, -0.70710678);
        float blades = max(forbidden_hex_blade(p, a1, 0.1, px), forbidden_hex_blade(p, a2, 0.1, px));
        float core = max(forbidden_hex_blade(p * 1.6, a1, 0.16, px), forbidden_hex_blade(p * 1.6, a2, 0.16, px));
        float d = r / 0.16;
        float burst = exp(-d * d) * 0.55;
        vec2 cell = floor(p * 9.0);
        float shard = step(0.86, forbidden_hex_hash(cell + floor(t * 6.0)))
                * (1.0 - smoothstep(0.08, 0.4, r)) * smoothstep(0.04, 0.08, r);
        rgb = mix(ink, hot, clamp(core + burst, 0.0, 1.0));
        alpha = tint.a * clamp(blades + core * 0.5 + burst + shard * 0.6, 0.0, 1.0)
                * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    } else if (mode == 1) {
        float d = (r - 0.75) / 0.05;
        float ring = exp(-d * d);
        float flash = exp(-r * r * 9.0) * 0.6;
        // 12 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 12.0);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 12.0;
        float jitter = forbidden_hex_hash(vec2(floor(ang / forbidden_hex_TAU * 12.0), 3.7));
        float rays = forbidden_hex_stroke(abs(k - 0.5), 0.04, aw)
                * smoothstep(0.25, 0.35, r) * (1.0 - smoothstep(0.55 + 0.3 * jitter, 0.6 + 0.3 * jitter, r));
        rgb = mix(ink, hot, clamp(ring * 0.6 + flash, 0.0, 1.0));
        alpha = tint.a * clamp(ring + flash + rays * 0.8, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    } else {
        float circle = forbidden_hex_stroke(abs(r - 0.66), 0.03, px);
        // 竖剑：剑身、护手、剑柄。
        float bladeDist = forbidden_hex_box(p - vec2(0.0, 0.12), vec2(0.035, 0.3));
        float guardDist = forbidden_hex_box(p - vec2(0.0, -0.2), vec2(0.17, 0.028));
        float gripDist = forbidden_hex_box(p - vec2(0.0, -0.33), vec2(0.026, 0.1));
        float sword = 1.0 - smoothstep(0.0, px, min(min(bladeDist, guardDist), gripDist));
        // 斜杠：左上 → 右下，与剑相交处剑身挖空一道缝。
        float slashAcross = abs(dot(p, vec2(0.70710678, 0.70710678)));
        float slash = forbidden_hex_stroke(slashAcross, 0.035, px) * (1.0 - smoothstep(0.6, 0.64, r));
        float gap = forbidden_hex_stroke(slashAcross, 0.075, px);
        sword *= 1.0 - gap;
        // 6 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 6.0 - t * 0.05);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 6.0;
        float teeth = forbidden_hex_stroke(abs(k - 0.5), 0.1, aw)
                * smoothstep(0.72, 0.74, r) * (1.0 - smoothstep(0.82, 0.85, r)) * 0.6;
        float glow = exp(-r * r * 3.0) * 0.15;
        float mark = clamp(circle + sword * 0.85 + slash, 0.0, 1.0);
        rgb = mix(ink, hot, clamp(slash * 0.8 + circle * 0.4, 0.0, 1.0));
        alpha = tint.a * clamp(mark + teeth + glow, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
