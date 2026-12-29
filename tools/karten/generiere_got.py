"""GoT-Fankarten aus gemeinsamen Küsten. Herkunft und Lizenz in quellen/README.md."""
from collections import defaultdict
from dataclasses import dataclass
import cmath
import json
import math

from shapely import contains_xy, prepare
from shapely.affinity import affine_transform, translate
from shapely.geometry import LineString, Polygon, box, mapping
from shapely.ops import unary_union

from generiere_erdkarten import SOURCE, projected_parts, rasterize, regional_projection
from generiere_kugel import coasts, sphere, write_sphere
from generiere_vorlagen import NAMES, OUT, TITLES, WINTERLAND, fields, westeros_ice
from kuestenraster import corner_rings, offshore_oil

# Die Fan-Geometrie endet an geraden Blatträndern. Freie Ergänzungen in ihren
# lokalen Koordinaten schließen die Konturen und lassen das Jademeer offen.
EXTENSIONS = {
    'Westeros': WINTERLAND.exterior.coords,
    'Essos': [(91,4),(96,9),(104,7),(109,12),(118,10),(120,5),(132,7),
              (136,2),(145,0),(141,-7),(146,-14),(139,-16),(137,-21),
              (139,-29),(132,-34),(128,-28),(126,-20),(118,-17),(113,-21),
              (106,-19),(99,-23),(93,-22),(91,-29)],
    'Sothoryos': [(54,-41),(58,-44),(54,-48),(60,-51),(61,-57),(70,-61),
                  (75,-59),(82,-64),(88,-58),(87,-52),(93,-47),(90,-41),(74,-39)],
    'Ulthos': [(121,-41),(127,-39),(133,-43),(139,-40),(146,-46),(143,-53),
               (135,-52),(130,-58),(125,-54),(124,-48),(118,-45)],
}
ISLANDS = {'Insel': [(48,35), (12,-24), (98,-31), (117,-28)]}
OFFSHORE = [(6,26), (24,1), (32,-8), (56,-18), (65,-32), (106,-20), (126,-41)]
RESOURCES = {
    'GOLD': [(8,6), (44,7), (69,-16), (84,-49), (127,-13)],
    'KOHLE': [(15,29), (18,3), (40,10), (56,-9), (89,-14), (120,4), (77,-50), (131,-46)],
    'EISENERZ': [(10,24), (12,9), (21,-8), (33,11), (63,-8), (83,-20), (104,2), (143,-12), (66,-47)],
    'ROHOEL': [(18,25), (14,-2), (31,6), (59,2), (75,-15), (99,-6), (131,0), (82,-48)],
}


def geography():
    data = defaultdict(list)
    for group, rings in json.loads((SOURCE / 'got-welt.json').read_text()):
        data[group].append(Polygon(rings[0], rings[1:]))
    for group, outline in EXTENSIONS.items():
        data[group].append(Polygon(outline))
    # Groß-Moraq und Leng
    data['Insel'] += [Polygon([(94,-30),(98,-27),(102,-29),(101,-34),(96,-35)]),
                      Polygon([(116,-24),(120,-26),(118,-33),(115,-30)])]
    coast = []
    for group in [*EXTENSIONS, 'Insel']:
        shape = unary_union(data[group])
        # Breitere Meerenge vor Qarth auch bei nur 5120 Kugelfeldern.
        if group == 'Sothoryos':
            shape = translate(shape, yoff=-5)
        for p in getattr(shape, 'geoms', [shape]):
            coast.append((group, mapping(p)['coordinates']))

    data['mountain'] += [LineString(path).buffer(width) for width, path in [
        (2, [(88,4),(89,-8),(85,-21)]), (2.6, [(135,4),(130,-12),(135,-27)]),
        (2, [(65,-44),(74,-48),(82,-58)])]]
    data['forest'] += [Polygon([(50,-36),(94,-37),(95,-62),(76,-54),(60,-61)]),
                       Polygon([(116,-37),(148,-39),(142,-50),(129,-55),(121,-49)]),
                       LineString([(104,-20),(110,-13),(116,-15)]).buffer(4),
                       LineString([(118,11),(121,5),(128,4)]).buffer(3),
                       LineString([(69,7),(76,4)]).buffer(2), box(10,-29,15,-21)]
    data['desert'] += [box(8,-12,25,-7),
                       Polygon([(93,0),(103,4),(113,-1),(109,-5),(99,-9),(96,-5)])]
    data['swamp'] += [LineString([(60,-46),(65,-41)]).buffer(2), LineString([(117,-19),(120,-15)]).buffer(2)]
    zones = [(kind, unary_union(data[key])) for kind, key in
             [('GEBIRGE','mountain'), ('SUMPF','swamp'), ('WALD','forest'), ('WUESTE','desert')]]
    for _, area in zones:
        prepare(area)

    def terrain(x, y):
        if westeros_ice(x, y):
            return 'EIS'
        return next((kind for kind, area in zones if contains_xy(area, x, y)), 'EBENE')

    return coast, terrain


