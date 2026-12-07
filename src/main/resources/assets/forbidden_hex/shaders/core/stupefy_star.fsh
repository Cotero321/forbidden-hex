#version 150

// II03 昏昏倒地：星墨催眠。顶点复用 umbralib:energy。全部加色。
// 模式（材质 forbidden_hex_StarMode）：
//   0 星尘细束：面向相机条带，U = 沿线米数，V = 横向 0..1；细亮芯 + 柔辉 + 沿线流动的星尘颗粒。
//   1 五尖星：面向相机方片，UV 0..1；五尖星形 + 柔光晕 + 十字闪。
//   2 命中星爆：面向相机方片；中心闪 + 5 道星芒 + 外环 0.85 + 散落星点。
//   3 眠环：头顶水平方片；细环 0.8 + 环上缓慢流动的星点 + 内侧淡雾。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_StarMode;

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

float forbidden_hex_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = forbidden_hex_hash(i);
    float b = forbidden_hex_hash(i + vec2(1.0, 0.0));
    float c = forbidden_hex_hash(i + vec2(0.0, 1.0));
    float d = forbidden_hex_hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// 五尖星距离场近似：按角度在内外半径间插值。
float forbidden_hex_star(vec2 p, float outer, float inner, float px) {
    float r = length(p);
    float ang = atan(p.y, p.x) + forbidden_hex_TAU / 4.0;
    float k = abs(fract(ang / forbidden_hex_TAU * 5.0) - 0.5) * 2.0;
    float edge = mix(outer, inner, k);
    return 1.0 - smoothstep(edge - px, edge + px, r);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    // 导数对连续坐标求，且在任何分支与丢弃之前。
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 base = tint.rgb;
    vec3 pale = vec3(0.93, 0.92, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_StarMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float across = clamp(abs(uv.y - 0.5) * 2.0, 0.0, 1.0);
        float aw = 4.0 * footprint.y;
        float core = 1.0 - smoothstep(0.18, 0.18 + aw, across);
        float glow = exp(-across * across * 5.0) * 0.45;
        vec2 cell = vec2(uv.x * 5.0 - t * 6.0, uv.y * 3.0);
        float dust = smoothstep(0.86, 0.97, forbidden_hex_noise(cell * 2.0))
                * (0.6 + 0.4 * sin(t * 9.0 + uv.x * 7.0));
        rgb = mix(base, pale, clamp(core * 0.7 + dust * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(core + glow + dust * 0.7, 0.0, 1.0)
                * (1.0 - smoothstep(0.9, 1.0, across)) * GlowStrength;
    } else if (mode == 1) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float body = forbidden_hex_star(p, 0.62, 0.27, px);
        float halo = exp(-r * r * 4.0) * 0.35;
        float glint = (exp(-abs(p.x) * 30.0) + exp(-abs(p.y) * 30.0)) * exp(-r * 3.0) * 0.35;
        rgb = mix(base, pale, clamp(body * 0.55 + glint, 0.0, 1.0));
        alpha = tint.a * clamp(body + halo + glint, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    } else if (mode == 2) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float ang = atan(p.y, p.x) + forbidden_hex_TAU / 4.0;
        float flash = exp(-r * r * 12.0);
        float rays = pow(abs(cos(ang * 2.5)), 24.0) * exp(-r * 2.2);
        float ring = 1.0 - smoothstep(0.03, 0.03 + px, abs(r - 0.85));
        float specks = smoothstep(0.88, 0.97, forbidden_hex_noise(dir * 6.0 + vec2(r * 10.0, t * 2.0)))
                * smoothstep(0.25, 0.5, r) * (1.0 - smoothstep(0.8, 0.95, r));
        rgb = mix(base, pale, clamp(flash + rays * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(flash + rays * 0.8 + ring * 0.6 + specks * 0.7, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float ang = atan(p.y, p.x);
        float ring = 1.0 - smoothstep(0.02, 0.02 + px, abs(r - 0.8));
        // 环上 9 颗星点：9 为整数，fract 后在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 9.0 - t * 0.15);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 9.0;
        float dots = (1.0 - smoothstep(0.08, 0.08 + aw, abs(k - 0.5))) * exp(-((r - 0.8) / 0.06) * ((r - 0.8) / 0.06));
        float mist = smoothstep(0.3, 0.75, r) * (1.0 - smoothstep(0.75, 0.9, r))
                * (0.4 + 0.6 * forbidden_hex_noise(p * 3.0 + vec2(t * 0.4, 0.0))) * 0.22;
        rgb = mix(base, pale, clamp(dots * 0.6, 0.0, 1.0));
        alpha = tint.a * clamp(ring * 0.55 + dots + mist, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}