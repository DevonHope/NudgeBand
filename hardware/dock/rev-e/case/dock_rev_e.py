"""NudgeBand dock rev E: the rev D dock (../../rev-d/case/dock_rev_d.py) with the hook lip and the printed snap clip
replaced by two M2.5 hex socket cap screws into heat-set inserts, on diagonally opposite corners.

Rev D held the plate with a hook lip at the back-left and a printed snap clip at the back-right. The clip's hook
overlapped its post by only 0.35 mm, about the size of normal FDM tolerances, so printed parts came out loose.
Rev E uses a standard bolted joint that clamps the plate down instead of relying on printed springs or pins:
  - two ISO 4762 M2.5 x 6 hex socket cap screws go down through the plate at the back-left and front-right corners,
    their heads sunk 0.3 mm below the top in Ø5.2 x 2.8 mm counterbored wells, into M2.5 x 4 brass heat-set inserts
    in solid parts of the tray;
  - to make room for proper wells (1.2 mm of plate under each head) the plate's top rises 0.8 mm (TOP 1.2 -> 2.0; the
    band still sits on the same recess floor at z 0, the recess is just 0.8 mm deeper), and the dock grows 5.5 mm at
    the front (USB-C side unchanged) so the front-right screw fits between the outline and the band recess; the tray
    is solid in that new front strip;
  - the tray's right end block grows 1.4 mm inward (beside the PCB, 0.2 mm clear of its edge), as in the first rev E.
  - the skin between each magnet pocket and the recess floor is 0.24 mm (rev D 0.2), 3 layers at 0.08 mm: 0.2 mm was too thin to print
    reliably over the pocket's bridged roof (2026-11-30, user's print).
Everything else (band recess, magnet positions, spring-pin bores, LED skins and sight holes, strap channels) is rev D's.
Both parts still print with no supports (plate underside down, tray floor down).
usage (needs build123d): python dock_rev_e.py OUT_DIR"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "rev-d" / "case"))
import dock_rev_d as D  # noqa: E402  (applies rev D's settings to rev C: no pins, Ø4.3 magnet pockets, 17.7 strap)
from build123d import Align, Color, Cone, Pos, export_step, export_stl  # noqa: E402

C, case, A = D.C, D.case, D.A
FRONT_GROW = 5.5                                  # dock grows at the front (y min) only; the USB-C back face stays put
C.DOCK = (C.DOCK[0], C.DOCK[1], C.DOCK[2] - FRONT_GROW, C.DOCK[3])   # 58.6 x 36.6
C.TOP = 2.0                                       # plate top (rev D 1.2): the recess floor stays at z 0
C.MAG_SKIN = 0.24                                 # skin over the magnets (rev C/D 0.2 failed to print over the pocket's bridge)
DOCK = C.DOCK
C.FEET = [(x, y) for x in (DOCK[0] + 7.0, DOCK[1] - 7.0) for y in (DOCK[2] + 6.0, DOCK[3] - 6.0)]
Z0 = C.PLATE_Z0                                   # joint plane, -2.05
TOP_Z = C.TOP
CH_EDGE = case.YC + C.STRAP_W / 2                 # back wall of the strap channels, y 116.35
FRONT_SOLID_Y = C.PCB[2] - 1.5                    # tray solid in front of y 96.0 (PCB front stops start at 96.05)

# ------------------------------------------------------------------ screws and inserts
# back-left: in the back strip behind the band recess, over the tray's left end block;
# front-right: in the new front strip, in front of the recess, over the solid front of the tray.
SCREWS = ((95.3, 121.6), (139.5, 93.1))
SCREW_D, SCREW_L = 2.5, 6.0                       # ISO 4762 M2.5 x 6 hex socket cap screw (2 mm key)
HEAD_D, HEAD_K = 4.5, 2.5
CB_D, CB_DEPTH = 5.2, 2.8                         # counterbored well: head sunk 0.3 mm, 1.2 mm of plate under it
PLATE_HOLE_D = 2.8                                # clearance (ISO 273 medium 2.9; FDM holes print ~0.1 small)
INSERT_HOLE_D, INSERT_L = 3.6, 4.0                # M2.5 x 4 heat-set insert (hole per the maker's sheet; same as band rev F)
INSERT_HOLE_DEPTH = INSERT_L + 0.9                # room below the insert for displaced plastic and the screw tip
RIGHT_BLOCK_X0 = C.PCB[1] + 0.2                   # right end block grows inward to 140.2 behind the channel
RIGHT_BLOCK_Y = (CH_EDGE + 0.6, DOCK[3])


def make_top():
    t = C.make_top()
    for x, y in SCREWS:
        t -= case.cyl(x, y, PLATE_HOLE_D / 2, Z0 - 1, TOP_Z + 1)
        t -= case.cyl(x, y, CB_D / 2, TOP_Z - CB_DEPTH, TOP_Z + 1)
    return t


def make_tray():
    t = C.make_tray()
    for x, y in A.LEDS:                           # rev D's status-LED sight holes through the back wall
        t -= C.ycyl(x, D.LED_HOLE_Z, D.LED_HOLE_D / 2, y, DOCK[3] + 1)
    cav = C.case.slab(C.outline(C.WALL - 0.01), C.TRAY_Z0 + C.FLOOR_T - 0.01, Z0)
    t += cav & (case.box(RIGHT_BLOCK_X0, DOCK[1], RIGHT_BLOCK_Y[0], RIGHT_BLOCK_Y[1], C.TRAY_Z0, Z0)
                + case.box(DOCK[0], DOCK[1], DOCK[2], FRONT_SOLID_Y, C.TRAY_Z0, Z0))
    for x, y in SCREWS:
        t -= case.cyl(x, y, INSERT_HOLE_D / 2, Z0 - INSERT_HOLE_DEPTH, Z0 + 1)
    return t


def make_hardware():
    """screws (head seated in its well) and inserts (top 0.1 below the joint face)"""
    scr = ins = None
    for x, y in SCREWS:
        zb = TOP_Z - CB_DEPTH                     # head bearing face
        s = case.cyl(x, y, HEAD_D / 2, zb, zb + HEAD_K) + case.cyl(x, y, SCREW_D / 2 - 0.01, zb - SCREW_L, zb + 0.01)
        i = case.cyl(x, y, INSERT_HOLE_D / 2 - 0.01, Z0 - 0.1 - INSERT_L, Z0 - 0.1) - case.cyl(x, y, SCREW_D / 2, Z0 - 6, Z0 + 1)
        scr = s if scr is None else scr + s
        ins = i if ins is None else ins + i
    return scr, ins


def min_walls(top, tray):
    """smallest plastic round each well and insert hole, measured on the solids"""
    from build123d import Kind, offset
    res = {}
    rec = case.slab(offset(offset(A.BAND, C.REC_CLR, kind=Kind.ARC), 0.41, kind=Kind.ARC), 0, TOP_Z + 1)
    outside = case.box(DOCK[0] - 20, DOCK[1] + 20, DOCK[2] - 20, DOCK[3] + 20, -20, 20) - case.slab(C.outline(0), -20, 20)
    holes = None
    for x, y in SCREWS:
        h = case.cyl(x, y, INSERT_HOLE_D / 2 + 0.01, Z0 - INSERT_HOLE_DEPTH - 0.01, Z0 + 0.01)
        holes = h if holes is None else holes + h
    cavity = case.slab(C.outline(C.WALL), C.TRAY_Z0 + C.FLOOR_T, Z0 - 0.01) - tray - holes
    for (x, y), side in zip(SCREWS, ("back-left", "front-right")):
        well = case.cyl(x, y, CB_D / 2, TOP_Z - CB_DEPTH, TOP_Z)
        ins = case.cyl(x, y, INSERT_HOLE_D / 2, Z0 - INSERT_HOLE_DEPTH, Z0)
        res[side] = dict(well_to_outline=round(well.distance_to(outside), 2), well_to_recess=round(well.distance_to(rec), 2),
                         insert_to_outline=round(ins.distance_to(outside), 2),
                         insert_to_cavity=round(ins.distance_to(cavity), 2),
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
    tip = TOP_Z - CB_DEPTH - SCREW_L
    print(f"screw tip z {tip:.2f}; insert z {Z0 - 0.1 - INSERT_L:.2f} to {Z0 - 0.1:.2f}, thread engaged "
          f"{min(Z0 - 0.1 - tip, INSERT_L):.2f} mm; insert hole bottom z {Z0 - INSERT_HOLE_DEPTH:.2f} (tip clearance "
          f"{tip - (Z0 - INSERT_HOLE_DEPTH):.2f})")
    print("walls:", min_walls(top, tray))
    print(f"well: Ø{CB_D} x {CB_DEPTH}, head {CB_DEPTH - HEAD_K:.1f} below the top, plate under head {CB_DEPTH and TOP_Z - CB_DEPTH - Z0:.2f}; "
          f"dock {DOCK[1] - DOCK[0]:.1f} x {DOCK[3] - DOCK[2]:.1f} x {TOP_Z - C.TRAY_Z0:.2f}")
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
