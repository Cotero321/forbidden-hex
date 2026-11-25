#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float forbidden_hex_BladeGrain;
uniform float forbidden_hex_BladeDrift;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    // U follows the cutting edge. V is sample freshness, with 1 at the new edge.
    float u = texCoord0.x;
    float fresh = clamp(texCoord0.y, 0.0, 1.0);
    float grainCoord = 3.4 * u - 1.45 * fresh + 0.10 * sin(u * 13.0 + fresh * 8.0);
    float footprint = fwidth(grainCoord);
    float resolution = 1.0 - smoothstep(0.075, 0.33, footprint);
    float lineDistance = abs(fract(grainCoord + 0.5) - 0.5);
    float grain = 1.0 - smoothstep(0.030, 0.089 + min(footprint, 0.065), lineDistance);
    // Keep silver mostly near the new cut and let older samples hold their cool purple tone.
    float sweep = abs(fract(u - VisualTime * clamp(forbidden_hex_BladeDrift, 0.0, 2.0) + 0.5) - 0.5);
    float flash = 1.0 - smoothstep(0.04, 0.28, sweep);
    float sheen = grain * resolution * smoothstep(0.42, 0.95, fresh) * (0.44 + 0.56 * flash);
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    color.rgb = mix(color.rgb, vec3(0.91, 0.83, 1.0), sheen * clamp(forbidden_hex_BladeGrain, 0.0, 0.7));
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    color.a *= fog;
    if (color.a < 0.003) discard;
    fragColor = color;
}
