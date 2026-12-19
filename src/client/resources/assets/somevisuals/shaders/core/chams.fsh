#version 330
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:globals.glsl>

uniform sampler2D Sampler0;
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec4 texel = texture(Sampler0, texCoord0);
    float mask = texel.a;
    if (mask < 0.1) discard;
    vec2 p = gl_FragCoord.xy * .027;
    float t = GameTime * 1100.0;
    float wave = sin(p.y * .75 + sin(p.x * .42 + t) * 1.5 + sin(p.y * .37 - t * .7) * .7 - t);
    float ribbon = pow(.5 + .5 * wave, 5.0);
    #if (SV_PATTERN % 4) == 1
    vec2 grid = abs(fract((p + vec2(t, -t) * .15) * .6) - .5);
    ribbon = smoothstep(.40, .49, max(grid.x, grid.y));
    #elif (SV_PATTERN % 4) == 2
    float plasma = sin(p.x + sin(p.y * .6 - t)) + sin(length(p) * .63 - t * 1.4);
    ribbon = smoothstep(.0, 1.6, plasma);
    #elif (SV_PATTERN % 4) == 3
    ribbon = .5 + .5 * sin((p.x + p.y) * .26 - t);
    #endif
    vec3 tint = mix(vertexColor.rgb * .55, mix(vertexColor.rgb, vec3(.91,.88,1.), .57), ribbon);
    #if SV_HELD_ITEM == 1
    vec3 base = texel.rgb * lightMapColor.rgb;
    float detail = dot(texel.rgb, vec3(.2126, .7152, .0722));
    vec3 emission = mix(vertexColor.rgb, vec3(1.0), ribbon * .58) * (.65 + detail * .35);
    #if SV_PATTERN == 8
    float strength = .72;
    emission = vertexColor.rgb * (.62 + detail * .38);
    #elif SV_PATTERN >= 4
    float strength = .58 + ribbon * .38;
    #else
    float strength = .32 + ribbon * .65;
    #endif
    vec4 color = vec4(mix(base, emission, strength * vertexColor.a), mask) * ColorModulator;
    #else
    vec4 color = vec4(tint, vertexColor.a * mask * (.30 + .64 * ribbon)) * ColorModulator;
    #endif
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
        FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
