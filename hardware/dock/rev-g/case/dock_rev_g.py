"""NudgeBand dock rev G: dock rev E (../../rev-e/case/dock_rev_e.py) plus a SECOND PAIR OF MAGNETS at the spring-pin end.

Why (2026-12-09 test): resting on the dock by its own weight the band's VIN/GND contacts didn't touch; pressing that
end gave "charging" at once. The four spring pins (x 131.5) sat 11 to 19 mm past the only two magnets (x 112.5 and
120.5), so their ~45 g each levered the pin end up until the contact force was close to zero, and the VIN/GND pair
(whichever side ends up a hair higher) lost contact.
Rev F adds two Ø4 x 1.5 mm magnet pockets at x 137.0, y 101.5 and 113.5 (KiCad coordinates), just past the pins,
matching the new pair in band case rev I. The pins now sit between the magnet pairs, so the band is pulled flat onto
them instead of being levered off. Same pocket as the other two: Ø4.3 from below, 0.24 mm skin, glued in.
Also (user, 2026-12-09): the band seat (recess floor) is ONE 0.08 mm LAYER LOWER, so the band sits 0.08 mm deeper and
the dock pins press 0.48 mm instead of 0.40. All four magnet pockets end 0.08 lower too, keeping their 0.24 mm skin.
Nothing else changes (screws, inserts, PCB, pins are rev E's).
usage (needs build123d): python dock_rev_g.py OUT_DIR"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
END_MAG_XY = ((137.0, 101.5), (137.0, 113.5))           # = band case rev I END_MAG_XY

src = (HERE.parents[1] / "rev-e" / "case" / "dock_rev_e.py").read_text()
anchor = "C, case, A = D.C, D.case, D.A\n"
assert src.count(anchor) == 1
src = src.replace(anchor, anchor + "case.MAG_XY = tuple(case.MAG_XY) + END_MAG_XY   # rev G: second magnet pair at the pin end\n")
SEAT_DROP = 0.08                                        # one 0.08 mm layer
main = 'if __name__ == "__main__":'
assert src.count(main) == 1
src = src.replace(main, """_make_top_e = make_top
C.MAG_SKIN = 0.24 + SEAT_DROP       # pockets end 0.08 lower (z -0.32), so with the seat 0.08 lower the skin stays 0.24


def make_top():
    # rev G: the band seat (recess floor) one 0.08 mm layer lower, so the band sits 0.08 lower and the dock pins
    # press 0.48 mm instead of 0.40
    from build123d import Kind, offset
    return _make_top_e() - case.slab(offset(A.BAND, C.REC_CLR, kind=Kind.ARC), -SEAT_DROP, 0.01)


""" + main)
src = src.replace("wakeband-dock-rev-e-", "nudgeband-dock-rev-g-").replace("dock rev E", "dock rev G")
g = {"__name__": "__main__", "__file__": __file__, "END_MAG_XY": END_MAG_XY, "SEAT_DROP": SEAT_DROP}
exec(compile(src, str(HERE / "dock_rev_e_as_g.py"), "exec"), g)