# Eigene Spielkoordinaten, kein kanonisches Gradnetz.
def globe(x, y):
    # Den erweiterten Norden bis knapp vor den Pol einpassen.
    return (x - 71) * 2, 25 + y * 1.16 if y <= 20 else 48.2 + (y - 20) * .96


def local(lon, lat):
    return lon / 2 + 71, (lat - 25) / 1.16 if lat <= 48.2 else 20 + (lat - 48.2) / .96


WORLD = regional_projection(66, -4, 1, 126)
POLAR_EXTENT = 160


@dataclass(frozen=True)
class Placement:
    """Ein fester Drehwinkel pro Landmasse, derselbe Maßstab für alle."""
    origin: complex
    rotation: complex

    def forward(self, x, y):
        point = (complex(x, y) - self.origin).conjugate() * self.rotation / POLAR_EXTENT
        return point.real, point.imag

    def inverse(self, x, y):
        point = self.origin + (complex(x, y) * POLAR_EXTENT / self.rotation).conjugate()
        return point.real, point.imag

    def project_polygon(self, polygon):
        scale = self.rotation / POLAR_EXTENT
        a, b = scale.real, scale.imag
        return affine_transform(polygon, [a, b, b, -a, *self.forward(0, 0)])


# Lokaler Bezugspunkt am Nordpol und Ausrichtung der jeweiligen Nordachse.
PLACEMENTS = {
    'Westeros': Placement(12+54j, cmath.rect(1, math.radians(100))),
    'Essos': Placement(86+56j, 1),
    'Sothoryos': Placement(74+58j, cmath.rect(1, math.radians(30))),
    'Ulthos': Placement(132+41j, cmath.rect(1, math.radians(-98))),
}


def island_region(x, y):
    if x < 28:
        return 'Westeros'
    if y < -35:
        return 'Ulthos' if x > 110 else 'Sothoryos'
    return 'Essos'


def polar(x, y):
    # Anker für Inseln, Meeröl und die Landbrücke in Westeros.
    return PLACEMENTS[island_region(x, y)].forward(x, y)


def polar_parts(coast):
    parts = []
    for group, rings in coast:
        shape = Polygon(rings[0], rings[1:])
        region = island_region(shape.centroid.x, shape.centroid.y) if group == 'Insel' else group
        placement = PLACEMENTS[region]
        parts.append((group, placement.project_polygon(shape), placement))
    parts.sort(key=lambda entry: (-entry[1].area, entry[1].bounds))
    return [(group, shape) for group, shape, _ in parts], [p.inverse for _, _, p in parts]


