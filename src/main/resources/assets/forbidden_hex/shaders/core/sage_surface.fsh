#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float forbidden_hex_GoldSheen;
uniform float forbidden_hex_Surface;
uniform float forbidden_hex_Derived;
uniform float forbidden_hex_Tiles;
uniform float forbidden_hex_TilesY;
in vec4 vertexColor;
in vec2 texCoord0;
in vec3 forbidden_hex_Normal;
in float forbidden_hex_Range;
out vec4 fragColor;

void main() {
    vec4 forbidden_hex_Source = texture(Sampler0, texCoord0);
    if (forbidden_hex_Source.a < 0.1) discard;
    // Keep each authored texel crisp while light moves inside the material.
    vec2 forbidden_hex_Size = vec2(textureSize(Sampler0, 0));
    vec2 forbidden_hex_Pixel = (floor(texCoord0 * forbidden_hex_Size) + 0.5) / forbidden_hex_Size;
    vec2 forbidden_hex_Uv = fract(forbidden_hex_Pixel * vec2(forbidden_hex_Tiles, forbidden_hex_TilesY));
    vec3 forbidden_hex_N = forbidden_hex_Normal / max(length(forbidden_hex_Normal), 0.001);
    float forbidden_hex_Speed = forbidden_hex_Surface < 1.5 ? 1.0 : forbidden_hex_Surface < 2.5 ? 0.85 : 0.72;
    float forbidden_hex_Time = VisualTime * forbidden_hex_Speed;
    float forbidden_hex_Gold = smoothstep(0.08, 0.22, forbidden_hex_Source.g - forbidden_hex_Source.b)
            * smoothstep(0.6, 0.95, forbidden_hex_Source.g / max(forbidden_hex_Source.r, 0.001));
    float forbidden_hex_Luma = dot(forbidden_hex_Source.rgb, vec3(0.25,0.60,0.15));
    vec3 forbidden_hex_Base = forbidden_hex_Source.rgb;
    if (forbidden_hex_Derived > 0.5) {
        // Reuse the authored bevels, folds and seams; do not invent motifs across the component.
        forbidden_hex_Gold = smoothstep(0.65, 0.92, forbidden_hex_Luma);
        vec3 forbidden_hex_Ruby = forbidden_hex_Surface < 1.5 ? vec3(0.64,0.13,0.13)
                : forbidden_hex_Surface < 2.5 ? vec3(0.61,0.15,0.18) : vec3(0.52,0.12,0.12);
        forbidden_hex_Base = mix(forbidden_hex_Ruby, vec3(0.88,0.66,0.31), forbidden_hex_Gold)
                * (0.48 + forbidden_hex_Luma * 0.62);
    }
    // Two broad, advected currents change the ruby's depth rather than drawing new ornament.
    vec2 forbidden_hex_Inside = (forbidden_hex_Uv - 0.5) * 2.0 + forbidden_hex_N.xy * 0.045;
    float forbidden_hex_CurrentA = sin(forbidden_hex_Inside.x * 2.7
            + sin(forbidden_hex_Inside.y * 3.1 + forbidden_hex_Time * 0.9) - forbidden_hex_Time * 1.4);
    float forbidden_hex_CurrentB = sin(forbidden_hex_Inside.y * 3.4
            - sin(forbidden_hex_Inside.x * 2.4 - forbidden_hex_Time * 0.65) + forbidden_hex_Time);
    float forbidden_hex_Flow = smoothstep(-0.65, 0.75,
            forbidden_hex_CurrentA * 0.6 + forbidden_hex_CurrentB * 0.4);
    float forbidden_hex_Ember = forbidden_hex_Flow * forbidden_hex_Flow;
    vec3 forbidden_hex_Red = forbidden_hex_Base * mix(0.64, 1.18, forbidden_hex_Flow)
            + vec3(0.20,0.026,0.012) * forbidden_hex_Ember * (0.45 + forbidden_hex_Luma * 0.55);

    // Only existing gold pixels catch the travelling light. Gold stays visible between pulses.
    float forbidden_hex_Circulation = pow(0.5 + 0.5 * cos(forbidden_hex_Uv.x * 5.0
            + forbidden_hex_Uv.y * 3.0 - forbidden_hex_Time * 1.65), 3.0);
    float forbidden_hex_Sheen = pow(max(0.0, dot(forbidden_hex_N, normalize(vec3(-0.35,0.55,1.0)))), 8.0);
    vec3 forbidden_hex_LitGold = forbidden_hex_Base * (0.86 + forbidden_hex_Circulation * 0.16)
            + (1.0 + forbidden_hex_GoldSheen) * (vec3(0.34,0.23,0.08) * forbidden_hex_Circulation
            + vec3(0.08,0.065,0.035) * forbidden_hex_Sheen);
    vec3 forbidden_hex_Color = mix(forbidden_hex_Red, forbidden_hex_LitGold, forbidden_hex_Gold);
    float forbidden_hex_Visibility = 1.0 - smoothstep(FogStart, max(FogStart + 0.001, FogEnd), forbidden_hex_Range);
    fragColor = vec4(clamp(forbidden_hex_Color, 0.0, 1.0), forbidden_hex_Source.a * 0.88 * forbidden_hex_Visibility)
            * vertexColor * ColorModulator;
}
