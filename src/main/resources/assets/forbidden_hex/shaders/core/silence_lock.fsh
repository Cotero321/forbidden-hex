#version 150

// II10 缄咒术：序墨缄口锁环。顶点复用 umbralib:energy。序 0xB9C6D8 为亮墨，两个模式全部加色。
// 模式（材质 forbidden_hex_SilenceMode）：
//   0 锁环：水平方片，几何半宽 = 环半径 / 0.8；0.8 处主环，4 枚锁扣（方形锁板 + 锁孔）位于 0°/90°/180°/270°，
//     锁扣之间一圈缓转的细刻纹；锁扣收紧由调用方缩放几何完成。
//   1 缄印：面向相机方片；外圆 + 横贯的缄口线 + 5 道缝线，外缘 8 道短芒。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_SilenceMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;

float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

float forbidden_hex_box(vec2 q, vec2 b) {
    vec2 d = abs(q) - b;
    return length(max(d, vec2(0.0))) + min(max(d.x, d.y), 0.0);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.96, 0.98, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_SilenceMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float ring = forbidden_hex_stroke(abs(r - 0.8), 0.016, px);
        float d = (r - 0.8) / 0.06;
        float halo = exp(-d * d) * 0.35;
        // 最近的锁扣：4 为整数，按象限折叠。
        float sector = floor(ang / (forbidden_hex_TAU / 4.0) + 0.5);
        float base = sector * forbidden_hex_TAU / 4.0;
        vec2 dir = vec2(cos(base), sin(base));
        vec2 tangent = vec2(-dir.y, dir.x);
        vec2 q = vec2(dot(p, tangent), dot(p, dir) - 0.8);
        float plateDist = forbidden_hex_box(q, vec2(0.085, 0.07));
        float plate = forbidden_hex_stroke(abs(plateDist), 0.012, px);
        float plateFill = (1.0 - smoothstep(-0.01, 0.0, plateDist)) * 0.25;
        float hole = forbidden_hex_stroke(length(q - vec2(0.0, 0.012)), 0.02, px)
                + forbidden_hex_stroke(forbidden_hex_box(q - vec2(0.0, -0.025), vec2(0.007, 0.025)), 0.0, px);
        float lock = clamp(plate + plateFill, 0.0, 1.0) * (1.0 - clamp(hole, 0.0, 1.0) * 0.85);
        // 32 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 32.0 + t * 0.04);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 32.0;
        float runes = forbidden_hex_stroke(abs(k - 0.5), 0.08, aw)
                * smoothstep(0.62, 0.64, r) * (1.0 - smoothstep(0.69, 0.71, r)) * 0.5;
        rgb = mix(ink, hot, clamp(ring * 0.5 + lock * 0.6, 0.0, 1.0));
        alpha = tint.a * clamp(ring + halo + lock + runes, 0.0, 1.0) * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else {
        float circle = forbidden_hex_stroke(abs(r - 0.62), 0.03, px);
        float bar = forbidden_hex_stroke(abs(p.y), 0.028, px) * (1.0 - smoothstep(0.5, 0.54, abs(p.x)));
        // 5 道缝线：x = -0.4, -0.2, 0, 0.2, 0.4。
        float sx = abs(fract(p.x / 0.2 + 0.5) - 0.5) * 0.2;
        float stitch = forbidden_hex_stroke(sx, 0.014, px) * (1.0 - smoothstep(0.14, 0.17, abs(p.y)))
                * (1.0 - smoothstep(0.44, 0.47, abs(p.x)));
        float k = fract(ang / forbidden_hex_TAU * 8.0 + t * 0.03);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 8.0;
        float rays = forbidden_hex_stroke(abs(k - 0.5), 0.05, aw)
                * smoothstep(0.7, 0.72, r) * (1.0 - smoothstep(0.84, 0.88, r)) * 0.55;
        float glow = exp(-r * r * 3.0) * 0.18;
        float mark = clamp(circle + bar + stitch, 0.0, 1.0);
        rgb = mix(ink, hot, clamp(mark * 0.7, 0.0, 1.0));
        alpha = tint.a * clamp(mark + rays + glow, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
