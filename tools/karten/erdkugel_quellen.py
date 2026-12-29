"""Vereinfacht Natural-Earth-Polygone für die offline erzeugten Erdkugeln."""
import json
from pathlib import Path
import sys

from shapely import make_valid, normalize, set_precision
from shapely.geometry import shape, mapping
from shapely.ops import unary_union


def extract(source):
    def features(name):
        for feature in json.loads((source / f'ne_10m_{name}.geojson').read_text())['features']:
            area = shape(feature['geometry'])
            # Unterhalb der Rasterauflösung sind einzelne kleine Flächen nicht sichtbar.
            if area.area >= .06 and area.bounds[3] > -60:
                yield feature['properties'], make_valid(area)

    zones = {'EIS': [], 'GEBIRGE': [], 'WUESTE': [], 'SUMPF': [], 'SEEN': []}
    for props, area in features('geography_regions_polys'):
        terrain = {'Desert': 'WUESTE', 'Range/mtn': 'GEBIRGE', 'Wetlands': 'SUMPF'}.get(props['FEATURECLA'])
        if props['NAME'] in ('PLATEAU OF TIBET', 'ALTIPLANO'):
            terrain = 'GEBIRGE'
        if terrain:
            zones[terrain].append(area)
    zones['EIS'] = [area for _, area in features('glaciated_areas')]
    zones['SEEN'] = [area for _, area in features('lakes')]
    data = {}
    for kind, areas in zones.items():
        union = unary_union(areas).simplify(.08)
        data[kind] = mapping(normalize(set_precision(union, .001)))
    target = Path(__file__).parent / 'quellen' / 'erdkugel-regionen.json'
    target.write_text(json.dumps(data, separators=(',', ':')) + '\n')


if __name__ == '__main__':
    extract(Path(sys.argv[1]))
