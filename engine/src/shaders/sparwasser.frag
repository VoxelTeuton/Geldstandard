// Dieselbe Phase und dieselben Grundfarben wie bei voller Qualität.
// Zwei Wellenzüge im Objektraum funktionieren auch an den Polen der Kugel.
void main() {
    vec3 p = localPoint;
    vec3 n = normalize(norm);
    float t = clock.x;
    float detail = 1. - smoothstep(0.1, 0.9, max(length(dFdx(p)), length(dFdy(p))));
    float drift = sin(dot(p, vec3(0.7, -0.5, 1.2)) + 3.*t);
    vec2 wave = sin(vec2(dot(p, vec3(1.4, 2.7, 3.8)) - 11.*t + 1.8*drift,
                         dot(p, vec3(-3.3, -3.9, 5.2)) - 14.*t - drift));
    bool lake = props.x > 0.5;
    float h = dot(wave, vec2(0.58, 0.32)) * detail * (lake ? 0.35 : 1.);
    vec3 rgb = lake ? mix(vec3(0.033, 0.34, 0.29), vec3(0.006, 0.095, 0.105), clock.y)
                    : mix(vec3(0.016, 0.155, 0.39), vec3(0.003, 0.039, 0.165), clock.y);
    rgb *= 1. + 0.22*h;
    vec3 bump = normalize(n + vec3(0.07, 0.04, 0.12)*h);
    pixel = displayColor(vec4(light(rgb, bump, 0., 0.46) + 0.16*rgb, 1.));
}
