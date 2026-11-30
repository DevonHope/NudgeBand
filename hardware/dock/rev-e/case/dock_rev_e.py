"""NudgeBand dock rev E: the rev D dock (../../rev-d/case/dock_rev_d.py) with the hook lip and the printed snap clip
replaced by two M2.5 hex socket screws into heat-set inserts.

Rev D held the plate with a hook lip at the back-left and a printed snap clip at the back-right. The clip's hook
overlapped its post by only 0.35 mm, about the size of normal FDM tolerances, so printed parts came out loose.
Rev E uses a standard bolted joint that clamps the plate down instead of relying on printed springs or pins:
  - two M2.5 x 8 hex socket countersunk (flat head, 90 deg, head about Ø4.7) screws go down through the plate's two back corners,
    flush with the top, into M2.5 x 4 brass heat-set inserts in the tray's solid end blocks. The countersinks also
    centre the plate, so the spring-pin plungers line up with their bores;
  - the plate is only 3.25 mm thick, too thin for an insert or a captive nut under the screw (the band recess leaves
    2.05 mm), so the threads go in the tray, where the end blocks are 6.2 mm deep;
  - the tray's right end block grows 1.4 mm inward over the back corner (beside the PCB, 0.2 mm clear of its edge)
    so the right insert has at least 1 mm of wall all round.
Everything else (outline, recess, magnets, spring-pin bores, LED skins and sight holes, strap channels, feet) is
rev D's. Both parts still print with no supports (plate underside down, tray floor down).
usage (needs build123d): python dock_rev_e.py OUT_DIR"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-d" / "case"))
import dock_rev_d as D  # noqa: E402  (applies rev D's settings to rev C: no pins, Ø4.3 magnet pockets, 17.7 strap)
from build123d import Align, Color, Cone, Pos, export_step, export_stl  # noqa: E402

C, case, A, DOCK = D.C, D.case, D.A, D.DOCK
Z0 = C.PLATE_Z0                                   # joint plane, -2.05
TOP_Z = C.TOP                                     # 1.2
CH_EDGE = case.YC + C.STRAP_W / 2                 # back wall of the strap channels, y 116.35

# ------------------------------------------------------------------ screws and inserts
# Both in the back strip, outside the band recess (y > 117.85) and the strap channels: left at rev C's back-left pin,
# right as far out as the corner allows, so the countersinks keep >= 1.3 mm to the outline round.
SCREWS = ((94.5, 121.1), (143.0, 121.1))
SCREW_D, SCREW_L = 2.5, 8.0                       # M2.5 x 8 hex socket countersunk (ISO 10642 style), length incl. head
CSK_D = 5.0                                       # 90 deg countersink, flush with the top (head about Ø4.7 x 1.5)
PLATE_HOLE_D = 2.8                                # clearance (ISO 273 medium 2.9; FDM holes print ~0.1 small)
INSERT_HOLE_D, INSERT_L = 3.6, 4.0                # M2.5 x 4 heat-set insert (hole per the maker's sheet; same as band rev F)
INSERT_HOLE_DEPTH = INSERT_L + 0.9                # room below the insert for displaced plastic and the screw tip
RIGHT_BLOCK_X0 = C.PCB[1] + 0.2                   # right end block grows inward to 140.2 behind the channel
RIGHT_BLOCK_Y = (CH_EDGE + 0.6, DOCK[3])


def make_top():
    t = C.make_top()
    for x, y in SCREWS:
        t -= case.cyl(x, y, PLATE_HOLE_D / 2, Z0 - 1, TOP_Z + 1)
        r0 = PLATE_HOLE_D / 2
        h = CSK_D / 2 - r0                       # 90 deg cone from Ø2.8 up to Ø5.0 at the top face
        t -= Pos(x, y, TOP_Z - h) * Cone(r0, CSK_D / 2 + 0.5, h + 0.5, align=(Align.CENTER, Align.CENTER, Align.MIN))
    return t


def make_tray():
    t = C.make_tray()
    for x, y in A.LEDS:                           # rev D's status-LED sight holes through the back wall
        t -= C.ycyl(x, D.LED_HOLE_Z, D.LED_HOLE_D / 2, y, DOCK[3] + 1)
    cav = C.case.slab(C.outline(C.WALL - 0.01), C.TRAY_Z0 + C.FLOOR_T - 0.01, Z0)
    t += cav & case.box(RIGHT_BLOCK_X0, DOCK[1], RIGHT_BLOCK_Y[0], RIGHT_BLOCK_Y[1], C.TRAY_Z0, Z0)
    for x, y in SCREWS:
        t -= case.cyl(x, y, INSERT_HOLE_D / 2, Z0 - INSERT_HOLE_DEPTH, Z0 + 1)
    return t


def make_hardware():
    """screws (head flush in the countersink) and inserts (top 0.1 below the joint face)"""
    scr = ins = None
    for x, y in SCREWS:
        h = 1.1                                  # 90 deg head, Ø4.7 at the top
        s = Pos(x, y, TOP_Z - h) * Cone(1.25, 2.35, h, align=(Align.CENTER, Align.CENTER, Align.MIN))
        s += case.cyl(x, y, SCREW_D / 2 - 0.01, TOP_Z - SCREW_L, TOP_Z - h + 0.01)
        i = case.cyl(x, y, INSERT_HOLE_D / 2 - 0.01, Z0 - 0.1 - INSERT_L, Z0 - 0.1) - case.cyl(x, y, SCREW_D / 2, Z0 - 6, Z0 + 1)
        scr = s if scr is None else scr + s
        ins = i if ins is None else ins + i
    return scr, ins


def min_walls():
    """smallest wall: countersink to the outline (top face) and insert hole to the outline / tray cavity"""
    res = {}
    cl, cr = (DOCK[0] + C.DOCK_R, DOCK[3] - C.DOCK_R), (DOCK[1] - C.DOCK_R, DOCK[3] - C.DOCK_R)
    for (x, y), (cx, cy), side in zip(SCREWS, (cl, cr), ("left", "right")):
        d = C.DOCK_R - ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
        cav = (C.END_BLOCK[0] - x) if side == "left" else (x - RIGHT_BLOCK_X0)
        res[side] = dict(csk_to_outline=round(d - CSK_D / 2, 2), insert_to_outline=round(d - INSERT_HOLE_D / 2, 2),
                         insert_to_cavity=round(cav - INSERT_HOLE_D / 2, 2),
                         insert_to_channel=round(y - INSERT_HOLE_D / 2 - CH_EDGE, 2),
                         insert_floor=round(Z0 - INSERT_HOLE_DEPTH - C.TRAY_Z0, 2))
    return res


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    top, tray = make_top(), make_tray()
    pcb, pins, mags = C.make_inside()
    screws, inserts = make_hardware()
    ok = True
    for name, s in (("top", top), ("tray", tray)):
        good = len(s.solids()) == 1 and s.is_valid
        ok &= good
        bb = s.bounding_box()
        print(f"{name}: solids {len(s.solids())} valid {s.is_valid} volume {s.volume:.0f} mm3 "
              f"bbox {[round(v, 2) for v in bb.min]} {[round(v, 2) for v in bb.max]}")
    r = top & tray
    print("top vs tray overlap (closed):", round(r.volume if r is not None else 0, 4))
    cover = case.make_cover()
    hits = []
    for n, a in (("pcb envelope", pcb), ("spring pins", pins), ("magnets", mags), ("screws", screws), ("inserts", inserts)):
        for m, b in (("top", top), ("tray", tray), ("band cover", cover)):
            if m == "band cover" and n == "pcb envelope":
                continue
            v = a & b
            v = v.volume if v is not None else 0
            if v > 1e-4:
                hits.append((n, m, round(v, 4)))
    for n, a in (("screws", screws), ("inserts", inserts)):
        v = a & (pcb + pins + mags)
        v = v.volume if v is not None else 0
        if v > 1e-4:
            hits.append((n, "pcb/pins/magnets", round(v, 4)))
    print(f"clash check (closed, with screws and inserts): {len(hits)} overlaps", hits)
    tip = TOP_Z - SCREW_L
    print(f"screw tip z {tip:.2f}; insert z {Z0 - 0.1 - INSERT_L:.2f} to {Z0 - 0.1:.2f}, thread engaged "
          f"{min(Z0 - 0.1 - tip, INSERT_L):.2f} mm; insert hole bottom z {Z0 - INSERT_HOLE_DEPTH:.2f} (tip clearance "
          f"{tip - (Z0 - INSERT_HOLE_DEPTH):.2f})")
    print("walls:", min_walls())
    for name, s, col in (("top", top, Color(0.92, 0.92, 0.9)), ("tray", tray, Color(0.35, 0.36, 0.38))):
        p = C.out_frame(s); p.label, p.color = f"dock rev E {name}", col
        export_step(p, str(out / f"wakeband-dock-rev-e-{name}.step"))
        export_stl(p, str(out / f"wakeband-dock-rev-e-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    for name, s, col in (("magnets", mags, Color(0.6, 0.6, 0.65)), ("spring-pins", pins, Color(0.85, 0.68, 0.3)),
                         ("screws-inserts", screws + inserts, Color(0.2, 0.2, 0.22)),
                         ("strap-standin", C.strap_standin(), Color(0.2, 0.25, 0.35))):
        p = C.out_frame(s); p.label, p.color = f"dock rev E {name}", col
        export_step(p, str(out / f"wakeband-dock-rev-e-{name}.step"))
    sys.exit(0 if ok and not hits else 1)
