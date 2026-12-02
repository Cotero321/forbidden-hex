#version 150

// II06 冰霜陷阱：渊墨霜阵与冰刺。顶点复用 umbralib:energy。
// 渊墨 0x1B2740 为暗墨：主体走 SHADER_ALPHA（非加色）写深色冰体，高光与脉冲才加色。
// 模式（材质 forbidden_hex_FrostMode）：
//   0 霜地（SHADER_ALPHA）：水平方片，UV 0..1；六重对称霜花 + 半径 0.9 处主环。
//   1 冰刺（SHADER_ALPHA）：竖片，U 横向 0..1，V 自根 0 到尖 1；两面明暗的棱柱尖刺。
//   2 触发环（加色）：水平方片；0.85 处冰白环 + 12 道放射冰纹。
//   3 冰雾/冰光（加色）：面向相机方片；冷白柔光 + 4 道细芒。
//   4 暗脉冲（SHADER_ALPHA）：水平方片；0.85 处深色环带，内缘带霜边。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_FrostMode;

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

// 细线：距离 d 小于半宽 w 时为 1，抗锯齿宽 aa。
float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    // 导数对连续坐标求，且在任何分支与丢弃之前。
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 frost = vec3(0.72, 0.86, 1.0);
    vec3 hot = vec3(0.90, 0.97, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_FrostMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        // 六重折叠：6 为整数，atan 在 ±π 的跳变正好是 6 段，折叠后连续。
        float seg = forbidden_hex_TAU / 6.0;
        float a = mod(ang + seg * 0.5, seg) - seg * 0.5;
        vec2 q = vec2(cos(a), sin(a)) * r;
        float spoke = forbidden_hex_stroke(abs(q.y), 0.010 * (1.0 - r) + 0.004, px)
                * smoothstep(0.05, 0.15, r) * (1.0 - smoothstep(0.78, 0.88, r));
        // 侧枝：沿主枝每 1/7 一组，与主枝成 60°。
        float lane = fract(q.x * 7.0 - abs(q.y) * 7.0 * 1.732);
        float branch = forbidden_hex_stroke(abs(lane - 0.5) / 7.0, 0.006, px)
                * (1.0 - smoothstep(0.03, max(0.16 * (1.0 - r), 0.04), abs(q.y)))
                * smoothstep(0.15, 0.3, r) * (1.0 - smoothstep(0.75, 0.86, r));
        float crystal = clamp(spoke + branch * 0.8, 0.0, 1.0);
        float rim = forbidden_hex_stroke(abs(r - 0.9), 0.022, px);
        float inner = forbidden_hex_stroke(abs(r - 0.82), 0.006, px) * 0.6;
        float haze = (0.55 + 0.45 * forbidden_hex_noise(p * 5.0 + vec2(0.0, t * 0.2)))
                * (1.0 - smoothstep(0.8, 0.92, r));
        rgb = mix(ink, frost, clamp(crystal * 0.65 + rim * 0.75 + inner * 0.5, 0.0, 1.0));
        alpha = tint.a * clamp(haze * 0.22 + crystal * 0.55 + rim * 0.85 + inner, 0.0, 1.0);
    } else if (mode == 1) {
        float v = clamp(uv.y, 0.0, 1.0);
        float s = 1.0 - v;
        float halfWidth = 0.5 * s * (0.8 + 0.2 * s);
        float d = abs(uv.x - 0.5);
        float body = 1.0 - smoothstep(halfWidth - px, halfWidth + px, d);
        // 棱面：中线一侧亮、一侧暗；边缘一道冰白高光，尖端更亮。
        float lit = smoothstep(0.5 - px, 0.5 + px, uv.x);
        float ridge = forbidden_hex_stroke(abs(uv.x - 0.5), 0.02, px) * 0.5;
        float edge = smoothstep(halfWidth - max(0.08, 2.0 * px), halfWidth - 0.5 * px, d) * body;
        float tipGlow = smoothstep(0.55, 1.0, v);
        vec3 face = mix(ink * 0.85, mix(ink, frost, 0.45), lit);
        rgb = mix(face, frost, clamp(edge * 0.8 + ridge + tipGlow * 0.5, 0.0, 1.0));
        alpha = tint.a * body * (0.88 + 0.12 * edge);
    } else if (mode == 2) {
        float ring = exp(-pow(abs(r - 0.85) / 0.05, 2.0));
        // 12 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 12.0);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 12.0;
        float cracks = forbidden_hex_stroke(abs(k - 0.5), 0.03, aw)
                * smoothstep(0.35, 0.6, r) * (1.0 - smoothstep(0.82, 0.9, r));
        float sheen = exp(-r * r * 3.0) * 0.25;
        rgb = mix(frost, hot, ring);
        alpha = tint.a * clamp(ring + cracks * 0.6 + sheen, 0.0, 1.0)
                * (1.0 - smoothstep(0.95, 1.0, r)) * GlowStrength;
    } else if (mode == 3) {
        float core = exp(-r * r * 22.0);
        float halo = exp(-r * r * 5.0) * 0.45;
        float rays = (exp(-abs(p.x) * 40.0) * exp(-abs(p.y) * 4.0) + exp(-abs(p.y) * 40.0) * exp(-abs(p.x) * 4.0)) * 0.6;
        float mist = (0.6 + 0.4 * forbidden_hex_noise(p * 4.0 + vec2(t * 0.6, -t * 0.4))) * halo;
        rgb = mix(frost, hot, core);
        alpha = tint.a * clamp(core + mist + rays, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    } else {
        float band = exp(-pow(abs(r - 0.85) / 0.07, 2.0));
        float fringe = forbidden_hex_noise(p * 6.0 + vec2(t, -t * 0.7)) * smoothstep(0.66, 0.8, r) * (1.0 - smoothstep(0.8, 0.86, r));
        rgb = mix(ink * 0.55, frost, fringe * 0.5);
        alpha = tint.a * clamp(band * 0.75 + fringe * 0.35, 0.0, 1.0) * (1.0 - smoothstep(0.95, 1.0, r));
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}