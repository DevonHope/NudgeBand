"""NudgeBand charger rev A case: dock rev G's case (../../../dock/rev-g/case) turned into a charging pad.

The charger board has the dock board's outline, mounting, USB-C and LED positions (it is built from the dock rev C
board), so the tray is dock rev E/G's, unchanged, and the top plate is dock rev G's with these changes:
  - NO SPRING PINS: the four plunger bores and the slots over the pin barrels are filled.
  - MAGNETS: only the end pair at x 137.0 (y 101.5 / 113.5), matching band case rev I/J. The two under-cell pockets
    (x 112.5 / 120.5) are gone: they sit inside the coil, where metal heats up and detunes the link.
  - COIL POCKET under the band seat, open from below: Ø19.4, for the Würth 760308101214 transmitter coil (Ø19 x
    0.8 mm, 26 µH) with a 0.2 mm Würth 354005 ferrite disc under it. 0.6 mm of plastic between the coil and the band.
    Centred under the band's receiver coil (band x 115.4, y 107.5; the dock frame is the band's frame).
  - COIL LEAD CHANNEL in the plate underside from the coil's edge to the coil pads TP5/TP6 (x 137.6).
Same band seat (rev G: one 0.08 mm layer lower), screws (2 x M2.5 x 6 socket cap into M2.5 x 4 heat-set inserts),
LED skins and strap channels as dock rev G. Prints the same way (plate underside down, tray floor down, no supports).
usage (needs build123d): python charger_case_rev_a.py OUT_DIR"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
DOCK = HERE.parents[2] / "dock"
END_MAG_XY = ((137.0, 101.5), (137.0, 113.5))           # = band case rev I/J END_MAG_XY
SEAT_DROP = 0.08                                        # dock rev G: band seat one 0.08 mm layer lower

# dock rev E as a module, with only the end magnets
_src = (DOCK / "rev-e" / "case" / "dock_rev_e.py").read_text()
_anchor = "C, case, A = D.C, D.case, D.A\n"
assert _src.count(_anchor) == 1
_src = _src.replace(_anchor, _anchor + "case.MAG_XY = END_MAG_XY   # charger: end magnets only\n")
_path = DOCK / "rev-e" / "case" / "dock_rev_e.py"
E = importlib.util.module_from_spec(importlib.util.spec_from_loader("dock_rev_e_charger", loader=None, origin=str(_path)))
E.__file__ = str(_path)
E.END_MAG_XY = END_MAG_XY
exec(compile(_src, str(_path), "exec"), E.__dict__)
from build123d import Color, Kind, export_step, export_stl, offset  # noqa: E402

C, case, A = E.C, E.case, E.A
C.MAG_SKIN = 0.24 + SEAT_DROP                           # as dock rev G: skin stays 0.24 with the lower seat
SEAT_Z = -SEAT_DROP
COIL_C = (115.4, 107.5)
COIL_D, COIL_T, FERRITE_T = 19.0, 0.8, 0.2
POCKET_D = 19.4
SKIN = 0.6                                              # plastic between the coil and the band
COIL_TOP = SEAT_Z - SKIN
LEAD_Y, LEAD_W, LEAD_D = 110.2, 2.0, 0.8                # lead channel centre y, width, depth into the plate underside
LEAD_X = (COIL_C[0] + COIL_D / 2 - 0.5, 136.5)
TP_XY = ((137.6, 108.0), (137.6, 112.4))                # coil pads on the charger board


def make_top():
    t = E.make_top()
    t -= case.slab(offset(A.BAND, C.REC_CLR, kind=Kind.ARC), SEAT_Z, 0.01)            # rev G seat drop
    # fill the spring-pin bores and the slots over the pin barrels (below the seat)
    fill = case.box(case.SP_X - 1.5, case.SP_X + 1.5, case.SP_Y[0] - 1.5, case.SP_Y[-1] + 1.5, C.PLATE_Z0, SEAT_Z)
    t += fill
    t -= case.cyl(*COIL_C, POCKET_D / 2, C.PLATE_Z0 - 1, COIL_TOP)                     # coil + ferrite, from below
    t -= case.box(*LEAD_X, LEAD_Y - LEAD_W / 2, LEAD_Y + LEAD_W / 2, C.PLATE_Z0 - 1, C.PLATE_Z0 + LEAD_D)
    return t


def coil_parts():
    coil = case.cyl(*COIL_C, COIL_D / 2, COIL_TOP - COIL_T - 0.01, COIL_TOP - 0.01)
    fer = case.cyl(*COIL_C, (COIL_D + 0.3) / 2, COIL_TOP - COIL_T - FERRITE_T - 0.02, COIL_TOP - COIL_T - 0.02)
    return coil, fer


def band_rev_j_cover():
    """band case rev J cover, seated in the recess (built in a separate process: the band and dock case modules
    both load a module named case_rev_a with different numbers)"""
    import subprocess
    import tempfile
    from build123d import Pos, import_brep
    jdir = HERE.parents[2] / "band" / "rev-j" / "case"
    f = Path(tempfile.mkdtemp()) / "cover.brep"
    code = ("import sys; sys.path.insert(0, %r); import case_rev_j as J; from build123d import export_brep; "
            "export_brep(J.make_cover(), %r); print(J.FLOOR_UNDER_COIL, J.COIL_T)") % (str(jdir), str(f))
    floor, t = map(float, subprocess.check_output([sys.executable, "-c", code], text=True).split()[-2:])
    return Pos(0, 0, SEAT_Z) * import_brep(str(f)), floor, t


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    top, tray = make_top(), E.make_tray()
    pcb, _pins, mags = C.make_inside()
    screws, inserts = E.make_hardware()
    coil, fer = coil_parts()
    for name, s in (("top", top), ("tray", tray)):
        bb = s.bounding_box()
        print(f"{name}: solids {len(s.solids())} valid {s.is_valid} volume {s.volume:.0f} mm3 "
              f"bbox {[round(v, 2) for v in bb.min]} {[round(v, 2) for v in bb.max]}")
    v = lambda a, b: round((a & b).volume, 4) if (a & b) is not None else 0  # noqa: E731
    print("top vs tray", v(top, tray))
    for n, a in (("coil", coil), ("ferrite", fer), ("magnets", mags), ("screws", screws), ("inserts", inserts)):
        print(f"  {n}: vs top {v(a, top)}  vs tray {v(a, tray)}  vs pcb {v(a, pcb)}")
    print(f"coil z {COIL_TOP - COIL_T:.2f}..{COIL_TOP:.2f}, ferrite bottom {COIL_TOP - COIL_T - FERRITE_T:.2f}, "
          f"plate underside {C.PLATE_Z0:.2f}, PCB top {A.PCB_TOP:.2f} (room for parts under the plate {C.PLATE_Z0 - A.PCB_TOP:.2f})")
    cov, j_floor, j_coil_t = band_rev_j_cover()
    print("band rev J cover (seated) vs top:", v(cov, top))
    band_coil_mid = SEAT_Z + j_floor + j_coil_t / 2
    print(f"coil centre spacing (pad to band): {band_coil_mid - (COIL_TOP - COIL_T / 2):.2f} mm")
    for name, s, col in (("top", top, Color(0.92, 0.92, 0.9)), ("tray", tray, Color(0.35, 0.36, 0.38))):
        p = C.out_frame(s); p.label, p.color = f"charger rev A {name}", col
        export_step(p, str(out / f"nudgeband-charger-rev-a-{name}.step"))
        export_stl(p, str(out / f"nudgeband-charger-rev-a-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    for name, s, col in (("magnets", mags, Color(0.6, 0.6, 0.65)), ("coil-ferrite", coil + fer, Color(0.8, 0.5, 0.2)),
                         ("screws-inserts", screws + inserts, Color(0.2, 0.2, 0.22))):
        p = C.out_frame(s); p.label, p.color = f"charger rev A {name}", col
        export_step(p, str(out / f"nudgeband-charger-rev-a-{name}.step"))
