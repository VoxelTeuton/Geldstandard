in vec4 mass, form, color;
out vec4 pixel;
const float LINIE = 0.0, PFEIL = 1.0, AUSSPARUNG = 2.0, KREIS = 3.0;
    const float SCHRAFFUR = 4.0, AUSWAHL = 5.0, FAHRTRICHTUNG = 6.0;

    // Abstand zum Dreiecksrand für gleichmäßig dicke Einfassungen auch an der Spitze.
    float pfeilrand(vec2 p, vec2 breite, bool offen) {
        vec2 seite = vec2(-2.0 * breite.x, breite.y);
        vec2 q = vec2(p.x - breite.x, abs(p.y));
        float t = clamp(dot(q, seite) / dot(seite, seite), 0.0, 1.0);
        float abstand = length(q - t * seite);
        if (offen) return abstand;
        float basis = p.x + breite.x;
        return min(abstand, length(vec2(basis, max(0.0, q.y - breite.y))))
               * sign(max(-basis, dot(q, vec2(seite.y, -seite.x))));
    }

    void main() {

        highp vec4 m = mass;
        float art = round(form.x);
        vec4 farbe = color;
        float rand = -1.0;
        if (art == LINIE || art == AUSWAHL) {
            rand = length(vec2(m.x - clamp(m.x, 0.0, m.z), m.y)) - m.w;
        } else if (art == PFEIL || art == FAHRTRICHTUNG) {
            rand = pfeilrand(m.xy, m.zw, art == FAHRTRICHTUNG) - form.y;
        } else if (art == AUSSPARUNG || art == KREIS) {
            float abstand = length(m.xy) - m.z;
            rand = m.w > 0.0 ? abs(abstand) - m.w : abstand;
            if (art == AUSSPARUNG && rand > 0.0) discard;
        } else if (art == SCHRAFFUR) {
            if (mod(m.x - m.y, 6.0) < 1.63) farbe = vec4(0.87, 0.84, 0.75, 0.47);
        }
        if (rand >= 0.5) discard;
        farbe.a *= clamp(0.5 - rand, 0.0, 1.0);
        pixel = vec4(farbe.rgb * farbe.a, farbe.a);
}
