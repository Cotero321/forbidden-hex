#version 150

in vec3 Position;
in vec3 Normal;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
uniform float VisualTime;
uniform float forbidden_hex_Phase;
uniform float forbidden_hex_Displace;

out vec4 forbidden_hex_Color;
out vec3 forbidden_hex_Position;
out vec3 forbidden_hex_Normal;
out vec2 forbidden_hex_UV;
out float forbidden_hex_Time;
out float forbidden_hex_Distance;

void main() {
    float seconds = forbidden_hex_Phase < 0.0 ? VisualTime : forbidden_hex_Phase;
    vec3 normal = mat3(ModelViewMat) * Normal;
    normal *= inversesqrt(max(dot(normal, normal), 0.000001));
    vec4 eye = ModelViewMat * vec4(Position, 1.0);
    // World units along the supplied normal. Disabled by default for flat billboards.
    eye.xyz += normal * forbidden_hex_Displace * sin(6.2831853 * (UV0.x * 2.0 - seconds)) * sin(3.14159265 * UV0.y);
    gl_Position = ProjMat * eye;
    forbidden_hex_Distance = FogShape == 0 ? length(eye.xyz) : max(length(eye.xz), abs(eye.y));
    forbidden_hex_Normal = normal;
    forbidden_hex_Position = eye.xyz;
    forbidden_hex_Color = Color;
    forbidden_hex_UV = UV0;
    forbidden_hex_Time = seconds;
}
