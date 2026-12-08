"""Writes the stand-in models for the soldering-jig pictures into r/ (KiCad x/y, z up as on the bench: the jig as
printed, pins standing in it, the board / carrier panel lying top side down on them). Needs build123d.
usage: python jigs.py"""
import os
import sys
H = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../hardware'))
sys.path.insert(0, f'{H}/jigs')
import pin_jigs as J  # noqa: E402
from build123d import export_stl  # noqa: E402

os.makedirs('r', exist_ok=True)


def out(shape, name, dz=0.0):
    from build123d import Pos
    export_stl(Pos(0, 0, dz) * shape, f'r/{name}.stl', tolerance=0.02, angular_tolerance=0.2)


band, dock = J.make_band_jig(), J.make_dock_jig()
out(band, 'jig-band'); out(dock, 'jig-dock')
bp = dp = None
for x in J.BAND_COLS:
    for y in J.BAND_PIN_Y:
        p = J.pin_model(x, y, J.A_BAND); bp = p if bp is None else bp + p
for y in J.DOCK_PIN_Y:
    p = J.pin_model(J.DOCK_PIN_X, y, J.A_DOCK); dp = p if dp is None else dp + p
out(bp, 'jig-band-pins'); out(dp, 'jig-dock-pins')
# carrier panel: frame with six 2.2 x 15.1 carriers in 2 mm slots (tabs left out), 0.6 mm holes
x0, x1, y0, y1 = J.BAND_PANEL
panel = J.box(x0, x1, y0, y1, J.GROW, J.GROW + 1.6)
for cx0, cx1, cy0, cy1 in J.BAND_CARRIERS:
    panel -= J.box(cx0 - 2.0, cx1 + 2.0, cy0 - 2.0, cy1 + 2.0, 0, 3) - J.box(cx0, cx1, cy0, cy1, 0, 3)
for x in J.BAND_COLS:
    for y in J.BAND_PIN_Y:
        panel -= J.cyl(x, y, 0.6, 0, 3)
out(panel, 'jig-panel'); out(panel, 'jig-panel-up', 8.0)
db = J.dock_parts_board()
out(db, 'jig-dock-board'); out(db, 'jig-dock-board-up', 10.0)
print('jig models written')
