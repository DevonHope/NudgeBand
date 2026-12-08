"""Writes the tilted band cover used by the 'close the band' picture: r/cover-tilt.stl (band wrist cover rev H with
its latch bar, hooked in at the antenna end, 25 deg open). The dock rev E top needs no tilt (it lies straight on and
is screwed down). Needs build123d. usage: python tilt.py"""
import os
import sys
H = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../hardware'))
os.makedirs('r', exist_ok=True)
sys.path.insert(0, f'{H}/band/rev-h/case')
import case_rev_h as band  # noqa: E402
from build123d import export_stl  # noqa: E402
moving = band.make_cover() + band.make_bar()
export_stl(band.A.to_step_frame(band.D.swung(moving, 25)), 'r/cover-tilt.stl', tolerance=0.02, angular_tolerance=0.2)
print('r/cover-tilt.stl')
