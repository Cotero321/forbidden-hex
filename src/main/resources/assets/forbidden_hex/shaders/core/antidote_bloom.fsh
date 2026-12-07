#version 150

// I05 解毒术：蔓墨净化。顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_AntidoteMode）：
//   0 净化地环：水平方片；0.8 主环 + 8 片向外的叶形瓣（带叶脉）+ 内侧淡净光，加色。
//   1 净光点：面向相机方片；白芯淡绿圆点 + 四向细十字闪，加色（与原版中毒暗绿旋涡反差）。
//   2 排毒点：面向相机方片；暗绿浊团，边缘随噪声起伏，非加色（SHADER_ALPHA），只留一圈极弱亮边。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_AntidoteMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;
const float forbidden_hex_PI = 3.1415927;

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

float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(0.95, 1.0, 0.95);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_AntidoteMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float outer = forbidden_hex_stroke(abs(r - 0.8), 0.018, px);
        float d = (r - 0.8) / 0.08;
        float halo = exp(-d * d) * 0.35;
        // 8 片叶形瓣：径向 0.5..0.76，宽度随径向先宽后收尖。整数 8：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 8.0 + t * 0.04) - 0.5;
        float aw = px * 8.0 / max(r, 0.05) / forbidden_hex_TAU;
        float along = clamp((r - 0.5) / 0.26, 0.0, 1.0);
        float width = 0.16 * sin(forbidden_hex_PI * along) + 0.004;
        float span = smoothstep(0.48, 0.5, r) * (1.0 - smoothstep(0.76, 0.78, r));
        float leaf = forbidden_hex_stroke(abs(k), width, aw) * span;
        float vein = forbidden_hex_stroke(abs(k), 0.012, aw) * span;
        float fill = (1.0 - smoothstep(0.1, 0.78, r)) * (0.07 + 0.08 * forbidden_hex_noise(p * 5.0 + vec2(0.0, t * 0.5)));
        rgb = mix(ink, hot, clamp(outer * 0.55 + vein * 0.8 + fill, 0.0, 1.0));
        alpha = tint.a * clamp(outer + halo + leaf * 0.55 + vein * 0.5 + fill, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else if (mode == 1) {
        float core = exp(-r * r * 22.0);
        float glow = exp(-r * r * 4.5) * 0.55;
        float flare = (exp(-p.y * p.y * 900.0) + exp(-p.x * p.x * 900.0)) * (1.0 - smoothstep(0.1, 0.9, r)) * 0.4;
        rgb = mix(ink, hot, clamp(core * 1.2 + flare, 0.0, 1.0));
        alpha = tint.a * clamp(core + glow + flare, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    } else {
        // 浊团：噪声扰动的边界，内部缓慢翻滚的深浅。
        float n = forbidden_hex_noise(p * 3.5 + vec2(t * 0.6, -t * 0.4));
        float edge = 0.55 + 0.2 * (n - 0.5);
        float body = 1.0 - smoothstep(edge - 0.12, edge + max(px, 0.02), r);
        float churn = 0.75 + 0.25 * forbidden_hex_noise(p * 7.0 - vec2(t, 0.0));
        float rim = forbidden_hex_stroke(abs(r - edge), 0.02, px) * 0.25;
        rgb = ink * churn + vec3(0.18, 0.32, 0.16) * rim;
        alpha = tint.a * clamp(body * 0.85 + rim, 0.0, 1.0) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
