"""NudgeBand case rev F: rev E (../../rev-e/case/case_rev_e.py) with a much stronger hook lip.

The printed rev E cover's hook lip (the bar at the antenna end that tucks under the shell before the screw goes in)
snapped off at its root. The cover prints wrist face down, so the lip stands upright with its layers stacked across
it, and between the cover rim (z 6.5) and the board's B face (z 7.2) it was only LIP_W = 0.95 mm thick: the
thinnest section sat exactly where the bending load is highest, and it breaks along a layer line.

Rev F (all other geometry is rev E's; the shell's slot follows the new lip automatically):
  - Lip 1.60 mm thick (rev E 1.25 above the board face, 0.95 below it) all the way down to the cover rim.
  - BUTTRESS: under the board edge, inside the lip, the cover is solid 1.75 mm in from the pocket edge from the rim
    up to 0.1 mm under the board's B face, with a 45 degree underside so it prints with no support. The B side of
    the board is clear there (antenna end; the nearest B part is TP502 at x 125.5). So the lip's root section is
    3.35 mm thick (rev E 0.95 + a 0.6 gusset) and the weakest section moves up to the board face, where it is 1.60
    mm thick with a shorter lever to the hook: about 4x the bending strength of rev E's root in the same print.
  - The lip wraps WRAP = 34 degrees round each corner (rev E 52): with the thicker lip, that keeps >= 0.8 mm of shell
    side wall outside the slot. The end wall outside the slot is 1.25 mm (rev E 1.6).
Hook height, overhang, clearances, swing and release are rev E's. The dock is unchanged.

SCREW (2026-11-30, user: all case screws become M2.5 hex head): M2.5 x 5 hex socket cap screw (ISO 4762 / DIN 912,
head Ø4.5 x 2.5, 2 mm hex key) from the wrist face into an M2.5 x 4 heat-set insert (Ø3.6 hole) in the shell boss.
Rev A to E used an M2 x 6 countersunk screw into an M2 x 3 insert. The head sits in a Ø5.0 counterbore 2.6 deep
(0.1 below flush); the boss is Ø6.2 (rev E Ø5.6, 1.3 mm wall round the insert) and starts at z 4.0 (rev E 3.5) so 1.25 mm of cover is left under the head; the
insert sits z 4.0 to 8.0 with a Ø2.2 tip relief to z 8.8 (1.4 mm of roof left over it).

usage (needs build123d): python case_rev_f.py OUT_DIR
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-e" / "case"))
import case_rev_e as E  # noqa: E402  (patches rev A, imports rev D as E.D)
from build123d import Color, Pos, export_step, export_stl  # noqa: E402

A, D = E.A, E.D
# M2.5 screw: set before any part is built (rev A's make_shell / make_cover read these at call time)
A.BOSS_Z0 = 4.0               # rev A-E 3.5
A.BOSS_R = 3.1                # rev A-E 2.8: 1.3 mm of boss round the Ø3.6 insert (cover keeps 1.2 mm end wall outside it)
A.INSERT_D, A.INSERT_DEPTH = 3.6, 4.0    # M2.5 x 4 heat-set insert (rev A-E: M2 x 3, Ø3.2)
SCREW_CLR_D = 2.8             # M2.5 clearance (ISO 273 medium 2.9; 2.8 prints to ~2.7-2.9)
HEAD_D, HEAD_DEPTH = 5.0, 2.6  # ISO 4762 M2.5 head Ø4.5 x 2.5 + 0.25 a side, 0.1 under flush
TIP_RELIEF = (2.2, 8.8)       # Ø, top z: room past the insert for a screw up to 1 mm longer
D.LIP_T = 1.60            # rev E 1.25 (above B.Cu), 0.95 (below)
D.WRAP = 34               # rev E 52
BUTTRESS = 1.75           # in from the board pocket edge, under the board edge
BUTTRESS_TOP = A.BOARD_B - 0.1
CHAMFER45 = BUTTRESS - (A.LIP_W - 0.95) - 0.65   # underside reaches the cover's inner wall (pocket - LEDGE - CLR)


def _lip_body():
    zs, zb, zt = A.Z_SKIRT, A.BOARD_B, D.TONGUE_TOP
    zh = zt - D.HOOK_FLAT - D.HOOK
    T, _off, _loft = D.LIP_T, D._off, D._loft
    s = (A.slab(_off(T), zs - 0.01, zh) + _loft(T, zh, T + D.HOOK, zh + D.HOOK)
         + A.slab(_off(T + D.HOOK), zh + D.HOOK, zt - D.TIP_CH) + _loft(T + D.HOOK, zt - D.TIP_CH, T + D.HOOK - D.TIP_CH, zt))
    s -= A.slab(A.POCKET, 0, 12)
    s -= _loft(0, zt - D.INNER_CH[1], D.INNER_CH[0], zt + 0.01)
    return s


def buttress():
    """solid under the board edge inside the lip, 45 degree underside (prints wrist face down, no support)"""
    zs, inner0 = A.Z_SKIRT, 0.65          # the cover's cavity wall is LEDGE 0.5 + CLR 0.15 inside the pocket edge
    z0 = zs - (BUTTRESS - inner0)         # 45 degrees from the cavity wall up to the full width at the rim
    keep = D._loft(-inner0, z0 - 0.01, -BUTTRESS, zs) + A.slab(D._off(-BUTTRESS), zs - 0.01, BUTTRESS_TOP + 1)
    (x1, y1), (x2, y2) = D.CORNER_C                 # the lip's window stops at the corner centres (x 101): reach past it
    region = D._window() + A.box(x1 - 1, x1 + BUTTRESS, y1, y2, 0, 12)
    return (A.slab(A.POCKET, z0, BUTTRESS_TOP) - keep) & region


def make_tongue():
    zs = A.Z_SKIRT
    gusset = A.slab(A.POCKET, zs - 0.01, zs + D.ROOT) - D._loft(-D.ROOT, zs - 0.02, 0, zs + D.ROOT + 0.01)
    return (_lip_body() & D._window()) + (gusset & D._window()) + buttress()


D._lip_body, D.make_tongue, D._SLOT = _lip_body, make_tongue, None
_shell_d, _cover_d = D.make_shell, D.make_cover


def make_shell():
    s = _shell_d()
    return s - A.cyl(*A.SCREW, TIP_RELIEF[0] / 2, A.BOSS_Z0 + A.INSERT_DEPTH - 0.1, TIP_RELIEF[1])


def make_cover():
    c = _cover_d()
    c -= A.cyl(*A.SCREW, SCREW_CLR_D / 2, -1, A.BOSS_Z0)
    c -= A.cyl(*A.SCREW, HEAD_D / 2, -1, HEAD_DEPTH)
    return c


E.make_shell = make_shell          # rev E's dev shell calls its own make_shell
make_dev_shell = E.make_dev_shell


def _v(x):
    return round(x.volume, 4) if x is not None else 0


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    shell, cover, dev = make_shell(), make_cover(), make_dev_shell()
    for part, name in ((shell, "shell"), (cover, "cover"), (dev, "dev shell")):
        assert len(part.solids()) == 1 and part.is_valid, f"{name}: {len(part.solids())} solids"
        bb = part.bounding_box()
        print(f"{name}: valid, volume {part.volume:.0f} mm3, bbox {[round(v, 2) for v in bb.min]} .. {[round(v, 2) for v in bb.max]}")
    cell, lra, board = E.cell_box(), E.lra_cyl(), D.board_box()
    for n, a in (("cell", cell), ("LRA", lra), ("board", board)):
        for m, b in (("shell", shell), ("cover", cover), ("dev shell", dev)):
            print(f"  {n} vs {m}: {_v(a & b)}")
    print("buttress vs board:", _v(buttress() & board), " buttress vs cell:", _v(buttress() & cell))
    print("shell vs cover:", _v(shell & cover), " dev shell vs cover:", _v(dev & cover))
    t = make_tongue()
    for m, s in (("shell", shell), ("dev shell", dev)):
        print(f"{m}: hook holds (tongue pulled 0.3 mm toward the wrist): {_v(s & (Pos(0, 0, -0.3) * t))} mm3 (> 0)")
    moving = cover + board
    for m, s in (("shell", shell), ("dev shell", dev)):
        worst = max(_v(s & D.swung(moving, d)) for d in (1, 2, 4, 6, 8, 10, 15, 20, 25, 30, 40, 50, 60))
        print(f"{m} swing check, worst overlap 1-60 deg:", worst)
    for deg in (10, 12, 15, 18, 20, 25, 30, 35, 40, 45, 50):
        if all((r := shell & (Pos(0, 0, -0.1 * i) * D.swung(t, deg))) is None or r.volume < 1e-4 for i in range(1, 31)):
            print(f"hook engages / releases with the cover tilted {deg} deg or more")
            break
    print(f"screw: cover under the head {A.BOSS_Z0 - 0.15 - HEAD_DEPTH:.2f} mm, insert z {A.BOSS_Z0} to "
          f"{A.BOSS_Z0 + A.INSERT_DEPTH}, M2.5 x 5 tip at z {HEAD_DEPTH + 5:.2f}, roof over the relief {A.TOP - TIP_RELIEF[1]:.2f} mm")
    print(f"end wall outside the slot: {A.CAV[0] - D.LIP_T - D.HOOK - D.CLR - A.X_A:.2f} mm; roof over the slot: "
          f"{A.TOP - D.TONGUE_TOP - D.CLR:.2f} mm")
    names = (("shell", shell, Color(0.20, 0.22, 0.25), "case shell rev F"),
             ("cover", cover, Color(0.85, 0.85, 0.82), "case wrist cover rev F"),
             ("dev-shell", dev, Color(0.95, 0.55, 0.10), "dev shell rev F (open, for probing)"))
    for name, part, col, label in names:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"nudgeband-case-rev-f-{name}.step"))
        export_stl(p, str(out / f"nudgeband-case-rev-f-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
