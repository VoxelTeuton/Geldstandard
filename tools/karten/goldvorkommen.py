"""Ergänzt Gold auf den festen Karten. Bestehende Lagerstätten haben Vorrang."""
import json
from generiere_erdkarten import (COAST_FILE, FAMILIES, OUT, POLAR_RADIUS, fields,
                                 polar_projection, regional_projection)

# Vereinfachte Anker der Goldregionen, keine Aussagen über Fördermengen.
# https://minedocs.com/20/NevadaGoldMines_CP_09192019.pdf#page=5
ANKER = {
    'europa': [(-6.7, 42.5), (23, 46), (26, 67), (14, 47), (24, 41)],
    'amerika': [(-116, 41), (-79, 48), (-140, 64), (-78, -7), (-44, -20)],
    'eurasien-afrika': [(27, -26), (-2, 6), (64, 42), (105, 59), (120, 37)],
    'ozeanien': [(121, -31), (137, -4)]
}

# Die Zusatzfelder verteilen sich auf weitere Regionen der größeren Spielfläche.
ZUSATZANKER = {
    'europa': [(16, 51)],
    'amerika': [(-103, 23)],
    'eurasien-afrika': [(32, 19)],
    'ozeanien': [(144, -37)],
}


def ergaenzen():
    polar, _ = polar_projection(json.loads(COAST_FILE.read_text()), POLAR_RADIUS)
    for datei in sorted(OUT.glob('*.json')):
        familie = next((f for f in [*FAMILIES, 'westeros'] if datei.name.startswith(f+'-')), None)
        if not familie:
            continue
        text = datei.read_text()
        karte = json.loads(text)
        if any(v['art'] == 'GOLD' for v in karte['vorkommen']):
            continue
        radius = karte['hexagon']['radius']
        erweitert = datei.stem.endswith('-kontinental-erweitert')
        if familie == 'westeros':
            ziele = [(-.2 * radius, .18 * radius)]
            if erweitert:
                ziele.append((.08 * radius, -.38 * radius))
        else:
            _, gruppen, radien, daten = FAMILIES[familie]
            if familie == 'europa-regional':
                gruppen = ('europa',)
            faktor = radien[int(datei.stem[len(familie)+1])-1]
            proj = regional_projection(*daten)[0] if daten else polar
            anker = (ANKER, ZUSATZANKER) if erweitert else (ANKER,)
            ziele = [(x*faktor, y*faktor) for regionen in anker for g in gruppen for ort in regionen.get(g, [])
                     for x,y in [proj(*ort)]]
        frei = {tuple(sorted(v['position'].items())) for v in karte['landfelder']}
        frei -= {tuple(sorted(v['position'].items())) for v in karte['vorkommen']}
        kandidaten = [(p,x,y) for p,_,(x,y) in fields(radius) if tuple(sorted(p.items())) in frei]
        gold = []
        for x,y in ziele:
            feld = min(kandidaten, key=lambda a: (a[1]-x)**2 + (a[2]-y)**2)
            kandidaten.remove(feld)
            gold.append({'position': feld[0], 'art':'GOLD'})
        ende = text.rindex(']')
        prefix = text[:ende].rstrip()
        neu = prefix + ''.join(',\n    '+json.dumps(g) for g in gold) + text[len(prefix):]
        assert json.loads(neu)['vorkommen'] == karte['vorkommen'] + gold
        datei.write_text(neu)


if __name__ == '__main__':
    ergaenzen()
