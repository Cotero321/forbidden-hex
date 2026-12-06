#version 150

// II15 净域术与 I06 浮光术共用耀墨加色程序，顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_PurgeMode）：
//   0 扫环：水平方片，几何半宽 = 当前扫过半径；0.9 处亮环 + 外缘拖光 + 24 道细芒刻。
//   1 净面：水平方片，几何半宽 = 法术半径；内亮外淡的填充 + 缓转的 8 重光纹，淡出写在顶点 alpha。
//   2 金尘：面向相机方片；暖白核 + 金色光晕 + 4 道细芒。
//   3 浮光：暖白光核、金晕与旋转的椭圆弧。按投影后的像素宽度淡出细弧。
//   4 墨色实体光核；5 恶咒的紫晕、金身、暖白核；6 悬浮供物外围的空心弧。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_PurgeMode;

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

float forbidden_hex_stroke(float d, float w, float aa) {
    return 1.0 - smoothstep(w, w + aa, d);
}

float forbidden_hex_orbit(vec2 p, float angle, float radius, float aspect, float width, float px) {
    vec2 axis = vec2(cos(angle), sin(angle));
    vec2 orbit = vec2(dot(p, axis), dot(p, vec2(-axis.y, axis.x)) * aspect);
    return smoothstep(-0.28, 0.3, orbit.x)
            * forbidden_hex_stroke(abs(length(orbit) - radius), width, px)
            * (1.0 - smoothstep(0.05, 0.16, px));
}

void main() {
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 ink = tint.rgb;
    vec3 hot = vec3(1.0, 0.97, 0.86);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_PurgeMode + 0.5);
    vec2 p = uv * 2.0 - 1.0;
    float r = length(p);
    float ang = atan(p.y, p.x);
    vec3 rgb = ink;
    float alpha;

    if (mode == 0) {
        float d = abs(r - 0.9) / 0.035;
        float ring = exp(-d * d);
        // 内侧拖光：扫过之处留一道渐弱余辉。
        float trail = smoothstep(0.45, 0.9, r) * (1.0 - smoothstep(0.9, 0.93, r)) * 0.35;
        // 24 为整数：fract 在 ±π 处连续。
        float k = fract(ang / forbidden_hex_TAU * 24.0 + t * 0.05);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 24.0;
        float ticks = forbidden_hex_stroke(abs(k - 0.5), 0.06, aw)
                * smoothstep(0.72, 0.8, r) * (1.0 - smoothstep(0.86, 0.9, r));
        float sparkle = smoothstep(0.7, 0.95, forbidden_hex_noise(p * 18.0 + vec2(t * 1.5, 0.0))) * ring;
        rgb = mix(ink, hot, clamp(ring * 0.7 + sparkle, 0.0, 1.0));
        alpha = tint.a * clamp(ring + trail + ticks * 0.5 + sparkle * 0.5, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else if (mode == 1) {
        // 8 为整数：光纹在 ±π 处连续。
        float rays = 0.5 + 0.5 * cos(ang * 8.0 + t * 0.3 + r * 3.0);
        float fill = (0.35 + 0.25 * rays) * (1.0 - smoothstep(0.55, 0.98, r));
        float center = exp(-r * r * 6.0) * 0.35;
        float rim = forbidden_hex_stroke(abs(r - 0.94), 0.012, px) * 0.5;
        rgb = mix(ink, hot, clamp(center + rays * 0.15, 0.0, 1.0));
        alpha = tint.a * clamp(fill * 0.5 + center + rim, 0.0, 1.0) * (1.0 - smoothstep(0.97, 1.0, r)) * GlowStrength;
    } else if (mode == 3) {
        float core = 1.0 - smoothstep(0.045, 0.16, r);
        float halo = 0.33 * exp(-10.0 * dot(p, p));
        float arc = forbidden_hex_orbit(p, 0.65 * t, 0.53, 1.45, 0.035, px);
        rgb = mix(ink, hot, core);
        alpha = tint.a * clamp(core + halo + 0.35 * arc, 0.0, 1.0) * GlowStrength;
    } else if (mode == 4 || mode == 5) {
        float body = 1.0 - smoothstep(0.20, 0.52, r);
        float core = 1.0 - smoothstep(0.06, 0.22, r);
        float halo = 0.32 * exp(-4.0 * r * r) * (1.0 - smoothstep(0.78, 1.0, r));
        // The hex orb already has two world-space bands; leave that silhouette to its renderer.
        float arc = mode == 4 ? forbidden_hex_orbit(p, 0.65 * t, 0.64, 1.3, 0.033, px) : 0.0;
        vec3 bodyColor = mode == 5 ? vec3(0.867, 0.718, 0.416) : ink;
        vec3 coreColor = mode == 5 ? vec3(1.0, 0.945, 0.780) : mix(ink, hot, 0.55);
        rgb = mix(mix(ink, bodyColor, body), coreColor, core);
        alpha = tint.a * clamp(body + halo + 0.40 * arc, 0.0, 1.0) * GlowStrength;
    } else if (mode == 6) {
        alpha = tint.a * forbidden_hex_orbit(p, 0.22 * t, 0.82, 1.18, 0.018, px) * GlowStrength;
    } else {
        float core = exp(-r * r * 26.0);
        float halo = exp(-r * r * 6.0) * 0.4;
        float rays = (exp(-abs(p.x) * 45.0) * exp(-abs(p.y) * 4.5) + exp(-abs(p.y) * 45.0) * exp(-abs(p.x) * 4.5)) * 0.55;
        rgb = mix(ink, hot, core);
        alpha = tint.a * clamp(core + halo + rays, 0.0, 1.0) * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
