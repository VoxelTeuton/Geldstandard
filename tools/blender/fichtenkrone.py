"""Gemeinsame Fallbewegung und Dachkontakt der Fichten in den Forstunfällen."""

import math

FPS, FALLSTART, TREFFER, ENDE = 30, 23, 55, 150


def impuls(t):
    """Kurzer Anstieg bis zum Maximum bei einem Drittel, dann sanft abklingen."""
    return (27/4) * t * (1-t)**2


def fallwinkel(frame, dach, bodenkontakt):
    """Nach dem letzten Axthieb beschleunigen, ab dem ersten Dachkontakt abbremsen."""
    if frame >= bodenkontakt:
        # Ein kurzer Rückstoß mit sanftem Auslaufen. Die Zweige bleiben am Boden.
        t = min(1, (frame-bodenkontakt)/10)
        return math.pi/2 - math.radians(1.4) * impuls(t)
    t = min(1, max(0, (frame-FALLSTART)/(TREFFER-FALLSTART)))
    u = max(0, (frame-TREFFER)/(bodenkontakt-TREFFER))
    return dach*t**2.5 + (math.pi/2-dach)*(1-(1-u)**1.55)


def astlagen(baum, traufe):
    """Die vier Astquirle ohne ihre Spitzen, vom Stammfuß nach oben."""
    # Der Drehpunkt liegt am Sägeschnitt. Zur Baumhöhe zählt auch der Stumpf.
    gruen = {i for f in baum.data.polygons
             if baum.data.materials[f.material_index].name.split(".")[0] == "Wald"
             for i in f.vertices}
    punkte = baum.data.vertices
    spitze = max(punkte[i].co.z for i in gruen)
    ansatz = (spitze + baum.location.z) / 3 - baum.location.z
    unten = {i for i in gruen if punkte[i].co.z < traufe - .001}
    assert unten and ansatz < traufe
    for i in unten:
        punkte[i].co.z = ansatz

    ringe = {}
    for i in gruen:
        p = punkte[i].co
        if math.hypot(p.x, p.y) > .15:
            ringe.setdefault(p.z, []).append(i)
    assert len(ringe) == 4
    return sorted(ringe.items())


def stauche_krone(baum, ringe, winkelspur):
    """Jeder Astquirl gibt erst nach, wenn er selbst den Boden erreicht."""
    basis = baum.shape_key_add(name="Basis")
    hoehe = baum.location.z
    stauchungen = []
    for nummer, (z, ring) in enumerate(ringe, 1):
        tiefe = max(-basis.data[i].co.y for i in ring)
        ziel = baum.shape_key_add(name=f"Astlage {nummer}", from_mix=False)
        # Bei 90° wird lokales Y zur Höhe. Die Unterkante liegt dann bei
        # -Schnitthöhe und die gesamte Astlage ist halb so dick wie zuvor.
        for i in ring:
            ziel.data[i].co.y = (basis.data[i].co.y + tiefe)/2 - hoehe
        spur = []
        for f, a in enumerate(winkelspur):
            # Nur so weit stauchen, wie der tiefste Zweig sonst einsinken würde.
            druck = (tiefe-hoehe)*math.sin(a)
            abstand = hoehe + z*math.cos(a) - tiefe*math.sin(a)
            ziel.value = min(1, -abstand/druck) if abstand < 0 else 0
            ziel.keyframe_insert("value", frame=f)
            spur.append(ziel.value)
        stauchungen.append(spur)
    return stauchungen
