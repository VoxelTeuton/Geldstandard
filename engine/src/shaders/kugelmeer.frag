// Vier Eckwerte einer Schicht des räumlichen Rauschfelds.
    highp vec4 ecken(highp uvec4 h) {
        h = (h ^ (h >> 16u)) * 2246822519u;
        h ^= h >> 13u;
        return vec4(h) * (2.0 / 4294967296.0) - 1.0;
    }

    // Höhe und ihre drei Ableitungen aus denselben acht Eckwerten.
    // Die Achsen strecken die Wellenkämme in jeder Schicht in eine andere Richtung.
    highp vec4 wellen(highp vec3 ort, highp mat3 achsen, highp vec3 versatz) {
        highp vec3 p = ort * achsen + versatz;
        highp uvec3 zelle = uvec3(ivec3(floor(p)));
        highp uvec4 h = (zelle.x + uvec4(0, 1, 0, 1)) * 1597334677u
                      + (zelle.y + uvec4(0, 0, 1, 1)) * 3812015801u
                      + zelle.z * 2798796415u;
        highp vec4 unten = ecken(h);
        highp vec4 oben = ecken(h + 2798796415u);
        highp vec3 f = fract(p);
        highp vec3 s = f*f*(3.0 - 2.0*f);
        highp vec4 xy = mix(unten, oben, s.z);
        highp vec2 x = mix(xy.xy, xy.zw, s.y);
        highp vec4 dz = oben - unten;
        highp vec3 gefaelle = vec3(x.y - x.x,
            mix(xy.z - xy.x, xy.w - xy.y, s.x),
            mix(mix(dz.x, dz.y, s.x), mix(dz.z, dz.w, s.x), s.y));
        return vec4(achsen * (gefaelle * (6.0*f*(1.0-f))), mix(x.x, x.y, s.x));
    }

    void main() {
        highp vec3 p = localPoint.xyz;
        highp float t = clock.x;
        highp vec2 drift = vec2(cos(t), sin(t));
        float pixelbreite = max(length(dFdx(p)), length(dFdy(p)));
        // In der Gesamtansicht großer Kugeln werden zuerst die kurzen Wellen kleiner als ein Pixel.
        float seeAnteil = 1.0 - smoothstep(0.35, 0.95, pixelbreite);
        float windAnteil = 1.0 - smoothstep(0.20, 0.52, pixelbreite);
        float detail = 1.0 - smoothstep(0.055, 0.21, pixelbreite);
        float nacht = clock.y;

        // Strömung biegt die Kämme lokal, damit kein regelmäßiges Gitter sichtbar wird.
        const highp vec3 frequenz = vec3(1.48, 1.17, 1.63);
        const highp float staerke = 0.32;
        highp vec3 phase = p.yzx * frequenz + vec3(t, -t, t);
        p += staerke * sin(phase);

        // Die Drift schließt nach 48 Sekunden. Alle drei Felder durchziehen die
        // ganze Kugel ohne Längengradnaht oder bevorzugte Richtung an den Polen.
        vec4 see = vec4(0.0);
        vec4 wind = vec4(0.0);
        if (seeAnteil > 0.0) {
            see = wellen(p, mat3(1.13, 0.64, -0.81, -0.28, 0.49, 0.0, 0.24, 0.14, 0.45),
                vec3(3.2*drift.x, 1.1*drift.y, 0.7*drift.y)) * seeAnteil;
        }
        if (windAnteil > 0.0) {
            wind = wellen(p, mat3(-0.74, 1.62, 1.55, 1.13, 0.52, 0.0, 0.36, -0.79, 1.0),
                vec3(3.9*drift.y, -1.6*drift.x, 0.9*drift.x)) * windAnteil;
        }
        // In der Ferne bleibt anstelle des Kräuselns die lange Dünung sichtbar.
        vec4 kraeuseln = vec4(0.0);
        if (detail > 0.0) {
            kraeuseln = wellen(p, mat3(3.2, -2.1, 4.1, 1.52, 2.31, 0.0, -1.2, 0.79, 1.34),
                vec3(-5.3*drift.x, 2.7*drift.y, -1.8*drift.y)) * detail;
        } else if (pixelbreite < 2.5) {
            vec4 lang = wellen(p, mat3(0.18, 0.33, -0.25, -0.19, 0.10, 0.0, 0.06, 0.11, 0.19),
                vec3(1.7*drift.y, 0.8*drift.x, -0.6*drift.x));
            see += lang * smoothstep(0.21, 0.75, pixelbreite) * (1.0 - smoothstep(1.2, 2.5, pixelbreite));
        }
        float duenung = 0.65*see.w + 0.48*wind.w;
        float welle = duenung + 0.23*kraeuseln.w;
        vec3 gradient = 0.095*see.xyz + 0.050*wind.xyz + 0.016*kraeuseln.xyz;
        // Kettenregel für den Strömungsversatz mit den vertauschten Achsen.
        gradient += (gradient * staerke * frequenz * cos(phase)).zxy;
        // Direkt auf die Tangentialebene projizieren. So entfällt der
        // Basiswechsel in den Tangentenraum und zurück.
        vec3 n = normalize(norm);
        vec3 neigung = gradient - n*dot(n, gradient);
        vec3 bump = normalize(n - neigung * (0.30 + 0.70*detail));

        float glanz = smoothstep(0.37, 0.80, duenung) * smoothstep(0.22, 0.68, kraeuseln.w)
            * (1.0 - smoothstep(0.035, 0.11, pixelbreite));
        vec3 farbe = mix(vec3(0.016, 0.155, 0.39), vec3(0.003, 0.039, 0.165), nacht)
            * (1.0 + 0.27*welle);
        vec4 baseColor = vec4(farbe + vec3(0.27, 0.46, 0.40)*glanz, 1.0);
        float rough = 0.32 + 0.15*(1.0-detail);

        vec4 emissive = vec4(farbe*0.16 + vec3(0.22, 0.39, 0.44)*glanz*(0.4 - 0.31*nacht), 0.0);
    pixel=displayColor(vec4(light(baseColor.rgb,bump,0.,rough)+emissive.rgb,1.));
}
