layout(location=0) in vec3 point;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 uv0;
layout(location=3) in vec4 base;
layout(location=4) in vec4 info;
layout(location=5) in mat4 model;
layout(location=9) in vec4 tint;
layout(location=10) in vec4 options;
layout(location=11) in vec4 weights;
layout(location=12) in vec3 shape0;
layout(location=13) in vec3 shape1;
layout(location=14) in vec3 shape2;
layout(location=15) in vec3 shape3;
uniform mat4 vp;
uniform vec3 eye;
out vec3 world, localPoint, norm;
out vec2 uv;
out vec4 color, props, water, foam;
uniform vec4 clock;
float glocke(float d) { return exp(-d*d); }
void main() {
    vec3 pos = point;
#if KIND == 2 || KIND == 10
    pos += mat4x3(shape0,shape1,shape2,shape3) * weights;
#endif
    uv = uv0;
    localPoint = pos;
    world = (model*vec4(pos,1.)).xyz;
#if KIND == 7

        // X läuft von der Küstenkante zum Betrieb (X = 2/3). Der seitliche
        // Versatz und die Höhe des Kamms laufen am Rand der Bucht weich aus.
        highp vec3 p = point.xyz;
        highp float f = options.w;
        float t = f * (6.2831853 / 120.0);
        float ufer = uv0.x;
        float rand = smoothstep(0.0, 0.42, uv0.y);
        float bucht = mix(1.0 - smoothstep(-0.26, 0.09, ufer), 1.0, smoothstep(-0.6, 0.0, p.x));
        float quer = p.z + 0.045*sin(5.0*p.z + t);
        float breite = rand*bucht*(1.0 - smoothstep(0.28, 1.86, abs(quer)));
        float wind = sin(6.7*p.x + 2.8*p.z - 2.0*t + sin(3.2*p.z - t));
        float kraeuseln = sin(13.0*p.x - 6.4*p.z - 3.0*t + 1.4*wind);
        float pegel = -0.035 + 0.012*wind + 0.006*kraeuseln;

        // Die flache Rückseite geht in einen steilen, nach vorn kippenden
        // Kamm über. Erst kurz vor dem Treffer löst sich die Lippe auf.
        float hub = smoothstep(1.0, 42.0, f) * (1.0 - smoothstep(51.0, 79.0, f));
        float bruch = smoothstep(21.0, 51.0, f) * (1.0 - smoothstep(55.0, 77.0, f));
        float kamm = -1.52 + f*(0.0165 + 0.000218*f) - 0.115*quer*quer
                   + 0.043*sin(4.3*p.z + t) + 0.017*sin(11.7*p.z - t);
        float d = p.x - kamm;
        float ruecken = glocke(d / (d < 0.0 ? 0.70 : 0.32));
        float lippe = glocke((d - 0.045) / 0.22);
        float schub = breite*bruch*lippe;
        float hoehe = breite*hub*ruecken*(1.08 + 0.04*sin(8.7*p.z + t) + 0.025*kraeuseln);
        // Vor dem Brecher sinkt der Wasserspiegel, danach läuft ein flacher
        // Schwall über den Boden und fließt über dieselben Punkte zurück.
        pegel -= 0.042*hub*breite*glocke((d - 0.61) / 0.34);
        float ruecklauf = smoothstep(83.0, 115.0, f);
        float flut = smoothstep(40.0, 76.0, f)*(1.0 - ruecklauf);
        float saum = -0.23 + 1.94*smoothstep(42.0, 83.0, f) - 2.04*ruecklauf
                   - 0.36*quer*quer + 0.062*sin(9.0*p.z - 2.0*t) + 0.038*kraeuseln;
        float schwall = breite*flut*smoothstep(-1.48, -0.27, p.x)
                      * (1.0 - smoothstep(-0.33, 0.19, p.x - saum));
        float y = pegel + hoehe + schwall*(0.19 + 0.023*kraeuseln);
        water = vec4(p.x, y, p.z, d);
        foam = vec4(schub, schwall, breite*hub, wind);
        p.x += 0.409*schub;
        p.y = p.y < 0.0 ? p.y : y;
        world = (model * vec4(p, 1.0)).xyz;

#elif KIND == 9
    localPoint = model[3].xyz;
    vec3 axis = model[0].xyz - 0.25 * model[1].xyz;
    vec3 side = cross(eye-model[3].xyz,axis);
    world = model[3].xyz + point.x*axis + side/max(length(side),0.001)*(uv.y-0.5);
#endif
    gl_Position=vp*vec4(world,1.);
#if KIND != 10
    mat3 m=mat3(model);
    vec3 inv=1.0/max(vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2])),vec3(1e-12));
    norm=normalize(m*(normal*inv));
    color=vec4(tint.rgb*tint.rgb,tint.a);
    props=options;
#if KIND == 2
    if (options.z > 2.5) {
        vec3 coal[5]=vec3[5](vec3(115,105,100),vec3(81,46,36),vec3(61,56,56),vec3(41,30,27),vec3(22,21,23));
        vec3 c=coal[clamp(int(info.y)-1,0,4)]/255.;
        color=vec4(c*c,base.a);
    } else if (options.z < 1.5 && (info.x != 1. || options.z < 0.5)) {
        color=base;
    }
    props=vec4(uv0,info.x,options.z > 2.5 ? 0. : info.z);
#endif
#endif
}
