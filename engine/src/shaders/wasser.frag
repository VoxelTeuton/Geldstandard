mat3 tangents(){
    vec3 n=normalize(norm);
    vec3 t=normalize(cross(n,abs(n.z)<0.98 ? vec3(0.,0.,1.) : vec3(1.,0.,0.)));
    return mat3(t,cross(n,t),n);
}
// Glatt interpoliertes Rauschen von -1 bis 1. Die vier Eckwerte werden
    // gemeinsam berechnet, auch für negative Brettkoordinaten.
    highp float rauschen(highp vec2 p) {
        highp uvec2 zelle = uvec2(ivec2(floor(p)));
        highp uvec4 h = (zelle.x + uvec4(0, 1, 0, 1)) * 1597334677u
                      + (zelle.y + uvec4(0, 0, 1, 1)) * 3812015801u;
        h = (h ^ (h >> 16u)) * 2246822519u;
        highp vec4 ecken = vec4(h) * (2.0 / 4294967296.0) - 1.0;
        highp vec2 f = smoothstep(0.0, 1.0, fract(p));
        highp vec2 reihen = mix(ecken.xy, ecken.zw, f.y);
        return mix(reihen.x, reihen.y, f.x);
    }

    // Wellenzentren an den Ecken und in der Mitte jeder Raumzelle. Die
    // Kugel schneidet dieses Gitter überall, auch am Äquator und an den Polen.
    highp vec3 kugelring(highp vec3 ort, out highp vec2 zufall, out float gewicht) {
        highp vec3 q = 0.56 * ort;
        highp vec3 mitte = floor(q) + 0.5;
        highp vec3 ecke = floor(q + 0.5);
        highp float dm = distance(q, mitte);
        highp float de = distance(q, ecke);
        highp vec3 zentrum = dm < de ? mitte : ecke;
        // Vor dem Wechsel zum nächsten Zentrum (frühestens bei sqrt(3)/4)
        // ausblenden. Der zufällige Versatz darf diese Grenze nicht verschieben.
        gewicht = 1.0 - smoothstep(0.27, 0.43, min(dm, de));
        highp vec3 streuung = fract(sin(vec3(dot(zentrum, vec3(23.7, 37.1, 13.3)),
            dot(zentrum, vec3(57.7, 19.3, 41.9)), dot(zentrum, vec3(11.9, 47.3, 31.7)))) * 3421.31);
        zufall = streuung.xy;

        // Nur der Abstand in der Tangentialebene bestimmt den Radius.
        highp vec3 n = normalize(ort);
        highp vec3 v = q - zentrum + (streuung - 0.5) * 0.24;
        return v - dot(v, n) * n;
    }

    void main() {
        // Eine Periode dauert 48 Sekunden. Ganzzahlige Frequenzen schließen den Umlauf nahtlos.
        // Die zusätzliche Achse hält Wellen auch am Äquator in Bewegung.
        // Auf der ebenen Karte ist y gleich null.
        highp vec2 p = vec3(localPoint.xz,localPoint.y*props.z).xy;
        highp float y = vec3(localPoint.xz,localPoint.y*props.z).z;
        highp float t = clock.x;
        float nacht = clock.y;
        float pixelbreite = max(fwidth(y), max(fwidth(p.x), fwidth(p.y)));
        float detail = 1.0 - smoothstep(0.055, 0.21, pixelbreite);
        float glanz;
        vec2 neigung;
        vec3 farbe;
        if (props.x > 0.5) {
            // Leichter Wind und einzelne, zeitversetzte Kreiswellen mit weichem Auslauf.
            highp vec2 zufall;
            vec3 v;
            float gewicht = 1.0;
            if (props.z > 0.5) {
                v = kugelring(vec3(localPoint.xz,localPoint.y*props.z).xzy, zufall, gewicht);
            } else {
                highp vec2 q = mat2(0.52, -0.21, 0.21, 0.52) * p;
                highp vec2 zelle = floor(q) + vec2(7.5, 2.4);
                zufall = fract(sin(vec2(dot(zelle, vec2(23.7, 37.1)),
                    dot(zelle, vec2(57.7, 19.3)))) * 3421.31);
                v = vec3(fract(q) - 0.5 + (zufall - 0.5) * 0.35, 0.0);
            }
            float r = length(v);
            float alter = fract(t * (6.0 + floor(zufall.y*5.0)) / 6.2831853 + zufall.x);
            float ring = 86.0 * (r - alter * 0.56);
            float staerke = smoothstep(0.0, 0.08, alter) * (1.0 - smoothstep(0.08, 0.32, r))
                * (1.0 - smoothstep(1.0, 9.0, abs(ring))) * detail * gewicht;
            float kraeuseln = sin(dot(p, vec2(2.5, 6.7)) + 4.8*y - 4.0*t + sin(3.1*p.x + 2.0*t));
            vec3 ringneigung = 0.11 * cos(ring) * staerke * v / max(0.01, r);
            if (props.z > 0.5) {
                vec3 gefaelle = vec3(0.015, 0.019, 0.026) * kraeuseln + ringneigung;
                neigung = (gefaelle * tangents()).xy;
            } else {
                neigung = vec2(0.015, 0.026) * kraeuseln + ringneigung.xy;
            }
            glanz = staerke * smoothstep(0.1, 1.0, sin(ring)) + 0.055 * kraeuseln;
            farbe = mix(vec3(0.033, 0.34, 0.29), vec3(0.006, 0.095, 0.105), nacht);
        } else {
            // Unterschiedlich gedrehte Rauschfelder verformen die Wellenzüge.
            // Die kreisförmigen Versätze schließen den Umlauf nahtlos.
            highp vec2 drift = vec2(cos(t), sin(t));
            float stroemung = rauschen(mat2(0.61, -0.29, 0.29, 0.61)*p + vec2(0.42, -0.5)*y + 1.7*drift);
            float wind = rauschen(mat2(1.13, 0.82, -0.82, 1.13)*p + vec2(-0.74, 0.65)*y + 2.2*drift.yx);
            float kraeuseln = rauschen(mat2(3.2, -1.6, 1.6, 3.2)*p + vec2(2.4, 1.8)*y - 3.7*drift);
            highp float a = dot(p, vec2(1.4, 3.8)) + 2.7*y - 11.0*t + 3.6*stroemung + wind;
            highp float b = dot(p, vec2(-3.3, 5.2)) - 3.9*y - 14.0*t + 2.8*wind - 1.8*stroemung;
            highp float c = dot(p, vec2(5.3, 12.6)) + 9.3*y - 19.0*t + 2.1*wind + 1.6*stroemung + 1.2*kraeuseln;
            float duenung = 0.52*sin(a) + 0.30*sin(b);
            float welle = duenung + 0.18*sin(c)*detail;
            neigung = vec2(0.06, 0.13)*cos(a) + vec2(-0.07, 0.085)*cos(b)
                + vec2(0.05, 0.065)*cos(c)*detail;
            // Die schmalen Schaumkronen vor der Dünung ausblenden, damit sie in der Ferne nicht flimmern.
            float kamm = smoothstep(0.43, 0.87, duenung + 0.24*kraeuseln)
                * smoothstep(0.70, 1.0, sin(c + 0.72*sin(b)));
            glanz = kamm * (1.0 - smoothstep(0.035, 0.11, pixelbreite));
            farbe = mix(vec3(0.016, 0.155, 0.39), vec3(0.004, 0.032, 0.095), nacht)
                * (1.0 + 0.27*welle);
        }
        vec3 bump = normalize(vec3(neigung * (0.25 + 0.75*detail), 1.0));

        vec4 baseColor = vec4(farbe + vec3(0.27, 0.46, 0.40)*glanz, 1.0);
        float rough = 0.32 + 0.15*(1.0-detail);

        vec4 emissive = vec4(farbe*0.16 + vec3(0.22, 0.39, 0.44)*max(0.0, glanz)*(0.4 - 0.31*nacht), 0.0);
    pixel=displayColor(vec4(light(baseColor.rgb,tangents()*bump,0.,rough)+emissive.rgb,1.));
}
