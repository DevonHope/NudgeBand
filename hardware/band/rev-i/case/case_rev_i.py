"""NudgeBand case rev I: rev H (../../rev-h/case/case_rev_h.py) with MORE ROOM FOR THE CELL, from a taller case.

Printed rev H: the cell was still too thick, so the board stood on the cell instead of resting on the cover's ledges
round its edge. Rev I keeps the Ø4 x 1.5 band magnets (cell bottom still z 1.70) and moves the board up 0.5 mm:
  rev H: cell 1.70..6.75, B.Cu (split) 7.20, 0.45 mm room over the cell, case top 10.20
  rev I: cell 1.70..6.75, B.Cu (split) 7.70, 0.95 mm room over the cell, case top 10.70
BAND SPRING PINS: Mill-Max 0906-3-15-20-75-14-11-0 (A = 5.51 mm), one size up from rev H's 0906-2 (A = 5.00).
The 0.51 mm longer pin bridges the extra 0.5 mm, so the contact carrier stays where it was (underside z 1.0), the pin
tails stay at z 0.85 and the dock pins meet them as before (dock rev G adds the end magnets and a 0.08 mm lower seat, so its 0906-4 pins press 0.48 mm). Band pin
compression 0.41 mm (rev H 0.40). Same Ø, flange and tail as the 0906-2, so the carrier PCB and its holes are unchanged.
PIN HOLES (from the user's hole gauge, 2026-12-08: a Ø1.5 printed hole is the best fit on the Ø1.07 plunger, so
holes are modelled about 0.43 mm over their part): checked, no change needed. Round each band pin the carrier
pocket is 2.4 wide (flange 1.83 + 0.43 = 2.26), and the pin windows narrow to 2.0 at the tail (plunger 1.07 + 0.43 =
1.5).
MOTOR: the pedestal the motor is glued to and the locating lip round it are 0.5 mm lower than rev H (pedestal top
z 3.00, lip top 4.35), so the motor space is 3.75 mm tall for the 3.32 mm motor: its top is 1.38 mm under the board.
Everything else (outline, magnets, pin windows, latch bar profile, screw, inserts) follows rev H; the
shell, latch bar and the cover's walls / lip simply sit 0.5 mm higher above the board.

usage (needs build123d): python case_rev_i.py OUT_DIR
"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
BAND = HERE.parents[1]

# rev E is the module that patches rev A's numbers: load it with rev I's room over the cell and longer band pins,
# then rev F / G / H on top of it
RAISE = 0.5
_src = (BAND / "rev-e" / "case" / "case_rev_e.py").read_text()
for old, new in (
        ('"CELL_MAX, FOAM, GAP = 5.0, 0.5, 0.2": "CELL_MAX, FOAM, GAP = 5.05, 0.7, 0.45',
         '"SP_A, SP_TAIL, SP_STROKE = 5.00, 1.75, 1.40": "SP_A, SP_TAIL, SP_STROKE = 5.51, 1.75, 1.40   # rev I: 0906-3",\n'
         '    "LRA_C, LRA_R, LRA_H = (128.75, 107.5), 4.0, 3.25": "LRA_C, LRA_R, LRA_H = (128.75, 107.5), 4.0, 3.75   # rev I: motor space 3.75 tall (motor 3.32): pedestal and its lip 0.5 lower",\n'
         '    "CELL_MAX, FOAM, GAP = 5.0, 0.5, 0.2": "CELL_MAX, FOAM, GAP = 5.05, 0.7, 0.95'),
        ("abs(A.BOARD_B - 7.20) < 1e-9", "abs(A.BOARD_B - 7.70) < 1e-9")):
    assert _src.count(old) == 1, old
    _src = _src.replace(old, new)
_path = BAND / "rev-e" / "case" / "case_rev_e.py"
_spec = importlib.util.spec_from_loader("case_rev_e", loader=None, origin=str(_path))
E = importlib.util.module_from_spec(_spec)
E.__file__ = str(_path)
sys.modules["case_rev_e"] = E
exec(compile(_src, str(_path), "exec"), E.__dict__)

for r in ("rev-f", "rev-g", "rev-h"):
    sys.path.insert(0, str(BAND / r / "case"))
import case_rev_h as H  # noqa: E402
from build123d import Color, Pos, Rot, export_step, export_stl  # noqa: E402

A, D, G = H.A, H.D, H.G
assert abs(A.MAG_T - 1.5) < 1e-9 and abs(A.BOARD_B - 7.70) < 1e-9 and A.SP_A == 5.51, (A.MAG_T, A.BOARD_B)
make_shell, make_dev_shell, make_bar = H.make_shell, H.make_dev_shell, H.make_bar

# END MAGNETS (2026-12-09): on the dock the four spring pins (x 131.5) sat 11 to 19 mm beyond the two magnets (x 112.5,
# 120.5), so they levered the pin end up until the contact force was nearly zero, and the VIN/GND pair lost contact at
# rest. A second pair of the same Ø4 x 1.5 magnets past the pins (x 137.0, either side of the screw) holds that end
# down. Shafts Ø4.3 from the 0.2 mm skin up through the solid end block (open at its top, z 7.0, under the shell):
# drop each magnet in, a drop of CA glue on top. Dock rev G has the matching pockets.
END_MAG_XY = ((137.0, 101.5), (137.0, 113.5))


def end_magnet_shafts():
    c = None
    for x, y in END_MAG_XY:
        s = A.cyl(x, y, A.MAG_POCKET_D / 2, A.MAG_SKIN, A.BOARD_B + 0.5)
        c = s if c is None else c + s
    return c


def make_cover():
    return H.make_cover() - end_magnet_shafts()


def end_magnets():
    m = None
    for x, y in END_MAG_XY:
        s = A.cyl(x, y, A.MAG_D / 2, A.MAG_SKIN + 0.02, A.MAG_SKIN + 0.02 + A.MAG_T)
        m = s if m is None else m + s
    return m

_v = H._v

if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    shell, cover, dev, bar = make_shell(), make_cover(), make_dev_shell(), make_bar()
    for part, name in ((shell, "shell"), (cover, "cover"), (dev, "dev shell"), (bar, "latch bar")):
        assert len(part.solids()) == 1 and part.is_valid, f"{name}: {len(part.solids())} solids"
        bb = part.bounding_box()
        print(f"{name}: valid, volume {part.volume:.1f} mm3, bbox {[round(v, 2) for v in bb.min]} .. {[round(v, 2) for v in bb.max]}")
    cell, lra, board = E.cell_box(), E.lra_cyl(), D.board_box()
    cb = cell.bounding_box()
    print(f"stack: magnet tops {A.MAG_SKIN + A.MAG_T:.2f}, cell {cb.min.Z:.2f}..{cb.max.Z:.2f}, B.Cu {A.BOARD_B:.2f} "
          f"(room {A.BOARD_B - cb.max.Z:.2f}), floor {A.FLOOR:.2f}, top {A.TOP:.2f}")
    for n, a in (("cell", cell), ("LRA", lra), ("board", board), ("bar", bar)):
        print(f"  {n} vs cover {_v(a & cover)}  vs shell {_v(a & shell)}")
    em = end_magnets()
    print(f"end magnets vs cover {_v(em & cover)} vs shell {_v(em & shell)} vs board {_v(em & board)}; "
          f"shaft top z {A.BOARD_B + 0.5:.2f}")
    print("shell over the shaft tops (caps the magnets):", _v(end_magnet_shafts() & shell) > 0)
    fat = A.box(*A.CELL_ENV, cb.min.Z, cb.min.Z + 5.85)
    print(f"  5.85 mm cell (0.8 over the measured 5.05) vs board: {_v(fat & board)}  vs cover {_v(fat & cover)}  vs shell {_v(fat & shell)}")
    print(f"motor pedestal top {A.PART_FACE - A.LRA_H:.2f}; 3.32 mm motor top {A.PART_FACE - A.LRA_H + 3.32:.2f}, {A.BOARD_B - (A.PART_FACE - A.LRA_H + 3.32):.2f} under B.Cu")
    tail = A.CARRIER_Z + A.CARRIER_T - A.SP_TAIL
    print(f"band pins: compression {A.CARRIER_Z + A.CARRIER_T + A.SP_A - A.BOARD_B:.2f}; tails z {tail:.2f} (rev H same)")
    names = (("shell", shell, Color(0.20, 0.22, 0.25), "case shell rev I"),
             ("cover", cover, Color(0.85, 0.85, 0.82), "case wrist cover rev I"),
             ("dev-shell", dev, Color(0.95, 0.55, 0.10), "dev shell rev I (open, for probing)"),
             ("latch-bar", bar, Color(0.30, 0.45, 0.80), "latch bar rev I (in place)"))
    for name, part, col, label in names:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"nudgeband-case-rev-i-{name}.step"))
        export_stl(p, str(out / f"nudgeband-case-rev-i-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    bb = bar.bounding_box()
    stand = Rot(-90, 0, 0) * Pos(-bb.center().X, -bb.min.Y, -bb.center().Z) * bar
    stand = Pos(0, 0, -stand.bounding_box().min.Z) * stand
    export_stl(stand, str(out / "nudgeband-case-rev-i-latch-bar-PRINT-standing.stl"), tolerance=0.01, angular_tolerance=0.1)
