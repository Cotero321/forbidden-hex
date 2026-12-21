#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
uniform float forbidden_hex_AfterComposite;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;

out vec2 forbidden_hex_Uv;
out vec4 forbidden_hex_Tint;
out float forbidden_hex_Range;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    forbidden_hex_Uv = UV0;
    forbidden_hex_Range = FogShape == 0 ? length(view.xyz)
        : max(length(view.xz), abs(view.y));
    // Preserve the face contrast of the original full-bright layer without sampling world light.
    float key = max(dot(Normal, normalize(Light0_Direction)), 0.0);
    float fill = max(dot(Normal, normalize(Light1_Direction)), 0.0);
    float shade = mix(0.4, 1.0, min(key + fill, 1.0));
    // The emissive mask bypasses the pack's light and tone mapping passes.
    shade = mix(shade, 1.0, 0.72 * forbidden_hex_AfterComposite);
    forbidden_hex_Tint = vec4(Color.rgb * shade, Color.a);
}
