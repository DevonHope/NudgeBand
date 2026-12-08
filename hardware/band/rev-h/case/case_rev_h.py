"""NudgeBand case rev H: rev G (../../rev-g/case/case_rev_g.py) with WIDER PIN WINDOWS in the wrist cover.

The windows are the openings in the wrist face where the dock's four spring-pin plungers reach up to the band's pin
tails. Only the case changes: the band PCB and the contact carrier (and their pin holes) are rev G's, unchanged.

  rev E..G: one cone per pin, Ø2.6 at the wrist face narrowing to Ø1.6 at the carrier (z 1.0); each pair merged
            only near the face.
  rev H:    one tapered SLOT per pin pair, 3.4 mm wide at the wrist face narrowing to 2.0 mm at the carrier, running
            the length of the pair (2.2 mm pitch). Walls 35 degrees off vertical, so the cover still prints wrist
            face down with no support. Around the Ø1.07 plunger at the tail that is 0.57 mm of room each way
            (rev G 0.34), so with the band up to 0.15 mm off-centre in the dock's recess the plunger never touches
            the window wall on its way to the tail, and the slot leaves no thin web between the two pins of a pair.
The carrier still sits on the floor step all round each slot (0.1 mm each side at the pins, full width between the
pairs and at both ends), so its glue face is almost all kept. Everything else (shell, latch bar, screw, magnets,
LED windows, outline) is rev G's; the dock is unchanged.

usage (needs build123d): python case_rev_h.py OUT_DIR
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-g" / "case"))
import case_rev_g as G  # noqa: E402  (rev F + the separate latch bar)
from build123d import Color, Pos, Rot, SlotCenterToCenter, export_step, export_stl, loft  # noqa: E402

A, D, E, F = G.A, G.D, G.E, G.F
SLOT_W0, SLOT_W1 = 3.4, 2.0          # slot width at the wrist face / at the carrier underside (rev G cones 2.6 / 1.6)
PAIRS = ((A.SP_Y[0], A.SP_Y[1]), (A.SP_Y[2], A.SP_Y[3]))


def _slot_face(ya, yb, w, z):
    return Pos(A.SP_X, (ya + yb) / 2, z) * SlotCenterToCenter(yb - ya, w, rotation=90)


def window_cutter():
    cz = A.CARRIER_Z
    c = None
    for ya, yb in PAIRS:
        s = loft([_slot_face(ya, yb, SLOT_W0 + 0.02 * (SLOT_W0 - SLOT_W1), -0.02), _slot_face(ya, yb, SLOT_W1, cz)])
        s += loft([_slot_face(ya, yb, SLOT_W1, cz - 0.01), _slot_face(ya, yb, SLOT_W1, cz + 0.3)])
        c = s if c is None else c + s
    return c


def make_cover():
    return G.make_cover() - window_cutter()


make_shell, make_dev_shell, make_bar = G.make_shell, G.make_dev_shell, G.make_bar
_v = F._v


def window_width(z):
    return SLOT_W0 + (SLOT_W1 - SLOT_W0) * min(max(z, 0), A.CARRIER_Z) / A.CARRIER_Z


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    shell, cover, dev, bar = make_shell(), make_cover(), make_dev_shell(), make_bar()
    cover_g = G.make_cover()
    for part, name in ((shell, "shell"), (cover, "cover"), (dev, "dev shell"), (bar, "latch bar")):
        assert len(part.solids()) == 1 and part.is_valid, f"{name}: {len(part.solids())} solids"
        bb = part.bounding_box()
        print(f"{name}: valid, volume {part.volume:.1f} mm3, bbox {[round(v, 2) for v in bb.min]} .. {[round(v, 2) for v in bb.max]}")
    print(f"cover material removed vs rev G: {cover_g.volume - cover.volume:.2f} mm3")
    cell, lra, board = E.cell_box(), E.lra_cyl(), D.board_box()
    carrier = A.carrier_box() if hasattr(A, "carrier_box") else None
    for n, a in (("cell", cell), ("LRA", lra), ("board", board), ("bar", bar)):
        print(f"  {n} vs cover: rev H {_v(a & cover)}  (rev G {_v(a & cover_g)})")
    # carrier seat: area of the floor step under the carrier that is left
    cx0, cx1, cy0, cy1 = A.CARRIER
    under = A.box(cx0, cx1, cy0, cy1, A.CARRIER_Z - 0.05, A.CARRIER_Z)
    left_h, left_g = _v(under & cover) / 0.05, _v(under & cover_g) / 0.05
    print(f"carrier seat on the floor step: rev H {left_h:.1f} mm2, rev G {left_g:.1f} mm2 of {(cx1 - cx0) * (cy1 - cy0):.1f}")
    # dock plunger room (dock rev C/D/E pins, unchanged; band tails at z 0.85)
    tail = A.CARRIER_Z + A.CARRIER_T - A.SP_TAIL
    w = window_width(tail)
    print(f"window width at the tail (z {tail:.2f}): {w:.2f} mm; room round the Ø1.07 plunger {(w - 1.07) / 2:.2f} mm each side "
          f"(rev G {(2.6 + (1.6 - 2.6) * tail / 1.0 - 1.07) / 2:.2f})")
    for dx, dy in ((0, 0), (0.15, 0.15), (-0.15, -0.15), (0.3, 0), (-0.3, 0)):
        pl = None
        for y in A.SP_Y:
            p = A.cyl(A.SP_X + dx, y + dy, 1.07 / 2, -1.0, tail)
            pl = p if pl is None else pl + p
        print(f"  dock plungers with the band {dx:+.2f}/{dy:+.2f} mm off-centre vs cover: rev H {_v(pl & cover)}, rev G {_v(pl & cover_g)}")
    # nearest other features to the slots at the wrist face
    print(f"slot x span at the face {A.SP_X - SLOT_W0 / 2:.2f}..{A.SP_X + SLOT_W0 / 2:.2f}; screw head counterbore from "
          f"x {A.SCREW[0] - F.HEAD_D / 2:.2f}: wall {A.SCREW[0] - F.HEAD_D / 2 - A.SP_X - SLOT_W0 / 2:.2f} mm")
    names = (("shell", shell, Color(0.20, 0.22, 0.25), "case shell rev H"),
             ("cover", cover, Color(0.85, 0.85, 0.82), "case wrist cover rev H"),
             ("dev-shell", dev, Color(0.95, 0.55, 0.10), "dev shell rev H (open, for probing)"),
             ("latch-bar", bar, Color(0.30, 0.45, 0.80), "latch bar rev H (in place)"))
    for name, part, col, label in names:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"nudgeband-case-rev-h-{name}.step"))
        export_stl(p, str(out / f"nudgeband-case-rev-h-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    bb = bar.bounding_box()
    stand = Rot(-90, 0, 0) * Pos(-bb.center().X, -bb.min.Y, -bb.center().Z) * bar
    stand = Pos(0, 0, -stand.bounding_box().min.Z) * stand
    export_stl(stand, str(out / "nudgeband-case-rev-h-latch-bar-PRINT-standing.stl"), tolerance=0.01, angular_tolerance=0.1)
