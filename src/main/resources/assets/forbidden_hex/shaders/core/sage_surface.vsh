#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 forbidden_hex_Normal;
out float forbidden_hex_Range;
void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexColor = Color;
    texCoord0 = UV0;
    forbidden_hex_Normal = mat3(ModelViewMat) * Normal;
    forbidden_hex_Range = FogShape == 0 ? length(view.xyz)
        : max(length(view.xz), abs(view.y));
}
