"""NudgeBand case rev J: rev I (../../rev-i/case/case_rev_i.py) with room for the inductive charging receiver.

Only the wrist cover changes. Shell, latch bar and dev shell are rev I's, exported again under rev J names.
  - The two under-cell magnets go (metal inside the coil heats up and detunes it). Their pockets are filled.
  - COIL RECESS: Ø15.5 x 1.2 mm at (115.4, 107.5), floor 0.5 mm thick. It takes the Würth 760308101219 coil
    (Ø15 x 0.6 mm, +/-0.25) plus a Ø15.3 x 0.2 mm Würth 354005 ferrite disc and tape; the stack is about 0.85 mm
    (1.1 mm with a coil at the top of its tolerance), so it fits under the cell's underside at z 1.70 with 0.09 mm to spare at worst.
  - CELL REST: two 0.7 x 8 mm ribs at the cell's ends, top z 1.70, so the cell still sits at rev I's height on
    plastic, not on the coil. The cell's height and the case's height (10.7 mm) don't change.
  - RECEIVER POCKET: the 5.4 x 8.4 mm add-on board (../receiver) lies parts up in a 0.4 mm deep pocket in the cover
    floor at the antenna end, band x 100.7-106.1, y 100.7-109.1, clear of the antenna keep-out (y > 109.1). The
    cell end stop is cut back to x 106.15 there (it still holds the cell's end beside the pocket, y > 109.3).
  - The two output wires lie on the cell (0.95 mm room under the board) to TP801/TP802 on the board's B side.
  - The end magnets at x 137 (rev I) stay and hold the band on the dock and the charger pad.

usage (needs build123d): python case_rev_j.py OUT_DIR
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-i" / "case"))
import case_rev_i as I  # noqa: E402
from build123d import Color, Pos, Rot, export_step, export_stl  # noqa: E402

A, E, D = I.A, I.E, I.D
_v = I._v

COIL_C = (115.4, 107.5)
COIL_D, COIL_T, COIL_TOL = 15.0, 0.6, 0.25
RECESS_D = 15.5
FLOOR_UNDER_COIL = 0.5
CELL_Z = A.MAG_SKIN + A.MAG_T                    # 1.70, cell underside (rev I: on the magnets)
FERRITE_D, FERRITE_T, TAPE_T = 15.3, 0.2, 0.05
RX_X, RX_Y, RX_T, RX_PARTS = (100.7, 106.1), (100.7, 109.1), 0.8, 0.8
RX_POCKET = 0.4                                  # pocket depth in the floor; board rests at z FLOOR - RX_POCKET
RX_CLEAR = 0.1                                   # pocket clearance round the board
STOP_X = 106.15                                  # cell end stop cut back to here over the pocket's y range
RIBS = ((106.9, 107.6), (123.25, 123.95))       # cell rest ribs (x ranges), y 103.5..111.5


def make_cover():
    c = I.make_cover()
    # fill the two under-cell magnet pockets up to the floor
    for x, y in A.MAG_XY:
        c = c + A.cyl(x, y, A.MAG_POCKET_D / 2 + 0.05, A.MAG_SKIN - 0.05, A.FLOOR)
    # coil recess
    c = c - A.cyl(*COIL_C, RECESS_D / 2, FLOOR_UNDER_COIL, CELL_Z + 0.01)
    # cell rest ribs
    for x0, x1 in RIBS:
        c = c + A.box(x0, x1, 103.5, 111.5, A.FLOOR - 0.05, CELL_Z)
    # receiver: cut back the end stop above the floor, then the pocket in the floor
    c = c - A.box(RX_X[0] - RX_CLEAR - 0.2, STOP_X, RX_Y[0] - RX_CLEAR, RX_Y[1] + RX_CLEAR + 0.1, A.FLOOR, A.BOARD_B - 0.3)
    c = c - A.box(RX_X[0] - RX_CLEAR, RX_X[1] + RX_CLEAR, RX_Y[0] - RX_CLEAR, RX_Y[1] + RX_CLEAR, A.FLOOR - RX_POCKET, A.FLOOR + 0.01)
    return c


def coil(t=COIL_T):
    return A.cyl(*COIL_C, COIL_D / 2, FLOOR_UNDER_COIL + 0.01, FLOOR_UNDER_COIL + 0.01 + t)


def ferrite(t=COIL_T):
    z = FLOOR_UNDER_COIL + 0.01 + t + TAPE_T
    return A.cyl(*COIL_C, FERRITE_D / 2, z, z + FERRITE_T)


def receiver():
    z = A.FLOOR - RX_POCKET + 0.01
    b = A.box(*RX_X, *RX_Y, z, z + RX_T)
    return b + A.box(RX_X[0] + 0.3, RX_X[1] - 0.3, RX_Y[0] + 0.3, RX_Y[1] - 0.3, z + RX_T, z + RX_T + RX_PARTS)


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    shell, cover, dev, bar = I.make_shell(), make_cover(), I.make_dev_shell(), I.make_bar()
    for part, name in ((shell, "shell"), (cover, "cover"), (dev, "dev shell"), (bar, "latch bar")):
        assert len(part.solids()) == 1 and part.is_valid, f"{name}: {len(part.solids())} solids"
        bb = part.bounding_box()
        print(f"{name}: valid, volume {part.volume:.1f} mm3, bbox {[round(v, 2) for v in bb.min]} .. {[round(v, 2) for v in bb.max]}")
    cell, lra, board = E.cell_box(), E.lra_cyl(), D.board_box()
    print(f"cell underside z {cell.bounding_box().min.Z:.2f} (rev I 1.70), B.Cu {A.BOARD_B:.2f}, top {A.TOP:.2f}")
    for n, a in (("cell", cell), ("LRA", lra), ("board", board), ("bar", bar)):
        print(f"  {n} vs cover {_v(a & cover)}  vs shell {_v(a & shell)}")
    for label, t in (("nominal", COIL_T), ("thickest (+0.25)", COIL_T + COIL_TOL)):
        stack = coil(t) + ferrite(t)
        top = ferrite(t).bounding_box().max.Z
        print(f"coil {label}: stack top z {top:.2f}, under the cell by {CELL_Z - top:.2f}; vs cover {_v(stack & cover)}, vs cell {_v(stack & cell)}")
    rx = receiver(); rb = rx.bounding_box()
    print(f"receiver z {rb.min.Z:.2f}..{rb.max.Z:.2f}: vs cover {_v(rx & cover)}, vs cell {_v(rx & cell)}, vs board {_v(rx & board)}")
    rib = A.box(RIBS[0][0], RIBS[0][1], 103.5, 111.5, CELL_Z - 0.02, CELL_Z)
    print("cell rests on the ribs:", _v(rib & cover) > 0)
    names = (("shell", shell, Color(0.20, 0.22, 0.25), "case shell rev J (= rev I)"),
             ("cover", cover, Color(0.85, 0.85, 0.82), "case wrist cover rev J"),
             ("dev-shell", dev, Color(0.95, 0.55, 0.10), "dev shell rev J (= rev I)"),
             ("latch-bar", bar, Color(0.30, 0.45, 0.80), "latch bar rev J (= rev I)"))
    for name, part, col, label in names:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"nudgeband-case-rev-j-{name}.step"))
        export_stl(p, str(out / f"nudgeband-case-rev-j-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    fit = [(coil(), "receiver coil", Color(0.8, 0.5, 0.2)), (ferrite(), "ferrite disc", Color(0.15, 0.15, 0.15)),
           (rx, "receiver board", Color(0.1, 0.5, 0.2))]
    for part, label, col in fit:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"fit-{label.replace(' ', '-')}.step"))
    bb = bar.bounding_box()
    stand = Rot(-90, 0, 0) * Pos(-bb.center().X, -bb.min.Y, -bb.center().Z) * bar
    stand = Pos(0, 0, -stand.bounding_box().min.Z) * stand
    export_stl(stand, str(out / "nudgeband-case-rev-j-latch-bar-PRINT-standing.stl"), tolerance=0.01, angular_tolerance=0.1)
