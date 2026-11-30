"""NudgeBand case rev G: rev F (../../rev-f/case/case_rev_f.py) with the hook lip made as a SEPARATE LATCH BAR
that prints on its side, so its layers run across the bending load instead of along it.

Rev F's lip is part of the wrist cover, and the cover has to print wrist face down (its 0.2 mm magnet skins can't
stand vertical), so the lip always grows layer on layer, upright. Rev G moves the hook to its own small part:

  LATCH BAR: a straight bar the length of the antenna end's straight edge (BAR_L along y), with rev F's hook lip on
  top (1.6 mm thick, same hook, same top chamfers), a stem that drops into the cover's end wall, and a FOOT that
  points outward under the cover's rim. It's a plain profile (x, z) extruded along y, so it prints STANDING ON ITS
  END: every layer is the whole profile, the bending load runs along the layers, and there's nothing to support.
  COVER: rev F's cover without the lip; a pocket in the antenna end wall takes the bar's stem and foot. To fit it:
  drop the bar straight down into the pocket (FOOT_SLIDE mm inward of its final place), then slide it outward so
  the foot tucks under the rim. The board, dropped in next, sits against the lip's inner face, so the bar can't
  slide back; the closed case holds the board. A dot of CA on the stem is optional.
  The rim over the foot has a 45 degree underside, so the cover still prints wrist face down with no support.
  SHELL: rev F's shell with the slot cut for the straight lip (no corner wraps), grown by CLR and swept along the
  swing as before. Screw (M2.5), magnets, pin windows, LED windows, outline: rev F's. The dock is unchanged.

usage (needs build123d): python case_rev_g.py OUT_DIR
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-f" / "case"))
import case_rev_f as F  # noqa: E402  (rev E + rev F's lip numbers and M2.5 screw)
from build123d import Color, Pos, Rot, export_step, export_stl  # noqa: E402

A, D, E = F.A, F.D, F.E
(_, Y_A), (_, Y_B) = D.CORNER_C        # straight part of the antenna end: y 101.0 to 114.0
BAR_END_CLR = 0.15
BAR_Y = (Y_A + BAR_END_CLR, Y_B - BAR_END_CLR)          # 12.7 mm long
FIT = 0.12                              # bar in its cover pocket, every side
FOOT = 0.9                              # foot reaches this far outward under the rim
FOOT_SLIDE = FOOT + 0.05                # bar drops in this far inward of its place, then slides out
Z_BOT = 4.0                             # bar bottom (cover under the pocket: 4.0 - FIT)
STEM_IN = A.CAV[0] + 0.55               # stem's inner face under the rim (100.4)


def bar_profile(dx=0.0):
    """latch bar section in the xz plane (design frame), final place; dx shifts it inward"""
    xo, xi = A.CAV[0] - D.LIP_T, A.CAV[0]                 # lip outer / inner face (98.25 / 99.85)
    zt = D.TONGUE_TOP                                     # 8.8
    zh = zt - D.HOOK_FLAT - D.HOOK                        # 7.8, hook underside starts
    xf = xo - FOOT
    top_but = F.BUTTRESS_TOP                              # 7.1, 0.1 mm under the board
    pts = [(xf, Z_BOT), (STEM_IN, Z_BOT), (STEM_IN, top_but), (xi, top_but),
           (xi, zt - D.INNER_CH[1]), (xi - D.INNER_CH[0], zt),
           (xo - D.HOOK + D.TIP_CH, zt), (xo - D.HOOK, zt - D.TIP_CH), (xo - D.HOOK, zt - D.HOOK_FLAT),
           (xo, zh), (xo, Z_BOT + 0.4 + FOOT), (xf, Z_BOT + 0.4)]
    return [(x + dx, z) for x, z in pts]


def make_bar():
    return D.prism(bar_profile(), *BAR_Y)


def bar_pocket():
    """the bar's room in the cover: its place and its drop-in place (FOOT_SLIDE inward), joined, grown by FIT"""
    y0, y1 = BAR_Y
    p = None
    for dx in (0.0, FOOT_SLIDE / 2, FOOT_SLIDE):
        q = D.prism(bar_profile(dx), y0, y1, grow=FIT)
        p = q if p is None else p + q
    # open straight up over the drop-in place (the hook mustn't catch the rim on the way down)
    p += A.box(A.CAV[0] - D.LIP_T - D.HOOK - FIT + FOOT_SLIDE, STEM_IN + FOOT_SLIDE + FIT, y0 - FIT, y1 + FIT,
               Z_BOT, 12)
    return p


def _lip_body():
    """the part of the bar above the cover rim: what the shell's slot is cut for"""
    return make_bar() & A.box(90, 110, 90, 120, A.Z_SKIRT, 12)


def _window(extra=0.0):
    return A.box(80, 110, Y_A - 0.3 - extra * 0.05, Y_B + 0.3 + extra * 0.05, 0, 12)


