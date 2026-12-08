"""NudgeBand all-TPU band, rev A: the case is part of the strap.

One TPU 95A print: strap, clasp, a board pod and a cell pod, and two print-in-place lids. No screws.

  * Board, motor (VG0832012) and contact carrier sit exactly where they sit in the rigid case (rev H): same
    KiCad x/y, motor on its pedestal over the middle of the carrier, Mill-Max spring pins pressing the board's
    B-side pads, pin tails at z 0.85 behind tapered windows in the wrist face, Ø4 x 1.5 magnets at the same two
    places under the board. So the dock (rev E, and rev D) is unchanged.
  * The cell no longer sits under the board. It lies in its own pod beyond the motor end, end to end with the
    board on the same plane (cell bottom z 0.8, board B side z 6.5). A short, thin neck between the pods bends
    so the band can follow the wrist. The cell's two wires run through a tunnel in the neck and a gutter beside
    the carrier to TP201 / TP202.
  * With nothing under the board but the carrier, the motor and the magnets, the board can sit lower: the band
    pins become Mill-Max 0906-1 (A = 4.50 mm, same body, flange and tail as the 0906-2/-3), B side at z 6.5
    (rigid rev H 7.2, rev I 7.7). The board pod is 9.45 mm thick, the cell pod 7.05.
  * Each pod has a lid printed flat beside it and joined to it by a 0.6 mm TPU strip. To close, fold the strip up
    the pod's side and lay the lid on top: a plug under the lid pushes into a rebate round the top of the walls
    and a 0.25 mm bead clicks into a groove (on the far side and both ends). The strip, now running up the side
    wall, holds the hinge side down. The lid's lands and posts (rigid case's) press the board 0.6 mm down onto
    the spring pins. To open, lift the tab on the far side.

Frame: KiCad x/y (board 100..133 x 100..115), z = 0 at the wrist face, as the rigid case scripts.
Printed flat, wrist face down; the lids print outer face down. No supports, no bridges over 4.3 mm.

usage (needs build123d): python band_tpu_rev_a.py OUT_DIR [SIZE]
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
HW = HERE.parents[2]
sys.path.insert(0, str(HW / "band" / "rev-a" / "case"))
sys.path.insert(0, str(HW / "dock" / "rev-a" / "case"))
sys.path.insert(0, str(HW / "strap" / "tpu-rev-d"))
import case_rev_a as A  # noqa: E402  (helpers + board, pin, magnet, LED positions; nothing patched)
import dock_rev_a as DA  # noqa: E402  (BAND: the outline the dock's recess is cut to)
import strap_tpu_rev_d as SD  # noqa: E402  (clasp: cinch frame + arrow tongue in slits)
from build123d import (Axis, Box, Color, Kind, Pos, Rectangle, Rot, export_step, export_stl,  # noqa: E402
                       extrude, fillet, loft, offset)

box, rrect, slab, cyl = A.box, A.rrect, A.slab, A.cyl

# ------------------------------------------------------------------ stack (z up from the wrist face)
BOARD = A.BOARD                                  # 100..133 x 100..115
BOARD_T, F_PARTS = 0.8, 1.1
CLR = 0.15
CAV = (BOARD[0] - CLR, BOARD[1] + CLR, BOARD[2] - CLR, BOARD[3] + CLR)   # 99.85..133.15 x 99.85..115.15
POCKET = rrect(*CAV, 1.0 + CLR)
FLOOR = 1.0                                      # floor under the board pocket = carrier floor step
CARRIER, CARRIER_Z, CARRIER_T = A.CARRIER, 1.0, 1.6   # 1.6 mm carrier on the floor; tails at z 0.85 (as rev E-I)
SP_X, SP_Y = A.SP_X, A.SP_Y
PIN_PART = "Mill-Max 0906-1-15-20-75-14-11-0"
SP_A, SP_STROKE, SP_TAIL = 4.50, 1.40, 1.75      # 0906-1: A 0.177 in; stroke and tail as 0906-2
SP_BODY_D, SP_PLUNGER_D, SP_BODY_L = 1.50, 1.07, 2.69
SP_FLANGE_D, SP_FLANGE_T, SP_TAIL_D = 1.83, 0.41, 0.43
COMP = 0.60                                      # band pin compression with the lid shut (stroke 1.40, mid 0.70)
BOARD_B = CARRIER_Z + CARRIER_T + SP_A - COMP    # 6.50
BOARD_F = BOARD_B + BOARD_T                      # 7.30
ROOF_IN = BOARD_F + F_PARTS + 0.15               # 8.55: lid underside
LID_T = 0.9
TOP = ROOF_IN + LID_T                            # 9.45
KAPTON = 0.06
LRA_C, LRA_D, LRA_H = A.LRA_C, 8.0, 3.32         # VG0832012, measured 3.32 thick
LRA_TOP = BOARD_B - KAPTON - 0.04                # 0.04 air under the kapton
PED_TOP = LRA_TOP - LRA_H                        # 3.08: motor sits on a pedestal, 0.48 over the carrier
MAG_XY, MAG_D, MAG_T, MAG_SKIN = A.MAG_XY, 4.0, 1.5, 0.24   # skin = 3 layers at 0.08
MAG_POCKET_D = 4.2
SLOT_W0, SLOT_W1 = 3.4, 2.0                      # rev H pin windows (per pin pair, tapered)
LED_XY, LED_SKIN, LED_WIN = A.LED_XY, 0.4, (2.4, 2.3)
ANT, ANT_POCKET, ANT_H = (102.15, 112.55), (2.2, 3.8), 1.4    # AE1 (rev C case's pocket)

# ------------------------------------------------------------------ outlines
WALL = 2.0
STRIP_T = 0.6                                    # hinge strip (lies on the hinge-side wall when shut)
Y0 = CAV[2] - WALL                               # 97.85  far side (pull tab side)
Y1 = CAV[3] + WALL - STRIP_T                     # 116.55 hinge side wall face; + strip = 117.15
X0 = 97.05                                       # antenna end wall 2.8 thick
X1 = CAV[1] + 1.8                                # 134.95 motor end wall
POD_R = 3.0
REBATE, REB_D = 0.9, 1.0                         # lid plug: 0.9 wide, 1.0 deep round the top of the walls
BEAD = 0.25                                      # snap bead / groove depth (45 deg flanks)
FOOT_X1 = 99.5                                   # dock locating foot: the dock recess's own outline up to here
FOOT_H = 2.0                                     # = dock recess depth (rev E)

# cell pod
CELL = (17.25, 10.0, 5.05)
CELL_WIRE_ROOM = 1.2                             # at the board end, for the PCM and the wire bend
NECK = (X1 - 0.95, X1 + 4.0)                     # 134.0 .. 138.95 (overlaps the board pod's end wall)
NECK_T = 3.0
CWALL = 1.8
CFLOOR = 0.8
CX0 = NECK[1]                                    # 138.95 pod start
CCAV = (CX0 + 1.6, CX0 + 1.6 + CELL_WIRE_ROOM + CELL[0] + 0.3, 107.5 - CELL[1] / 2 - 0.15, 107.5 + CELL[1] / 2 + 0.15)
CX1 = CCAV[1] + 1.6                              # 160.9
CY0, CY1 = CCAV[2] - CWALL, CCAV[3] + CWALL - STRIP_T   # 100.55 .. 114.45 (+ strip 115.05)
C_ROOF_IN = CFLOOR + CELL[2] + 0.3               # 6.15
C_TOP = C_ROOF_IN + LID_T                        # 7.05
C_REBATE, C_REB_D = 0.7, 0.8
CPOCKET = rrect(*CCAV, 0.8)

# wires: gutter beside the carrier on the far side, tunnel through the end wall and the neck
GUTTER = (124.0, CAV[1] + 0.05, CAV[2] - 1.0, CAV[2] + 0.01, FLOOR, BOARD_B - 0.2)
TUNNEL_Z = (0.8, 2.2)
TUNNEL_Y = (101.2, 102.6)

# printed-in-place lids: x span of each hinge strip, and where the lids lie on the bed
STRIP_X = (100.0, 132.0)
C_STRIP_X = (CCAV[0] + 0.5, CCAV[1] - 0.5)
LS = TOP - STRIP_T                               # strip length on the bed (= height it climbs when shut)
C_LS = C_TOP - STRIP_T
YH = Y1 + STRIP_T + LS                           # hinge edge of the board lid on the bed
C_YH = CY1 + STRIP_T + C_LS


def outline(x0, x1, y0, y1, r):
    return rrect(x0, x1, y0, y1, r)


def ring(face, o0, o1):
    a = face if o0 == 0 else offset(face, o0, kind=Kind.ARC)
    return offset(face, o1, kind=Kind.ARC) - a


def snap_profile(face, o, z0, depth, far_side_y):
    """bead/groove: a 45 deg ridge round `face` offset `o`, centred at z0, keep only y < far_side_y (not on the
    thin hinge side)"""
    s = loft([Pos(0, 0, z0 - depth) * offset(face, o - 0.01, kind=Kind.ARC),
              Pos(0, 0, z0) * offset(face, o + depth, kind=Kind.ARC)])
    s += loft([Pos(0, 0, z0) * offset(face, o + depth, kind=Kind.ARC),
               Pos(0, 0, z0 + depth) * offset(face, o - 0.01, kind=Kind.ARC)])
    s -= slab(face if o < 0.02 else offset(face, o - 0.02, kind=Kind.ARC), z0 - 1, z0 + 1)
    return s & box(0, 300, 0, far_side_y, -1, 20)


def window_cutter():
    """rev H pin windows: one tapered slot per pin pair, wrist face to the carrier"""
    from build123d import SlotCenterToCenter
    s = None
    for ya, yb in ((SP_Y[0], SP_Y[1]), (SP_Y[2], SP_Y[3])):
        def f(w, z):
            return Pos(SP_X, (ya + yb) / 2, z) * Rot(0, 0, 90) * SlotCenterToCenter(yb - ya, w)
        c = loft([f(SLOT_W0 + 0.02, -0.02), f(SLOT_W1, CARRIER_Z)]) + loft([f(SLOT_W1, CARRIER_Z - 0.01), f(SLOT_W1, CARRIER_Z + 0.3)])
        s = c if s is None else s + c
    return s


# ------------------------------------------------------------------ body (pods, neck, foot) in the closed frame
def board_pod():
    p = slab(outline(X0, X1, Y0, Y1, POD_R), 0, ROOF_IN)
    p = fillet(p.edges().filter_by_position(Axis.Z, -1e-3, 1e-3), 0.8)          # soft wrist edge
    foot = slab(DA.BAND, 0, FOOT_H) & box(80, FOOT_X1, 90, 125, -1, 5)
    p += foot
    p -= slab(POCKET, FLOOR, ROOF_IN + 1)                                          # board / carrier / motor room
    p -= slab(offset(POCKET, REBATE, kind=Kind.ARC), ROOF_IN - REB_D, ROOF_IN + 1)  # lid plug rebate
    p -= snap_profile(POCKET, REBATE, ROOF_IN - REB_D / 2, BEAD, CAV[3] - 1.0)     # groove (not on the hinge side)
    inside = slab(POCKET, FLOOR - 0.01, BOARD_B)
    # rails the board rests on with the lid open (clear of the B pads, the motor and the carrier)
    p += box(100.6, 124.0, CAV[2], 100.5, FLOOR - 0.01, BOARD_B) & inside
    p += box(100.6, 123.6, 114.5, CAV[3], FLOOR - 0.01, BOARD_B) & inside
    p += box(CAV[0], 100.5, 100.6, 114.4, FLOOR - 0.01, BOARD_B) & inside
    # motor pedestal (stops at the carrier), carrier end stops
    p += cyl(*LRA_C, LRA_D / 2 - 0.2, FLOOR - 0.01, PED_TOP) & box(0, CARRIER[0] - 0.1, 0, 200, -1, 20)
    for y0, y1 in ((CAV[2], 103.0 - 0.6), (112.0 + 0.6, CAV[3])):
        p += box(CARRIER[0] - 0.6, CARRIER[0] - 0.1, y0, y1, FLOOR - 0.01, CARRIER_Z + 1.4) & inside
    p += box(CARRIER[1] + 0.1, CAV[1], CAV[2], CAV[3], FLOOR - 0.01, CARRIER_Z + 1.4) & inside
    # magnets: open-top pockets (press / glue in from inside), rims up to the magnet tops
    for x, y in MAG_XY:
        p += cyl(x, y, MAG_POCKET_D / 2 + 0.6, FLOOR - 0.01, MAG_SKIN + MAG_T)
        p -= cyl(x, y, MAG_POCKET_D / 2, MAG_SKIN, MAG_SKIN + MAG_T + 1)
    p -= window_cutter()
    # wire gutter and the tunnel into the neck
    p -= box(*GUTTER)
    p -= box(CAV[1] - 0.05, X1 + 0.5, GUTTER[2], TUNNEL_Y[1], TUNNEL_Z[0], TUNNEL_Z[1])
    return p


def cell_pod():
    c = slab(outline(CX0, CX1, CY0, CY1, POD_R), 0, C_ROOF_IN)
    c = fillet(c.edges().filter_by_position(Axis.Z, -1e-3, 1e-3), 0.8)
    n = slab(outline(NECK[0], NECK[1] + 1.0, CY0 + 0.6, CY1 - 0.6, 1.0), 0, NECK_T)
    c += n
    c -= slab(CPOCKET, CFLOOR, C_ROOF_IN + 1)
    c -= slab(offset(CPOCKET, C_REBATE, kind=Kind.ARC), C_ROOF_IN - C_REB_D, C_ROOF_IN + 1)
    c -= snap_profile(CPOCKET, C_REBATE, C_ROOF_IN - C_REB_D / 2, 0.2, CCAV[3] - 1.0)
    c -= box(NECK[0] - 0.5, CCAV[0] + 0.05, *TUNNEL_Y, *TUNNEL_Z)
    return c


def lid_board():
    """board lid, closed frame"""
    lid = slab(outline(X0, X1, Y0, Y1, POD_R), ROOF_IN, TOP)
    lid = fillet(lid.edges().filter_by_position(Axis.Z, TOP - 1e-3, TOP + 1e-3), 0.8)
    lid += slab(ring(POCKET, 0, REBATE), ROOF_IN - REB_D, ROOF_IN + 0.01)
    lid += snap_profile(POCKET, REBATE, ROOF_IN - REB_D / 2, BEAD, CAV[3] - 1.0)
    # rigid case's hold-downs onto F.Cu (0.05 mm press): land over the top pin pair, post over the bottom pair,
    # two posts in the antenna keep-out strip
    zl = BOARD_F - 0.05
    inner = slab(POCKET, 0, 20)
    lid += box(127.6, CAV[1], CAV[2], 103.2, zl, ROOF_IN + 0.01) & inner   # rev C land (clear of L201 / C205 / C206)
    lid += box(131.75, CAV[1], 110.8, 114.6, zl, ROOF_IN + 0.01) & inner
    for y0, y1 in ((101.1, 103.2), (111.8, 113.9)):
        lid += box(CAV[0] + 0.3, BOARD[0] + 0.95, y0, y1, zl, ROOF_IN + 0.01)
    ax, ay = ANT                                                                     # chip antenna is 1.3 tall
    lid -= slab(rrect(ax - ANT_POCKET[0] / 2, ax + ANT_POCKET[0] / 2, ay - ANT_POCKET[1] / 2, ay + ANT_POCKET[1] / 2, 0.3),
                ROOF_IN - 0.1, BOARD_F + ANT_H + 0.15)
    lx, ly = LED_XY                                                                  # charge LED: thin skin
    lid -= slab(rrect(lx - LED_WIN[0] / 2, lx + LED_WIN[0] / 2, ly - LED_WIN[1] / 2, ly + LED_WIN[1] / 2, 0.3),
                zl - 1, TOP - LED_SKIN)
    lid += box(114.5, 119.5, Y0 - 0.8, Y0 + 0.5, TOP - 0.7, TOP)                      # pull tab, far side
    return lid


def lid_cell():
    lid = slab(outline(CX0, CX1, CY0, CY1, POD_R), C_ROOF_IN, C_TOP)
    lid = fillet(lid.edges().filter_by_position(Axis.Z, C_TOP - 1e-3, C_TOP + 1e-3), 0.8)
    lid += slab(ring(CPOCKET, 0, C_REBATE), C_ROOF_IN - C_REB_D, C_ROOF_IN + 0.01)
    lid += snap_profile(CPOCKET, C_REBATE, C_ROOF_IN - C_REB_D / 2, 0.2, CCAV[3] - 1.0)
    z = CFLOOR + CELL[2] - 0.05                                                       # two soft ribs on the cell
    for x in (CCAV[0] + 5.0, CCAV[1] - 4.0):
        lid += box(x - 0.6, x + 0.6, CCAV[2] + 1.0, CCAV[3] - 1.0, z, C_ROOF_IN + 0.01)
    mx = (CX0 + CX1) / 2
    lid += box(mx - 2.5, mx + 2.5, CY0 - 0.8, CY0 + 0.5, C_TOP - 0.7, C_TOP)
    return lid


# ------------------------------------------------------------------ print layout
def opened(lid, y_wall, y_hinge, top):
    """closed lid -> lying outer face down on the bed beside the pod (180 deg about x): (y, z) -> (y_hinge + y_wall - y, top - z)"""
    return Pos(0, y_hinge + y_wall, top) * Rot(180, 0, 0) * lid


def strips_printed():
    s = box(*STRIP_X, Y1 - 1.2, YH + 0.6, 0, STRIP_T)
    s += box(*C_STRIP_X, CY1 - 1.2, C_YH + 0.6, 0, STRIP_T)
    return s


def strips_closed():
    return box(*STRIP_X, Y1, Y1 + STRIP_T, 0, TOP) + box(*C_STRIP_X, CY1, CY1 + STRIP_T, 0, C_TOP)


ROOT_A = DA.BAND.bounding_box().min.X            # 91.55: strap leaves the foot (antenna end)
ROOT_B = CX1                                     # strap leaves the cell pod
CHORD_CORR = 1.6                                 # as rev B's sizes (rigid case: wrist - (bar to bar chord - 1.6))


def strap(size):
    """rev D 'lock' strap (cinch frame on the antenna side, arrow tongue + 9 slits on the cell side), with the
    stretch between the two roots replaced by the pods"""
    chord = ROOT_B - ROOT_A
    SD.SIZES = {k: (w, (w[0] - chord + CHORD_CORR, w[1] - chord + CHORD_CORR), a) for k, (w, _, a) in SD.b.SIZES.items()}
    SD.SLOT_TO_BAR, SD.OVER_CASE = 0.0, chord
    s, info = SD.strap_lock(size)
    bar_a = SD.WIN_C + SD.A_W
    s = Pos(ROOT_A - bar_a, 107.5, 0) * s
    s -= box(ROOT_A + 3.0, ROOT_B - 0.9, 80, 130, -1, 10)
    info["x_range"] = (ROOT_A - bar_a, ROOT_A - bar_a + info["length"])
    return s, info


def body_closed():
    return board_pod() + cell_pod()


def make_print(size="L"):
    st, info = strap(size)
    part = body_closed() + st + strips_printed()
    part += opened(lid_board(), Y1, YH, TOP) + opened(lid_cell(), CY1, C_YH, C_TOP)
    return part, info


# ------------------------------------------------------------------ parts for the checks (closed frame)
def parts():
    bd = slab(rrect(*BOARD, 1.0), BOARD_B, BOARD_F)
    cx0 = CCAV[0] + CELL_WIRE_ROOM
    cell = box(cx0, cx0 + CELL[0], 107.5 - CELL[1] / 2, 107.5 + CELL[1] / 2, CFLOOR, CFLOOR + CELL[2])
    lra = cyl(*LRA_C, LRA_D / 2, PED_TOP, LRA_TOP)
    car = slab(rrect(*CARRIER, 0.5), CARRIER_Z, CARRIER_Z + CARRIER_T)
    zf = CARRIER_Z + CARRIER_T
    pins = None
    for y in SP_Y:
        p = (cyl(SP_X, y, SP_TAIL_D / 2, zf - SP_TAIL, zf) + cyl(SP_X, y, SP_FLANGE_D / 2, zf, zf + SP_FLANGE_T)
             + cyl(SP_X, y, SP_BODY_D / 2, zf, zf + SP_BODY_L) + cyl(SP_X, y, SP_PLUNGER_D / 2, zf, BOARD_B))
        pins = p if pins is None else pins + p
    mags = None
    for x, y in MAG_XY:
        m = cyl(x, y, MAG_D / 2, MAG_SKIN, MAG_SKIN + MAG_T)
        mags = m if mags is None else mags + m
    return dict(board=bd, cell=cell, motor=lra, carrier=car, pins=pins, magnets=mags)


def f_parts():
    """F-side parts as boxes (pad / courtyard extents from the KiCad board), 1.1 mm tall"""
    import math
    import re
    src = (HW / "band" / "rev-h" / "pcb" / "rigid-rev-c.kicad_pcb").read_text()
    out = None
    for blk in src.split("\n\t(footprint ")[1:]:
        if re.search(r'\(layer "([^"]*)"', blk).group(1) != "F.Cu":
            continue
        x, y, *r = re.search(r"\(at ([\d\.\-]+) ([\d\.\-]+) ?([\d\.\-]*)\)", blk).groups()
        x, y, rot = float(x), float(y), float(r[0]) if r and r[0] else 0.0
        pts = []
        ref = re.search(r'"Reference" "([^"]*)"', blk).group(1)
        for m in re.finditer(r"\(pad .*?\(at ([\d\.\-]+) ([\d\.\-]+).*?\(size ([\d\.]+) ([\d\.]+).*?\(layers ([^)]*)\)", blk, re.S):
            if '"F.Cu"' not in m.group(5):
                continue
            a = list(map(float, m.groups()[:4]))
            pts += [(a[0] - a[2] / 2, a[1] - a[3] / 2), (a[0] + a[2] / 2, a[1] + a[3] / 2)]
        if not pts:
            continue
        c, s = math.cos(math.radians(-rot)), math.sin(math.radians(-rot))
        P = [(x + px * c - py * s, y + px * s + py * c) for px, py in pts]
        xs, ys = [p[0] for p in P], [p[1] for p in P]
        h = 1.3 if ref == "AE1" else F_PARTS
        b = box(min(xs) - 0.05, max(xs) + 0.05, min(ys) - 0.05, max(ys) + 0.05, BOARD_F, BOARD_F + h)
        b &= slab(rrect(*BOARD, 1.0), 0, 20)
        out = b if out is None else out + b
    return out


def v(x):
    return round(x.volume, 3) if x is not None and x.volume > 1e-6 else 0


def checks(size="L"):
    import case_rev_a  # noqa: F401
    sys.path.insert(0, str(HW / "dock" / "rev-e" / "case"))
    import dock_rev_e as E
    body, lb, lc = body_closed(), lid_board(), lid_cell()
    closed = body + lb + lc
    P = parts()
    print(f"stack: magnets {MAG_SKIN}..{MAG_SKIN + MAG_T}, carrier {CARRIER_Z}..{CARRIER_Z + CARRIER_T}, "
          f"motor {PED_TOP:.2f}..{LRA_TOP:.2f}, B.Cu {BOARD_B:.2f}, F.Cu {BOARD_F:.2f}, lid {ROOF_IN:.2f}..{TOP:.2f}; "
          f"cell {CFLOOR}..{CFLOOR + CELL[2]:.2f}, cell lid {C_ROOF_IN:.2f}..{C_TOP:.2f}")
    print(f"band pins {PIN_PART}: free tip {CARRIER_Z + CARRIER_T + SP_A:.2f}, compression {COMP:.2f} of {SP_STROKE}; "
          f"tails at z {CARRIER_Z + CARRIER_T - SP_TAIL:.2f} (rev E-I 0.85)")
    for n, p in P.items():
        print(f"  {n:8s} vs body {v(p & body):7.3f}  vs board lid {v(p & lb):7.3f}  vs cell lid {v(p & lc):7.3f}")
    fp = f_parts()
    print(f"  F parts  vs board lid {v(fp & lb):.3f} (lands / posts sit on bare F.Cu)")
    print(f"  lid press on F.Cu (0.05 mm): {v(lb & P['board']):.3f} mm3")
    print(f"  motor vs carrier {v(P['motor'] & P['carrier'])}, motor vs pins {v(P['motor'] & P['pins'])}, "
          f"cell vs body {v(P['cell'] & body)}")
    print(f"  body vs lids (closed) {v(body & lb)}, {v(body & lc)}; strips vs body {v(strips_closed() & body)}")
    # lid holds: lid pulled up 0.3 mm hits the body (bead in groove)
    print(f"  board lid lifted 0.2 mm hits body by {v(body & (Pos(0, 0, 0.2) * lb)):.3f} mm3 (> 0: bead holds)")
    print(f"  cell lid lifted 0.2 mm hits body by {v(body & (Pos(0, 0, 0.2) * lc)):.3f} mm3")
    # dock rev E
    top = E.make_top()
    band = closed + strips_closed()
    print(f"dock rev E top vs band (seated): {v(top & band)}")
    for dx, dy in ((0, 0), (0.15, 0.15), (-0.15, -0.15)):
        pl = None
        for y in SP_Y:
            c = cyl(SP_X + dx, y + dy, SP_PLUNGER_D / 2, -1.5, CARRIER_Z + CARRIER_T - SP_TAIL)
            pl = c if pl is None else pl + c
        print(f"  dock plungers ({dx:+.2f}, {dy:+.2f}) vs band: {v(pl & band)}")
    st, info = strap(size)
    print(f"strap {size}: {info}")
    bb = band.bounding_box()
    print(f"closed band body {bb.min.X:.2f}..{bb.max.X:.2f} x {bb.min.Y:.2f}..{bb.max.Y:.2f} x {bb.max.Z:.2f}")


def export(out, size="L"):
    out.mkdir(parents=True, exist_ok=True)
    part, info = make_print(size)
    print("print part: solids", len(part.solids()), "valid", part.is_valid, "volume", round(part.volume), "mm3")
    bb = part.bounding_box()
    print("print bbox", [round(x, 1) for x in bb.min], [round(x, 1) for x in bb.max])
    name = f"nudgeband-tpu-rev-a-{size}"
    p = A.to_step_frame(part); p.label, p.color = f"NudgeBand all-TPU band rev A ({size})", Color(0.25, 0.55, 0.65)
    export_step(p, str(out / f"{name}.step"))
    export_stl(p, str(out / f"{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    closed = body_closed() + lid_board() + lid_cell() + strips_closed()
    c = A.to_step_frame(closed); c.label = "NudgeBand TPU rev A pods, closed (fit check only)"
    export_step(c, str(out / "nudgeband-tpu-rev-a-pods-closed-fitcheck.step"))
    pp = parts()
    for k, sh in pp.items():
        q = A.to_step_frame(sh); q.label = k
        export_step(q, str(out / f"fit-{k}.step"))
    return part


if __name__ == "__main__":
    out = Path(sys.argv[1]); size = sys.argv[2] if len(sys.argv) > 2 else "L"
    checks(size)
    export(out, size)
