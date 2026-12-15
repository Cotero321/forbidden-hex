#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float forbidden_hex_Emission;
uniform float forbidden_hex_AfterComposite;

in vec2 forbidden_hex_Uv;
in vec4 forbidden_hex_Tint;
in float forbidden_hex_Range;
out vec4 forbidden_hex_FragColor;

void main() {
    vec4 mask = texture(Sampler0, forbidden_hex_Uv);
    if (mask.a < 0.1) discard;
    float visibility = 1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), forbidden_hex_Range);
    vec4 color = mask * forbidden_hex_Tint * ColorModulator;
    // Lift bright cores without extending the alpha silhouette or whitening the warm edge.
    float highlight = smoothstep(0.44, 0.84, min(color.g, color.b));
    float gain = mix(1.0, 1.16 + 0.28 * highlight, forbidden_hex_AfterComposite);
    color.rgb *= forbidden_hex_Emission * gain;
    forbidden_hex_FragColor = color * visibility;
}
