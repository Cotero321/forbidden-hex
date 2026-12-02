#version 150

uniform vec4 ColorModulator;
uniform float VisualTime;

in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// Share of the quad taken by the body. Matches NetherSkyRenderer.SUN_BODY.
const float forbidden_hex_BODY = 0.62;
// Texels across the quad. Snapping keeps the sun as blocky as the vanilla sun texture.
const float forbidden_hex_TEXELS = 64.0;

vec2 forbidden_hex_cellPoint(vec2 cell) {
    return fract(sin(vec2(dot(cell, vec2(127.1, 311.7)), dot(cell, vec2(269.5, 183.3)))) * 43758.5453);
}

float forbidden_hex_hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float forbidden_hex_noise(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = forbidden_hex_hash(cell);
    float b = forbidden_hex_hash(cell + vec2(1.0, 0.0));
    float c = forbidden_hex_hash(cell + vec2(0.0, 1.0));
    float d = forbidden_hex_hash(cell + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// Distance to the nearest boundary between crust plates; small values are cracks.
float forbidden_hex_crack(vec2 p, float time) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    float nearest = 8.0;
    float second = 8.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 offset = vec2(float(x), float(y));
            vec2 point = forbidden_hex_cellPoint(cell + offset);
            point = 0.5 + 0.38 * sin(time + 6.2831853 * point);
            float d = length(offset + point - f);
            if (d < nearest) {
                second = nearest;
                nearest = d;
            } else if (d < second) {
                second = d;
            }
        }
    }
    return second - nearest;
}

void main() {
    vec2 p = (floor(texCoord0 * forbidden_hex_TEXELS) + 0.5) / forbidden_hex_TEXELS * 2.0 - 1.0;
    float r = length(p);
    if (r >= 1.0) discard;
    float time = VisualTime;
    vec3 ember = vertexColor.rgb * ColorModulator.rgb;
    vec3 color;
    float alpha;
    if (r < forbidden_hex_BODY) {
        float radial = r / forbidden_hex_BODY;
        // Bend the plates toward the limb so the disc reads as a sphere.
        float depth = sqrt(max(1.0 - radial * radial, 0.0));
        vec2 surface = p / forbidden_hex_BODY / (0.55 + 0.45 * depth);
        float spin = time * 0.004;
        mat2 turn = mat2(cos(spin), -sin(spin), sin(spin), cos(spin));
        surface = turn * surface;
        float wide = forbidden_hex_crack(surface * 3.1, time * 0.05);
        float fine = forbidden_hex_crack(surface * 7.3 + vec2(4.1, 1.7), time * 0.08);
        float crack = max(1.0 - step(0.07, wide), (1.0 - step(0.045, fine)) * 0.55);
        // Heat moves slowly through the cracks; some stretches go dark.
        float heat = forbidden_hex_noise(surface * 1.6 + vec2(time * 0.011, -time * 0.007));
        heat = 0.25 + 0.75 * smoothstep(0.25, 0.75, heat);
        vec3 crust = ember * vec3(0.12, 0.07, 0.06) * (0.70 + 0.30 * depth);
        vec3 glow = mix(ember * 0.85, vec3(1.0, 0.62, 0.30), 0.35 * heat) * heat;
        color = mix(crust, glow, crack);
        // A thin burning rim where the crust is thinnest.
        float limb = step(0.86, radial);
        color = mix(color, ember * vec3(1.05, 0.70, 0.50), limb * 0.80);
        alpha = 1.0;
    } else {
        // Dim corona that falls off in stepped rings.
        float outer = (r - forbidden_hex_BODY) / (1.0 - forbidden_hex_BODY);
        float steps = floor((1.0 - outer) * 5.0) / 5.0;
        color = ember * vec3(0.80, 0.55, 0.45);
        alpha = pow(steps, 1.8) * 0.42;
    }
    fragColor = vec4(color, alpha * vertexColor.a * ColorModulator.a);
}