D._lip_body, D._window, D._SLOT = _lip_body, _window, None


def make_cover():
    c = A.make_cover()                                     # rev A..E cover body, no lip
    c -= A.cyl(*A.SCREW, F.SCREW_CLR_D / 2, -1, A.BOSS_Z0)
    c -= A.cyl(*A.SCREW, F.HEAD_D / 2, -1, F.HEAD_DEPTH)
    return c - bar_pocket()


make_shell, make_dev_shell = F.make_shell, F.make_dev_shell   # both build on D.make_slot, now cut for the bar
_v = F._v


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    shell, cover, dev, bar = make_shell(), make_cover(), make_dev_shell(), make_bar()
    for part, name in ((shell, "shell"), (cover, "cover"), (dev, "dev shell"), (bar, "latch bar")):
        assert len(part.solids()) == 1 and part.is_valid, f"{name}: {len(part.solids())} solids"
        bb = part.bounding_box()
        print(f"{name}: valid, volume {part.volume:.1f} mm3, bbox {[round(v, 2) for v in bb.min]} .. {[round(v, 2) for v in bb.max]}")
    cell, lra, board = E.cell_box(), E.lra_cyl(), D.board_box()
    for n, a in (("cell", cell), ("LRA", lra), ("board", board), ("bar", bar)):
        for m, b in (("shell", shell), ("cover", cover), ("dev shell", dev)):
            print(f"  {n} vs {m}: {_v(a & b)}")
    print("bar vs board:", _v(bar & board), " bar vs cell:", _v(bar & cell))
    print("shell vs cover:", _v(shell & cover))
    # fitting: the bar drops in at its drop-in place, slides out; locked by the board
    print("bar at drop-in place vs cover:", _v(Pos(FOOT_SLIDE, 0, 0) * bar & cover))
    print("bar dropping in (lowered from 3 mm above) vs cover:",
          max(_v(Pos(FOOT_SLIDE, 0, h) * bar & cover) for h in (0.5, 1, 2, 3)))
    print("bar lifted 0.3 mm in its place vs cover (foot under the rim holds it):", _v(Pos(0, 0, 0.3) * bar & cover), "(> 0)")
    print("bar slid 0.4 mm back inward vs board (board locks it):", _v(Pos(0.4, 0, 0) * bar & board), "(> 0)")
    for m, s in (("shell", shell), ("dev shell", dev)):
        print(f"{m}: hook holds (bar pulled 0.3 mm toward the wrist): {_v(s & (Pos(0, 0, -0.3) * bar))} mm3 (> 0)")
    moving = cover + bar + board
    for m, s in (("shell", shell), ("dev shell", dev)):
        worst = max(_v(s & D.swung(moving, d)) for d in (1, 2, 4, 6, 8, 10, 15, 20, 25, 30, 40, 50, 60))
        print(f"{m} swing check, worst overlap 1-60 deg:", worst)
    for deg in (10, 12, 15, 18, 20, 25, 30, 35, 40, 45, 50):
        if all((r := shell & (Pos(0, 0, -0.1 * i) * D.swung(bar, deg))) is None or r.volume < 1e-4 for i in range(1, 31)):
            print(f"hook engages / releases with the cover tilted {deg} deg or more")
            break
    xo = A.CAV[0] - D.LIP_T
    print(f"cover outer wall beside the foot: {xo - FOOT - FIT - A.X_A:.2f} mm; rim over the foot at its thinnest "
          f"{A.Z_SKIRT - (Z_BOT + 0.4 + FOOT + FIT):.2f} mm (45 deg underside)")
    names = (("shell", shell, Color(0.20, 0.22, 0.25), "case shell rev G"),
             ("cover", cover, Color(0.85, 0.85, 0.82), "case wrist cover rev G"),
             ("dev-shell", dev, Color(0.95, 0.55, 0.10), "dev shell rev G (open, for probing)"),
             ("latch-bar", bar, Color(0.30, 0.45, 0.80), "latch bar rev G (in place)"))
    for name, part, col, label in names:
        p = A.to_step_frame(part); p.label, p.color = label, col
        export_step(p, str(out / f"nudgeband-case-rev-g-{name}.step"))
        export_stl(p, str(out / f"nudgeband-case-rev-g-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    # the bar as it prints: standing on its end, profile on the bed (layers = the profile)
    bb = bar.bounding_box()
    stand = Rot(-90, 0, 0) * Pos(-bb.center().X, -bb.min.Y, -bb.center().Z) * bar
    sb = stand.bounding_box()
    stand = Pos(0, 0, -sb.min.Z) * stand
    sb = stand.bounding_box()
    print(f"latch bar print pose: {sb.size.X:.2f} x {sb.size.Y:.2f} footprint, {sb.size.Z:.2f} tall")
    export_stl(stand, str(out / "nudgeband-case-rev-g-latch-bar-PRINT-standing.stl"), tolerance=0.01, angular_tolerance=0.1)
