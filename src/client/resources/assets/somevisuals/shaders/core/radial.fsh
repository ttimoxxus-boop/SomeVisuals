#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

in vec4 vertexColor;
in vec2 localPos;
flat in vec2 rectSize;
flat in ivec2 shapeParams;

out vec4 fragColor;

const float PI = 3.14159265359;

void main() {
    float radius = rectSize.x * 0.5;
    vec2 p = localPos - rectSize * 0.5;
    float thickness = min(float(shapeParams.y) / 16.0, radius);
    bool fullRing = shapeParams.x == 2048;
    float d = length(p) - radius;
    if (thickness > 0.0 && !(fullRing && thickness == radius)) {
        float capRadius = thickness * 0.5;
        float centerRadius = radius - capRadius;
        float halfSweep = PI * float(shapeParams.x) / 2048.0;
        vec2 mid = vec2(sin(halfSweep), -cos(halfSweep));
        vec2 q = vec2(dot(p, mid), abs(dot(p, vec2(-mid.y, mid.x))));
        vec2 tip = vec2(cos(halfSweep), sin(halfSweep));
        // Outside the sweep, measure to the nearest round endpoint.
        d = (fullRing || q.x >= length(p) * tip.x
            ? abs(length(p) - centerRadius)
            : length(q - tip * centerRadius)) - capRadius;
    }
    float aa = max(fwidth(d) * 0.5, 1e-4);
    fragColor = vertexColor * ColorModulator;
    fragColor.a *= 1.0 - smoothstep(-aa, aa, d);
}
