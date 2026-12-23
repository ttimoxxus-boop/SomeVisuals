#version 330

uniform sampler2D Sampler0;
in vec2 localPos;
flat in vec2 rectSize;
flat in ivec2 shapeParams;
out vec4 fragColor;

void main() {
    vec2 uv = clamp(localPos / rectSize, 0.0, 1.0);
    bool framebuffer = shapeParams.x != 0;
    vec2 sampleUv = uv;
    if (framebuffer) sampleUv.y = 1.0 - sampleUv.y;
    else {
        vec2 image = vec2(textureSize(Sampler0, 0));
        float relativeAspect = (rectSize.x / rectSize.y) / (image.x / image.y);
        sampleUv = 0.5 + (uv - 0.5) * vec2(min(relativeAspect, 1.0), min(1.0 / relativeAspect, 1.0));
    }
    float light = dot(texture(Sampler0, sampleUv).rgb, vec3(0.2126, 0.7152, 0.0722));
    float vignette = 1.0 - 0.64 * smoothstep(0.18, 0.77, length((uv - vec2(0.54, 0.47)) * vec2(1.0, 0.85)));
    float left = mix(0.53, 1.0, smoothstep(0.02, 0.61, uv.x));
    fragColor = vec4(vec3(light * vignette * left * (framebuffer ? 0.68 : 0.57)), 1.0);
}
