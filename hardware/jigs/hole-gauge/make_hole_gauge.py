"""Thin hole-size test plate for the pogo-pin jigs (Mill-Max 0906: plunger 1.07, body 1.50, knurl 1.63, flange 1.83).
Print it with the same printer, filament and layer height as the jigs, push a pin into each hole, and use the smallest
number that takes each part loosely. Then set PIN_FIT in ../pin_jigs.py.
Row A: single holes 1.10 to 2.40 in 0.1 steps (labels engraved, 0.1 step).
Row B: the same sizes as pairs at the real 2.2 mm pin pitch, to see whether the web between them survives.
Usage: python3 make_hole_gauge.py [outdir]"""
import sys
from pathlib import Path
from build123d import Pos, Box, Cylinder, Text, extrude, Align, export_stl, export_step, chamfer, Axis

T = 1.2                     # plate thickness: 15 layers at 0.08 mm
SIZES = [round(1.1 + 0.1 * i, 2) for i in range(14)]   # 1.1 .. 2.4
STEP = 4.0                  # hole centre spacing along the row
PITCH = 2.2                 # real pin pitch inside a pair (row B)
ENGRAVE = 0.4

def cyl(x, y, d):
    return Pos(x, y, -1) * Cylinder(d / 2, T + 2, align=(Align.CENTER, Align.CENTER, Align.MIN))

def label(s, x, y, h=1.8):
    t = Text(s, font_size=h, align=(Align.CENTER, Align.CENTER))
    return Pos(x, y, T - ENGRAVE) * extrude(t, ENGRAVE + 0.1)

def make():
    n = len(SIZES)
    w = n * STEP + 4
    x0 = -w / 2 + 2 + STEP / 2
    p = Pos(0, 0, 0) * Box(w, 18.5, T, align=(Align.CENTER, Align.CENTER, Align.MIN))
    p = chamfer(p.edges().group_by(Axis.Z)[0], 0.3)
    for i, d in enumerate(SIZES):
        x = x0 + i * STEP
        p -= label(f"{int(round(d * 10))}", x, 6.9)        # "11" = 1.1 mm ... "24" = 2.4 mm
        p -= cyl(x, 3.6, d)                                  # row A: single
        p -= cyl(x, -2.6, d) + cyl(x, -2.6 - PITCH, d)       # row B: pair at 2.2 pitch (y)
    p -= label("A", -w / 2 + 1.0, 3.6, 1.5)
    p -= label("B", -w / 2 + 1.0, -3.7, 1.5)
    return p

if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    g = make()
    assert len(g.solids()) == 1 and g.is_valid
    bb = g.bounding_box()
    print(f"hole gauge: {bb.size.X:.1f} x {bb.size.Y:.1f} x {bb.size.Z:.2f} mm, {len(SIZES)} sizes")
    export_stl(g, str(out / "nudgeband-pin-hole-gauge.stl"))
    export_step(g, str(out / "nudgeband-pin-hole-gauge.step"))
