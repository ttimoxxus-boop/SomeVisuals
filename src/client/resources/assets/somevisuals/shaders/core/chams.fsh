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
    vec3 shine = vec3(.91, .88, 1.);
    #if SV_PATTERN == 1
    vec2 grid = abs(fract((p + vec2(t, -t) * .15) * .6) - .5);
    ribbon = smoothstep(.40, .49, max(grid.x, grid.y));
    #elif SV_PATTERN == 2
    float plasma = sin(p.x + sin(p.y * .6 - t)) + sin(length(p) * .63 - t * 1.4);
    ribbon = smoothstep(.0, 1.6, plasma);
    #elif SV_PATTERN == 3
    ribbon = .5 + .5 * sin((p.x + p.y) * .26 - t);
    #elif SV_PATTERN == 4
    float scan = .5 + .5 * sin(p.y * 7.5 + t * 2.2 + sin(p.x * .7) * 1.2);
    ribbon = pow(scan, 3.0) * .85 + .15;
    #elif SV_PATTERN == 5
    vec2 q = p * 1.35 + vec2(0.0, t * .25);
    vec2 cell = floor(q);
    vec2 f = fract(q) - .5;
    float h = fract(sin(dot(cell, vec2(127.1, 311.7))) * 43758.5453);
    float facet = abs(f.x * (h - .5) + f.y * (h * 1.7 - .85)) * 2.4;
    ribbon = smoothstep(.12, .52, facet + .22 * sin(t * 1.3 + h * 6.2831));
    #elif SV_PATTERN == 6
    float flow = sin(p.x * 1.2 + p.y * .8 + t * 1.6 + sin(p.y * 1.9 - t * .9) * 1.4);
    ribbon = pow(.5 + .5 * flow, 3.0);
    #elif SV_PATTERN == 7
    ribbon = .42 + .58 * pow(.5 + .5 * sin(p.x * .55 + p.y * .4 + t * 1.6), 2.0);
    shine = .58 + .42 * cos(6.2831 * (vec3(0.0, .33, .67) + (p.x + p.y) * .022 + t * .11));
    #endif
    #if SV_HELD_ITEM == 1
    vec3 base = texel.rgb * lightMapColor.rgb;
    float detail = dot(texel.rgb, vec3(.2126, .7152, .0722));
    #if SV_FLAT == 1
    vec3 emission = vertexColor.rgb * (.62 + detail * .38);
    float strength = .72;
    #else
    vec3 emission = mix(vertexColor.rgb, shine, ribbon * .58) * (.65 + detail * .35);
    #if SV_COMBINED == 1
    float strength = .58 + ribbon * .38;
    #else
    float strength = .32 + ribbon * .65;
    #endif
    #endif
    vec4 color = vec4(mix(base, emission, strength * vertexColor.a), mask) * ColorModulator;
    #else
    vec3 tint = mix(vertexColor.rgb * .55, mix(vertexColor.rgb, shine, .57), ribbon);
    vec4 color = vec4(tint, vertexColor.a * mask * (.30 + .64 * ribbon)) * ColorModulator;
    #endif
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
        FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
