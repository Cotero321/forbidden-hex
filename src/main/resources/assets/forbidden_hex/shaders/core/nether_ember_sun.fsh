#version 150

uniform vec4 ColorModulator;
uniform float VisualTime;
uniform float forbidden_hex_CelestialMode;

in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// GLSL leaves pow(x, y) undefined for x < 0; square explicitly.
float forbidden_hex_sq(float x) {
    return x * x;
}

// 64x64 pixel-snapped celestial canvas to stay crisp and Minecraft-coherent.
const float forbidden_hex_TEXELS = 64.0;
const float forbidden_hex_SUN_BODY = 0.42;
const float forbidden_hex_MOON_BODY = 0.36;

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

float forbidden_hex_crack(vec2 p, float time) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    float nearest = 8.0;
    float second = 8.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 offset = vec2(float(x), float(y));
            vec2 point = forbidden_hex_cellPoint(cell + offset);
            point = 0.5 + 0.36 * sin(time + 6.2831853 * point);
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

// Mode 0: Shattered-Ring Cinder Sun — glowing ringed dying star with drifting volcanic plates and fiery limb.
vec4 forbidden_hex_drawRingedSun(vec2 p, vec3 tint, float time) {
    float r = length(p);
    if (r >= 1.0) discard;

    // Tilted planetary debris ring passing behind and in front of the solar disc.
    float cosA = 0.9427;
    float sinA = -0.3335;
    vec2 rp = vec2(p.x * cosA - p.y * sinA, p.x * sinA + p.y * cosA);
    float ringR = length(vec2(rp.x, rp.y * 3.35));
    bool inRing = ringR >= 0.52 && ringR <= 0.95;
    bool ringFront = rp.y > 0.0;

    float ringAlpha = 0.0;
    vec3 ringColor = vec3(0.0);
    if (inRing) {
        float angle = atan(rp.y * 3.35, rp.x);
        float grain = forbidden_hex_noise(vec2(angle * 4.5 + time * 0.04, ringR * 15.0));
        float radialBand = max(0.0, 1.0 - forbidden_hex_sq((ringR - 0.735) / 0.215));
        float clumps = smoothstep(0.28, 0.58, grain) * radialBand;
        ringAlpha = clamp(clumps * 0.88, 0.0, 1.0);
        vec3 darkDust = tint * vec3(0.32, 0.20, 0.19);
        vec3 hotShard = mix(tint * 1.15, vec3(1.0, 0.90, 0.65), 0.45 * grain);
        ringColor = mix(darkDust, hotShard, grain);
    }

    // 1) Stepped pixel corona with subtle four-way solar diffraction rays.
    vec3 color = vec3(0.0);
    float alpha = 0.0;
    float outer = clamp((r - forbidden_hex_SUN_BODY) / (1.0 - forbidden_hex_SUN_BODY), 0.0, 1.0);
    float steps = floor((1.0 - outer) * 6.0) / 6.0;
    float ray = max(0.0, 1.0 - min(abs(p.x), abs(p.y)) * 7.0) * max(0.0, 1.0 - r);
    color = mix(tint, vec3(1.0, 0.88, 0.66), steps * 0.45);
    alpha = clamp(pow(steps, 2.1) * 0.44 + ray * 0.20, 0.0, 1.0);

    // 2) Back arc of debris ring behind the sun body.
    if (inRing && !ringFront && ringAlpha > 0.04) {
        color = mix(color, ringColor, ringAlpha);
        alpha = max(alpha, ringAlpha);
    }

    // 3) Sun disc: fiery incandescent corona-rim + slow tectonic volcanic crust & bright magma rifts.
    if (r < forbidden_hex_SUN_BODY) {
        float radial = r / forbidden_hex_SUN_BODY;
        float depth = sqrt(max(1.0 - radial * radial, 0.0));
        vec2 surface = p / forbidden_hex_SUN_BODY / (0.58 + 0.42 * depth);
        float spin = time * 0.004;
        mat2 turn = mat2(cos(spin), -sin(spin), sin(spin), cos(spin));
        surface = turn * surface;

        float wideCrack = forbidden_hex_crack(surface * 2.8, time * 0.045);
        float fineCrack = forbidden_hex_crack(surface * 6.4 + vec2(3.7, 1.4), time * 0.07);
        float crack = max(1.0 - step(0.085, wideCrack), (1.0 - step(0.05, fineCrack)) * 0.55);

        float heat = forbidden_hex_noise(surface * 1.8 + vec2(time * 0.01, -time * 0.008));
        heat = 0.45 + 0.55 * smoothstep(0.22, 0.78, heat);
        float limb = smoothstep(0.65, 0.98, radial);

        vec3 crust = tint * vec3(0.24, 0.13, 0.13) * (0.72 + 0.28 * depth);
        vec3 magma = mix(tint * 1.10, vec3(1.0, 0.94, 0.72), 0.45 + 0.35 * heat);
        color = mix(crust, magma, clamp(crack * 0.90 + limb * 0.82, 0.0, 1.0));
        if (radial > 0.84) {
            color = mix(color, vec3(1.0, 0.96, 0.80), smoothstep(0.84, 0.98, radial) * 0.90);
        }
        alpha = 1.0;
    }

    // 4) Front arc of debris ring silhouetted across the bright sun disc.
    if (inRing && ringFront && ringAlpha > 0.04) {
        vec3 silhouette = mix(vec3(0.12, 0.07, 0.09), ringColor, r < forbidden_hex_SUN_BODY ? 0.32 : 0.95);
        color = mix(color, silhouette, ringAlpha);
        alpha = max(alpha, ringAlpha);
    }

    return vec4(color, alpha);
}

