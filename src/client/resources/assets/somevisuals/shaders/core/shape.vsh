#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in float ShapeParams;

out vec4 vertexColor;
out vec4 rightColor;
out vec2 localPos;
flat out vec2 rectSize;
flat out ivec2 shapeParams;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vertexColor = Color;
    rightColor = vec4(UV1.x & 255, (UV1.y >> 8) & 255, UV1.y & 255, (UV1.x >> 8) & 255) / 255.0;
    localPos = UV0;
    rectSize = vec2(UV2) / 8.0;
    int packedParams = int(ShapeParams);
    shapeParams = ivec2(packedParams >> 12, packedParams & 4095);
}
