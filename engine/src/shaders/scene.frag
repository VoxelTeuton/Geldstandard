uniform vec3 eye;
uniform vec4 sun, fill, daylight, clock;
uniform mat4 shadowVP, spotVP[8];
uniform highp sampler2DShadow depthMap;
uniform int spots;
uniform vec4 lamp[8], beam[8];
in vec3 world, localPoint, norm;
in vec2 uv;
in vec4 color, props, water, foam;
out vec4 pixel;

float lampVisibility(int i) {
    if (daylight.w == 0.) return 1.;
    vec4 clip = spotVP[i]*vec4(world,1.);
    vec3 p = 0.5*clip.xyz/max(0.0001,clip.w)+0.5;
    if (any(greaterThan(abs(p-0.5),vec3(0.5)))) return 1.;
    float sunRows = daylight.w > 0. ? 4. : 0.;
    vec2 tile = vec2(i%4, i/4) + vec2(0., sunRows);
    vec2 uvDepth = (tile+clamp(p.xy,0.005,0.995))/vec2(4.,sunRows+2.);
    return texture(depthMap,vec3(uvDepth,p.z-0.0007));
}

vec3 light(vec3 albedo, vec3 n, float metal, float rough) {
    vec3 v=normalize(eye-world);
    float visibility=1.;
    if (daylight.w>0.) {
        vec3 p=(shadowVP*vec4(world,1.)).xyz*0.5+0.5;
        if(all(lessThan(abs(p-0.5),vec3(0.5)))) {
            p.z-=0.0007+0.001*(1.-max(0.,dot(n,sun.xyz)));
            p.y*=2./3.;
            visibility=texture(depthMap,p);
        }
    }
    float diffuse=max(0.,dot(n,sun.xyz));
    float spec=pow(max(0.,dot(n,normalize(sun.xyz+v))),mix(96.,5.,rough));
    vec3 direct=daylight.rgb*sun.w*visibility;
    vec3 result=albedo*(clock.w+fill.w*max(0.,dot(n,fill.xyz))+direct*diffuse)
        + direct*mix(vec3(0.06),albedo,metal)*spec*(1.-0.75*rough);
    for(int i=0;i<spots;++i) {
        vec3 d=world-lamp[i].xyz;
        float falloff=max(0.,1.-length(d)/lamp[i].w);
        float cone=smoothstep(0.982,0.997,dot(normalize(d),beam[i].xyz));
        if (cone*falloff>0.) result+=lampVisibility(i)*albedo*vec3(1.,0.75,0.38)*beam[i].w*cone*falloff*falloff;
    }
    return result;
}

vec4 displayColor(vec4 c) {
    return vec4(sqrt(clamp(c.rgb,0.,1.))*c.a,c.a);
}

#if KIND <= 2
void main() {
#if KIND == 1
    pixel=displayColor(color);
#else
    vec3 c=light(color.rgb,normalize(norm),props.x,props.y);
#if KIND == 2
    c+=color.rgb*props.w;
    if (props.z>=2.) {
        float glow=props.z==3. ? 0.35+clock.z : clock.z;
        c=mix(c,vec3(1.,0.61,0.18),min(1.,glow));
    }
#endif
    pixel=displayColor(vec4(c,color.a));
#endif
}
#elif KIND == 9
void main() {
    float edge=abs(uv.y-0.5)/max(0.001,0.034+0.46*uv.x);
    float a=(1.-smoothstep(0.,1.,edge))*(1.-smoothstep(0.,1.,uv.x))*(0.12+0.82*clock.z);
    for (int i=0;i<spots;++i) {
        if (distance(localPoint,lamp[i].xyz)<0.25) { a*=lampVisibility(i); break; }
    }
    pixel=vec4(vec3(1.,0.78,0.38)*a,0.);
}
#elif KIND == 10
void main() {}
#endif