def deposits(terrain, positions, rings, extended=False):
    # Lehm an Ecken mit Wald und einem weiteren Acker. So bleiben die drei
    # Gründungsbetriebe auch nach der Unterteilung des Kugelnetzes erreichbar.
    clay = set()
    for ring in rings:
        types = [terrain.get(i) for i in ring]
        if 'WALD' in types and types.count('EBENE') >= 2:
            clay.update(i for i in ring if terrain.get(i) == 'EBENE')
    minerals = {}

    def place(kind, anchors, candidates):
        for point in anchors:
            i = min(candidates - minerals.keys(), key=lambda i: (math.dist(point, positions[i]), i))
            minerals[i] = kind

    place('LEHM', [(14,28),(22,28),(11,17),(15,5),(20,-1),(44,3),(51,6),(72,2),
                   (75,-53),(85,-52),(104,-13),(116,-11),(120,3),(128,4),(133,-50)], clay)
    land = {i for i in terrain if terrain[i] != 'EIS'}
    for kind, anchors in RESOURCES.items():
        place(kind, anchors, land)
    if extended:
        place('GOLD', [(17,24), (115,5), (133,-48)], land)
    return minerals


def generate_sphere(coast, terrain):
    faces, geo = sphere()
    outlines = [(key, [[globe(x, y) for x, y in ring] for ring in rings]) for key, rings in coast]
    land, ocean = coasts(faces, geo, outlines, (179, 0),
                         islands=[globe(*p) for p in ISLANDS['Insel']])
    stars = defaultdict(list)
    for i, face in enumerate(faces):
        for v in face:
            stars[v].append(i)
    positions = [local(*point) for point in geo]
    ground = {i: terrain(*positions[i]) for i in land}
    minerals = deposits(ground, positions, stars.values())
    for point in OFFSHORE:
        i = min(ocean - minerals.keys(), key=lambda i: (math.dist(point, positions[i]), i))
        minerals[i] = 'WASSEROEL'
    write_sphere('kugel-got', 'GoT · Kugelglobus – Bekannte Welt', ground, minerals)


def generate_flat(coast, terrain, family, title, radii):
    north = family == 'got-nordpol'
    groups = [*EXTENSIONS, 'Insel']
    if north:
        forward = polar
        parts, inverses = polar_parts(coast)
    else:
        forward, inverse = WORLD
        parts = projected_parts(coast, groups, forward, False)
        inverses = [inverse] * len(parts)
    for index, radius in enumerate(radii):
        grid = list(fields(radius))
        land, points, _ = rasterize(parts, grid, radius, groups, forward, [], north,
                                    islands=ISLANDS, continents=EXTENSIONS,
                                    bridges={'Westeros': [(10,45), (22,-9)]})
        positions = {i: inverses[tag](points[i].x, points[i].y) for i, tag in land.items()}
        ground = {i: terrain(*positions[i]) for i in land}
        minerals = deposits(ground, positions, corner_rings(grid)[0], index == 5)
        minerals.update(offshore_oil(grid, land, forward, radius, OFFSHORE))
        stem = f'{family}-{index+1}-{NAMES[index]}'
        header = dict(formatVersion=5, id='vorlage-'+stem, name=f'{title} – {TITLES[index]}',
                      hexagon=dict(radius=radius), ausrichtung=dict(modus='NORDPOL' if north else 'FEST'))
        with (OUT / f'{stem}.json').open('w', encoding='utf-8') as file:
            file.write(json.dumps(header, ensure_ascii=False)[:-1])
            for group, key, values in [('landfelder','gelaende',ground), ('vorkommen','art',minerals)]:
                file.write(f',\n"{group}":[\n')
                file.write(',\n'.join(json.dumps({'position': grid[i][0], key: values[i]}, separators=(',', ':'))
                                     for i in sorted(values)))
                file.write(']')
            file.write('}\n')
        print(stem, len(land), len(minerals), flush=True)


if __name__ == '__main__':
    coast, terrain = geography()
    generate_sphere(coast, terrain)
    generate_flat(coast, terrain, 'got-welt', 'GoT · Weltkarte',
                  [35, 42, 49, 56, 63, 109])
    generate_flat(coast, terrain, 'got-nordpol', 'GoT · Nordpol',
                  [45, 53, 62, 71, 80, 138])
