#version 150

in vec3 Position;
in vec4 Color;
uniform mat4 ProjMat;
out vec4 forbidden_hex_VertexColor;

void main() {
    gl_Position = ProjMat * vec4(Position, 1.0);
    forbidden_hex_VertexColor = Color;
}