// Mode 1: Fractured Pale Soul Moon — shattered moon disc with drifting lunar shards and cool halo.
vec4 forbidden_hex_drawFracturedMoon(vec2 p, vec3 tint, float time) {
    float r = length(p);
    if (r >= 0.96) discard;

    // Soft stepped silver-aqua moonlight halo.
    float outer = clamp((r - forbidden_hex_MOON_BODY) / (0.96 - forbidden_hex_MOON_BODY), 0.0, 1.0);
    float steps = floor((1.0 - outer) * 5.0) / 5.0;
    vec3 color = tint;
    float alpha = pow(steps, 2.2) * 0.38;

    // Main lunar body sliced diagonally at the upper-right, with three floating fractured shards.
    float split = p.x * 0.72 - p.y * 0.68;
    bool inMain = (r < forbidden_hex_MOON_BODY) && (split < 0.17);
    float drift = 0.012 * sin(time * 0.18);
    bool inFrag1 = length(vec2((p.x - 0.31 - drift) * 1.15, (p.y + 0.23 + drift) * 1.45)) < 0.105;
    bool inFrag2 = length(vec2((p.x - 0.49 - drift * 1.4) * 1.35, (p.y + 0.36 + drift) * 1.35)) < 0.056;
    bool inFrag3 = length(vec2((p.x - 0.36) * 1.50, (p.y + 0.45 + drift * 1.2) * 1.25)) < 0.044;

    if (inMain || inFrag1 || inFrag2 || inFrag3) {
        float mare = forbidden_hex_noise(p * 7.2 + vec2(3.1, -1.9));
        float shade = 0.72 + 0.28 * smoothstep(-0.34, 0.26, -p.x * 0.7 - p.y * 0.5);
        float crater = mare < 0.36 ? 0.82 : (mare > 0.72 ? 1.08 : 0.96);
        color = tint * shade * crater;
        // Luminous fracture seam where the moon was sundered.
        if (inMain && abs(split - 0.17) < 0.046) {
            color = mix(color, vec3(0.90, 1.0, 0.99), 0.78);
        } else if (inFrag1 || inFrag2 || inFrag3) {
            color = mix(color, vec3(0.92, 1.0, 0.99), 0.35);
        }
        alpha = 1.0;
    }

    return vec4(color, alpha);
}

void main() {
    vec2 p = (floor(texCoord0 * forbidden_hex_TEXELS) + 0.5) / forbidden_hex_TEXELS * 2.0 - 1.0;
    vec3 tint = vertexColor.rgb * ColorModulator.rgb;
    vec4 res = forbidden_hex_CelestialMode > 0.5
            ? forbidden_hex_drawFracturedMoon(p, tint, VisualTime)
            : forbidden_hex_drawRingedSun(p, tint, VisualTime);
    fragColor = vec4(res.rgb, res.a * vertexColor.a * ColorModulator.a);
}
