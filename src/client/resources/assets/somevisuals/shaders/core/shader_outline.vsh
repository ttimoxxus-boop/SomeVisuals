#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
in vec3 Position;
in vec4 Color;
out vec3 localPosition;
out vec4 tint;
void main() {
    localPosition = Position;
    tint = Color;
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
