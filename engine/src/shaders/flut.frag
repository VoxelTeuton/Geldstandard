void main() {

        highp vec4 w = water;
        float t = props.w * (6.2831853 / 120.0);
        float ufer = uv.x;
        // Eine gemeinsame Lichtreaktion für Dünung, Wellenwand und Rückstrom.
        highp vec3 welt = world;
        highp vec3 n = normalize(cross(dFdx(welt), dFdy(welt)));
        vec3 blick = normalize(eye-world);
        if (dot(n, blick) < 0.0) n = -n;
        if (ufer > 0.001 && w.y < 0.001) discard;
        float wind = foam.w;
        // Die Höhe in die Schaumstruktur einbeziehen, damit sich die Flocken
        // an der steilen Vorderseite nicht zu senkrechten Streifen dehnen.
        float wirbel = sin(15.0*w.x + 11.0*w.z - 7.8*w.y - 4.0*t + 2.4*wind)
                     * cos(10.0*w.x - 19.0*w.z + 6.4*w.y + 3.0*t);
        float flocken = sin(41.0*w.x + 25.0*w.z - 23.0*w.y - 7.0*t + 3.3*wirbel)
                      * sin(27.0*w.x - 47.0*w.z + 18.0*w.y - 5.0*t + 2.5*wind);
        float muster = 0.48*wirbel + 0.29*flocken;
        float glanz = pow(1.0 - clamp(dot(n, blick), 0.0, 1.0), 3.0);
        float sonne = max(0.0, dot(n, vec3(-0.42, 0.85, 0.31)));
        float flach = (1.0 - smoothstep(0.0, 0.65, -ufer)) * (1.0 - smoothstep(0.0, 0.28, w.y));
        float licht = smoothstep(0.04, 0.97, w.y + 0.07*wirbel);
        vec3 blau = mix(vec3(0.016, 0.155, 0.39), vec3(0.027, 0.46, 0.51), 0.76*flach);
        vec3 farbe = mix(blau, vec3(0.068, 0.64, 0.71), licht);
        farbe *= (0.65 + 0.53*sonne) * (1.0 + 0.11*wind + 0.07*wirbel);
        farbe += vec3(0.17, 0.32, 0.36)*glanz;

        // Gebrochene Schaumkronen, schmale Brandung an allen Ufern und
        // vereinzelte Schauminseln am Rand des zurückweichenden Wassers.
        float krone = smoothstep(0.48, 1.05, foam.x + 0.17*licht + 0.75*muster);
        float spur = foam.z * (1.0 - smoothstep(0.10, 0.54, abs(w.w)))
                   * smoothstep(0.08, 0.50, muster);
        float strand = (1.0 - smoothstep(0.0, 0.09 + 0.04*wind, abs(ufer)))
                     * (1.0 - smoothstep(0.0, 0.08, w.y)) * (0.59 + 0.58*muster);
        float auslauf = smoothstep(0.01, 0.10, ufer) * (1.0 - smoothstep(0.0, 0.10, w.y))
                      * smoothstep(0.07, 0.22, foam.y) * (0.84 + 0.59*muster);
        float weiss = clamp(krone + spur + strand + auslauf, 0.0, 1.0);
        vec3 schaum = mix(vec3(0.49, 0.85, 0.92), vec3(0.92, 0.99, 1.0), 0.33 + 0.48*sonne + 0.2*muster);
        pixel=displayColor(vec4(mix(farbe, schaum, weiss), 1.0));
    }
