layout(location=0) in vec3 point;
layout(location=1) in vec4 other;
layout(location=2) in vec4 style;
layout(location=3) in vec4 base;
layout(location=5) in mat4 model;
layout(location=10) in vec4 options;
uniform mat4 vp;
uniform vec2 resolution;
out vec4 mass, form, color;
// PfadForm in Pfadnetz.kt
    const float LINIE = 0.0, PFEIL = 1.0, AUSSPARUNG = 2.0, KREIS = 3.0;
    const float SCHRAFFUR = 4.0, AUSWAHL = 5.0, FAHRTRICHTUNG = 6.0;

    void main() {
        highp mat4 m = vp * model;
        highp vec4 a = m * vec4(point.xyz, 1.0);
        highp vec4 b = m * vec4(other.xyz, 1.0);
        highp vec2 halb = resolution * 0.5;
        highp vec2 p = halb * a.xy / max(a.w, 0.001);
        highp vec4 stil = style;
        highp vec2 ecke = stil.xy;
        float dp = options.w;
        float art = other.w;
        // Transparente Kreise schreiben vor den
        // Linien nur die Tiefe. Pfeile und Truppenringe bleiben darüber.
        float z = -0.5;
        form = vec4(art, 0.0, 0.0, 0.0);
        mass = vec4(0.0);
        bool sichtbar = a.w > 0.001;
        if (art == LINIE || art == AUSWAHL || art == PFEIL || art == FAHRTRICHTUNG) {
            highp vec2 delta = halb * b.xy / max(b.w, 0.001) - p;
            highp float l = length(delta);
            highp vec2 richtung = delta / max(l, 0.001);
            highp vec2 quer = vec2(richtung.y, -richtung.x);
            sichtbar = sichtbar && b.w > 0.001 && l > 0.001;
            if (art == PFEIL || art == FAHRTRICHTUNG) {
                bool marsch = art == PFEIL;
                float r = min(8.0 * dp, l * 0.35);
                sichtbar = sichtbar && (!marsch || l >= 3.0 * dp);
                vec2 breite = marsch ? vec2(0.68, 0.82) * r : vec2(5.0) * dp;
                float rand = (marsch ? stil.z : 1.5) * dp;
                vec2 lokal = ecke * (breite + rand + 0.5);
                p += richtung * ((marsch ? l * 0.5 : l - breite.x) + lokal.x) + quer * lokal.y;
                mass = vec4(lokal, breite);
                form.y = rand;
                z = -0.94;
            } else {
                float r = stil.z * dp;
                highp float x = mix(-r - 0.5, l + r + 0.5, 0.5 * (ecke.x + 1.0));
                float y = ecke.y * (r + 0.5);
                p += richtung * x + quer * (y + stil.w * dp);
                mass = vec4(x, y, l, r);
                if (art == AUSWAHL) z = -0.94;
            }
        } else if (art == AUSSPARUNG || art == KREIS) {
            highp vec4 rechts = a + m[0] * stil.z;
            highp vec4 unten = a + m[2] * stil.z;
            highp float r = max(stil.w * dp, max(
                length(halb * rechts.xy / max(rechts.w, 0.001) - p),
                length(halb * unten.xy / max(unten.w, 0.001) - p)));
            float rand = other.x * dp;
            vec2 versatz = ecke * (r + rand + 0.5);
            mass = vec4(versatz, r, rand);
            p += versatz;
            z = art == AUSSPARUNG ? -0.8 : -0.94;
        } else {
            mass.xy = p / dp;
        }
        highp vec4 ort = sichtbar ? vec4(p / halb, z, 1.0) : vec4(3.0, 3.0, 0.0, 1.0);
        gl_Position = ort; color = base;
    }
