#version 330

uniform sampler2D InSampler;
layout(std140) uniform Motion {
    vec4 DirectionAndSamples;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    int samples = clamp(int(DirectionAndSamples.z), 6, 10);
    vec4 sum = vec4(0.0);
    float weightSum = 0.0;
    vec2 direction = DirectionAndSamples.xy;
    vec2 texels = direction * vec2(textureSize(InSampler, 0));
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    jitter *= min(0.3 / max(length(texels), 0.001), 0.25 / float(samples));
    for (int i = 0; i < samples; i++) {
        float t = float(i) / float(samples - 1) - 0.5;
        float weight = exp(-10.0 * t * t);
        vec2 uv = clamp(texCoord + direction * (t + jitter), vec2(0.001), vec2(0.999));
        sum += texture(InSampler, uv) * weight;
        weightSum += weight;
    }
    fragColor = mix(texture(InSampler, texCoord), sum / weightSum, DirectionAndSamples.w);
}
