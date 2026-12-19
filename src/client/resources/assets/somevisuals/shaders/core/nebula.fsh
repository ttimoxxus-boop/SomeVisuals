#version 330
in vec3 direction;
in float opacity;
flat in vec2 skyParams;
out vec4 fragColor;
float hash(vec3 p) {
    p = fract(p * vec3(.1031, .1030, .0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}
float noise3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
               mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+1.0),f.x),f.y),f.z);
}
float cloud(vec3 p) {
    return noise3(p)*.55 + noise3(p*2.07)*.27 + noise3(p*4.13)*.13 + noise3(p*8.27)*.05;
}
void main() {
    vec3 d = normalize(direction);
    float time = skyParams.x;
    int mode = int(skyParams.y);
    vec3 p = vec3(dot(d,vec3(.8,.6,0)),dot(d,vec3(-.6,.8,0)),d.z);
    vec3 drift = vec3(cos(time), sin(time), sin(time * 2.0)) * .48;
    float warp = cloud(p*4.5+7.0+drift)-.5;
    float gas = cloud(vec3(p.x*3.,p.y*20.+warp*5.,p.z*8.) + drift);
    float band = exp(-abs(dot(d,normalize(vec3(-.4,.75,.35)))+warp*.5)*2.7);
    float blue = pow(smoothstep(.29,.79,gas),1.6)*band;
    float gold = pow(max(0.,cloud(p*7.+11.)-.45),2.)*band;
    vec3 color = vec3(.006,.008,.018) + vec3(.105,.235,.57)*blue + vec3(.55,.28,.11)*gold;
    if (mode == 1) {
        float curtain = exp(-12.0 * abs(d.y - .37 - .18 * sin(d.x * 5.0 + time) - warp));
        color += mix(vec3(.03,.78,.46), vec3(.32,.23,.90), gas) * curtain * (.3 + .7 * gas);
    } else if (mode == 2) {
        float swirl = sin(atan(p.z, p.x) * 3.0 - 8.0 * abs(p.y) + time);
        color += vec3(.52,.21,.76) * pow(max(0.0, swirl), 3.0) * band * gas;
    } else if (mode == 3) {
        float horizon = exp(-5.0 * abs(d.y + .05));
        color = mix(vec3(.026,.06,.17), vec3(.94,.31,.12), horizon) + vec3(.54,.18,.27) * blue;
    } else if (mode == 4) {
        float veins = exp(-24.0 * abs(gas - .49));
        color = vec3(.045,.009,.014) + vec3(.94,.14,.026) * blue + vec3(1.0,.38,.07) * veins * band * .42;
    }
    vec3 star = d*215.;
    float seed = hash(floor(star));
    float sparkle = (1.-smoothstep(.035,.29,length(fract(star)-.5))) * step(.84,seed);
    color += sparkle * (.72 + .28 * sin(time * 4.0 + seed * 31.0))
        * mix(vec3(.57,.74,1),vec3(1,.66,.34),smoothstep(.94,1.,seed)) * (mode >= 3 ? .28 : 1.0);
    fragColor = vec4(color, opacity);
}
