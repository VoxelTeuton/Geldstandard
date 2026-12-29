"""Blender im Projektstamm mit -b --factory-startup -P tools/blender/kapitel_icons.py starten."""
from pathlib import Path
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
from rohstoff_icons import ASSETS, CONFIG, DRAWABLE, render

MODELLE = {
    'bohrinsel': 'wirtschaftseinheit_bohrinsel',
    'lastkraftwagen': 'katalog_lastkraftwagen',
    'rohstoff_gold': 'rohstoff_gold',
    **{name: 'katalog_' + name for name in (
        'bank', 'muenzpraeger', 'marktplatz', 'grossmarktplatz', 'steg', 'lagerhuette',
        'grube', 'segelboot', 'kutsche', 'ritter', 'pyromane', 'meteoritenkrater')},
}

CONFIG.update(size=384, samples=16, margin=1.07)
with tempfile.TemporaryDirectory() as tmp:
    for modell, icon in MODELLE.items():
        if '--' in sys.argv and modell not in sys.argv[sys.argv.index('--') + 1:]:
            continue
        CONFIG['margin'] = 1.30 if modell=='bohrinsel' else 1.07
        CONFIG['camera'] = (-3, -5, 2.5) if modell in ('lastkraftwagen', 'kutsche') else (3, -5, 3.5)
        if modell=='meteoritenkrater':
            CONFIG['camera'] = (-2, -5, 6)
        bild = Path(tmp) / (modell + '.png')
        render(ASSETS / 'glb' / (modell + '.glb'), bild)
        subprocess.run(['python3', '-c',
                        'import sys; from PIL import Image; Image.open(sys.argv[1]).save(sys.argv[2],lossless=True)',
                        str(bild), str(DRAWABLE / (icon + '.webp'))], check=True)
