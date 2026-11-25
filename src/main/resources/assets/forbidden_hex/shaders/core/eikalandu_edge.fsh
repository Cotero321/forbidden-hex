#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

float forbidden_hex_filament(float phase, float width) {
    float footprint = fwidth(phase);
    float aa = clamp(footprint * 0.6, 0.004, 0.24);
    float distanceToCrest = abs(fract(phase) - 0.5);
    return (1.0 - smoothstep(max(0.0, width - aa), width + aa, distanceToCrest))
        * (1.0 - smoothstep(0.16, 0.52, footprint));
}

/* Sparse diamond motes drifting along the wake; one in five cells lights up. */
float forbidden_hex_glint(float travel, float span, float time) {
    float lane = travel * 6.0 - time * 1.6;
    float cell = floor(lane);
    float seed = fract(sin(cell * 91.713 + 7.31) * 43758.547);
    float lit = step(0.80, seed);
    float x = abs(fract(lane) - 0.5) * 5.0;
    float y = abs(span - (0.62 + 0.26 * fract(seed * 13.7))) * 7.0;
    return lit * clamp(1.0 - (x + y), 0.0, 1.0);
}

void main() {
    float travel = texCoord0.x;
    float span = texCoord0.y;
    float v = VisualTime;
    float face = smoothstep(0.0, 0.18, span) * (1.0 - smoothstep(0.70, 1.0, span));
    float striae = forbidden_hex_filament(travel * 3.2 - v * 2.0 + span * 0.33, 0.075);
    float veins = forbidden_hex_filament(span * 2.9 + 0.17 * sin(travel * 3.0 - v * 2.2), 0.044);
    float caustic = face * (0.22 * striae + 0.25 * veins + 0.48 * striae * veins);
    // The cutting side carries a continuous hot core so the pattern never breaks the edge line.
    float core = smoothstep(0.58, 0.97, span) * (1.0 - smoothstep(0.97, 1.0, span) * 0.35);
    float glint = forbidden_hex_glint(travel, span, v);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    color.a *= fog * clamp(caustic + 0.42 * core + 0.85 * glint, 0.0, 1.0);
    if (color.a < 0.003) discard;
    // Four tone steps keep the light in Minecraft's limited, pixel-like palette.
    float heat = floor(clamp(striae + veins + core * 0.8 + glint, 0.0, 1.0) * 3.0 + 0.5) / 3.0;
    color.rgb *= mix(vec3(0.80, 0.44, 1.0), vec3(1.0, 0.90, 1.0), heat);
    fragColor = color;
}
