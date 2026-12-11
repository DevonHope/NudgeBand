"""NudgeBand spring-pin soldering jigs: hold the Mill-Max 0906 pogo pins straight, square and at the right height
while the board is soldered onto them.

Both jigs work the same way. The pins stand upside down in the jig, plunger down in a bore, flange up on a flat
seat. The board is laid TOP FACE DOWN onto them, so each tail pokes up through its plated hole and the flange is
held flat against the top pad by the board's own weight (or a finger). Solder from above, at the tail. The seat is
what makes the pin square to the board: a flange clamped flat on a flat face can't tilt. The bores only set where
each pin stands.

  BAND jig: the contact carrier (../band/rev-X/contact-carrier, 1.6 mm FR4, 0906-3-15-20-75-14-11-0 pins from case rev I; rev H and older 0906-2: set A_BAND 5.00). Takes the
  whole 6-up panel as it comes from the fab (48.2 x 29.1 mm, dropped into a shallow frame), or any number of loose
  carriers (each sits on its own 4 pins; the pins locate it). 24 pin seats on the panel's grid.
  DOCK jig: the dock PCB (dock rev C/D/E, 40 x 26.5 mm, 0906-4-15-20-75-14-11-0 pins). The board's top side is
  covered in parts, so it lies over a 4 mm deep cavity and rests on posts placed in the part-free spots (checked
  against every F.CrtYd courtyard), with a raised seat strip under the four pins. Deep pockets under the USB-C
  socket and the BOOTSEL switch.

Design frame: KiCad x/y (mm) used directly in a right-handed frame, so the board's F side faces -z: lying top face
down on the jig is exactly this frame. z = 0 is the support plane under the board's top face. Both jigs print
upright (support plane up), no supports. Print the seats at 0.08 or 0.16 mm layers: SEAT_DEPTH 0.32 is a whole
number of both, so the flange stands 0.09 mm proud of the support plane and the board rests on the flanges.

usage (needs build123d): python pin_jigs.py OUT_DIR
"""
import sys
from pathlib import Path

from build123d import (Align, Axis, Box, Color, Cylinder, Pos, Rectangle, RectangleRounded, SlotCenterToCenter,
                       chamfer, export_step, export_stl, extrude, fillet, Plane)

# ---- Mill-Max 0906 (catalogue): flange Ø1.83 x 0.41, body Ø1.50 to 2.69 below... (from the flange's board face),
# plunger Ø1.07, tail Ø0.43 x 1.75; A = flange board face to free tip: -2 5.00, -4 5.99
FLANGE_D, FLANGE_T, BODY_D, BODY_L, PLUNGER_D, TAIL_D, TAIL_L = 1.83, 0.41, 1.50, 2.69, 1.07, 0.43, 1.75
A_BAND, A_DOCK = 5.51, 5.99   # band: 0906-3 from case rev I (rev H and older: 0906-2, 5.00)

# ---- jig fits (FDM holes print 0.1 to 0.3 mm small)
SEAT_DEPTH = 0.32          # flange seat below the support plane: flange 0.09 proud (0.41 - 0.32)
SEAT_D = 2.30              # flange seat Ø (flange 1.83): one stadium per pin pair at 2.2 mm pitch
BODY_BORE = 1.70           # body Ø1.50
BODY_BORE_L = 2.6          # straight body bore below the seat (body is 2.28 long below the flange)
PLUNGER_BORE = 1.35        # plunger Ø1.07, through to the bottom (the plunger hangs free, never compressed)
# 2026-12-08, second widening: the pins wouldn't go in at all (the Ø1.8 flange rim and Ø1.35/1.6 plunger bores printed
# too small for the 1.63 knurl / 1.07 plunger). Now nothing tight: the flange no longer rests on a rim, the PLUNGER TIP
# stands on the floor of a blind bore, which puts the flange 0.09 proud of the support plane (z GROW), as before.
# Seat Ø2.80 x 0.60 (flange 1.83, clear all round); body Ø2.20 per pair (body/knurl 1.50/1.63); plunger Ø1.70 each,
# blind, floor at GROW - A (plunger 1.07). The board laid on top presses every flange flat, which squares the pins.
# 2026-12-08 hole gauge (hole-gauge/): the user's printer gives the best fit on the Ø1.07 plunger with a Ø1.5 hole,
# i.e. model each hole about 0.43 mm over the part: plunger 1.5, body/knurl (1.63) 2.1, flange (1.83) 2.3 -> 2.4.
PIN_FIT = dict(seat=2.40, seat_depth=0.60, body=2.10, plunger=1.50)
BAND_FIT = DOCK_FIT = PIN_FIT
FRAME_CLR = 0.35           # board / panel outline to its frame wall
FRAME_H = 1.0              # frame wall above the support plane (the board is 1.6 thick: its back stays clear)
GROW = 0.09                # z of the board's top face when resting on the flanges

BAND_COLS = (131.5, 138.7, 145.9, 153.1, 160.3, 167.5)       # panel: contact-carrier-rev-a-panel.kicad_pcb
BAND_PIN_Y = (101.1, 103.3, 111.7, 113.9)                    # SWDCLK, SWDIO, GND, VIN
BAND_PANEL = (125.4, 173.6, 92.95, 122.05)
BAND_CARRIERS = [(x - 1.1, x + 1.1, 99.95, 115.05) for x in BAND_COLS]   # 2.2 x 15.1 each
BAND_BOTTOM = -7.0         # plunger tip at GROW - 5.51 = -5.42

DOCK_PIN_X, DOCK_PIN_Y = 131.5, (101.1, 103.3, 111.7, 113.9)  # P1..P4, dock-pcb-rev-c.kicad_pcb
DOCK_PCB = (100.0, 140.0, 97.5, 124.0)                         # 1.0 mm corner radius
DOCK_CAVITY_D = 2.2        # parts cavity: the tallest part apart from J1 / SW1 is U2 (SOIC-8, 1.75)
DOCK_DEEP_D = 4.0          # deep pockets: USB-C shell (3.25 above the board) and the BOOTSEL switch SW1
DOCK_SW1 = (118.9, 125.5, 120.15, 124.3)                       # SW1 courtyard + 0.3
DOCK_USB = (102.4, 113.6, 114.8, 126.5)                        # J1 courtyard + 0.3, runs past the back edge
DOCK_USB_STOP = 3.35       # USB-C shell top 3.25 below the board face: 0.1 mm under it, a backstop if pressed hard
# posts: part-free spots on the F side (every F.CrtYd courtyard at least 0.25 mm away), x0, x1, y0, y1
DOCK_POSTS = ((133.2, 139.6, 104.3, 110.6),    # between U9 and D3
              (135.0, 139.6, 115.8, 123.6),    # behind D3, right of D1
              (106.7, 111.3, 97.9, 101.1),     # front, between U5 and R7
              (100.4, 102.4, 97.9, 102.1))     # front-left corner
DOCK_SEAT_STRIP = (130.15, 132.7, 99.8, 116.0)  # flange seat strip under all four pins (its top is the seat): clear of
                                               # R11/R12 (to x 130.13) and U9 (from 132.75)
DOCK_SEAT_MID = (129.0, 133.2, 104.3, 110.6)   # wider between the pairs (C21 ends at x 128.66), joins post 1, clear of R11/R12 (to x 130.13) and U9 (from 132.75)
DOCK_BOTTOM = -8.0         # plunger tip at GROW - 5.99 = -5.90
MARGIN = 3.0               # jig outline beyond the board / panel frame wall


def box(x0, x1, y0, y1, z0, z1):
    return Pos((x0 + x1) / 2, (y0 + y1) / 2, z0) * Box(x1 - x0, y1 - y0, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN))


def cyl(x, y, d, z0, z1):
    return Pos(x, y, z0) * Cylinder(d / 2, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN))


def rbox(x0, x1, y0, y1, z0, z1, r):
    f = Pos((x0 + x1) / 2, (y0 + y1) / 2, z0) * RectangleRounded(x1 - x0, y1 - y0, r)
    return extrude(f, z1 - z0)


def stadium(x, ya, yb, d, z0, z1):
    f = Pos(x, (ya + yb) / 2, z0) * SlotCenterToCenter(yb - ya, d, rotation=90)
    return extrude(f, z1 - z0)


def pin_cuts(x, ys, a, fit=PIN_FIT):
    """seats and body bores (one stadium per pair), blind plunger bores: the plunger tip stands on the floor"""
    f = fit
    floor = GROW - a
    c = None
    for ya, yb in ((ys[0], ys[1]), (ys[2], ys[3])):
        s = stadium(x, ya, yb, f["seat"], -f["seat_depth"], 1.0)
        s += stadium(x, ya, yb, f["body"], -SEAT_DEPTH - BODY_BORE_L, 0)   # merged per pair: no thin web
        c = s if c is None else c + s
    for y in ys:                                            # plunger bores keep their own holes: they set y
        c += cyl(x, y, f["plunger"], floor, 0)
    return c


def pin_model(x, y, a):
    """a pin as it stands in the jig: flange board face at GROW, tail up"""
    z = GROW
    return (cyl(x, y, TAIL_D, z, z + TAIL_L) + cyl(x, y, FLANGE_D, z - FLANGE_T, z)
            + cyl(x, y, BODY_D, z - BODY_L, z - FLANGE_T + 0.01) + cyl(x, y, PLUNGER_D, z - a, z - BODY_L + 0.01))


def make_band_jig():
    x0, x1, y0, y1 = BAND_PANEL
    c = FRAME_CLR
    j = rbox(x0 - c - MARGIN, x1 + c + MARGIN, y0 - c - MARGIN, y1 + c + MARGIN, BAND_BOTTOM, FRAME_H, 2.0)
    j -= rbox(x0 - c, x1 + c, y0 - c, y1 + c, 0, FRAME_H + 1, 0.8)                     # panel frame
    for x in (x0 + 8, x1 - 8):                                                         # finger notches, front and back
        for y in (y0 - c - MARGIN - 1, y1 + c + MARGIN + 1):
            j -= cyl(x, y, 9.0, 0, FRAME_H + 1)
    j = chamfer(j.edges().group_by(Axis.Z)[0], 0.4)                                   # elephant's foot (outline only)
    for x in BAND_COLS:
        j -= pin_cuts(x, BAND_PIN_Y, A_BAND, BAND_FIT)
    return j


def make_dock_jig():
    x0, x1, y0, y1 = DOCK_PCB
    c = FRAME_CLR
    j = rbox(x0 - c - MARGIN, x1 + c + MARGIN, y0 - c - MARGIN, y1 + c + MARGIN, DOCK_BOTTOM, FRAME_H, 2.5)
    j -= rbox(x0 - c, x1 + c, y0 - c, y1 + c, 0, FRAME_H + 1, 1.0 + c)               # board frame
    cav = rbox(x0 + 0.01, x1 - 0.01, y0 + 0.01, y1 - 0.01, -DOCK_CAVITY_D, 0.01, 1.0)   # parts cavity
    cav += box(*DOCK_USB, -DOCK_DEEP_D, FRAME_H + 1)                                   # USB-C, out through the back
    cav += box(*DOCK_SW1, -DOCK_DEEP_D, 0.01)                                          # BOOTSEL switch
    for p in DOCK_POSTS:
        cav -= box(*p, -DOCK_DEEP_D - 1, 1)
    ys = DOCK_PIN_Y
    for r in (DOCK_SEAT_STRIP, DOCK_SEAT_MID):                                         # top = the flange seat
        cav -= box(*r, -DOCK_DEEP_D - 1, -SEAT_DEPTH)
    j -= cav
    ux0, ux1, uy0, _ = DOCK_USB                                                        # USB-C backstop pad
    j += box(ux0 + 1.0, ux1 - 1.0, uy0 + 1.0, y1 - 0.5, -DOCK_DEEP_D - 0.01, -DOCK_USB_STOP)
    for x, y in ((x0 + 6, y0 - c - MARGIN - 1), (x1 - 6, y0 - c - MARGIN - 1)):        # finger notches at the front
        j -= cyl(x, y, 9.0, 0, FRAME_H + 1)
    j = chamfer(j.edges().group_by(Axis.Z)[0], 0.4)                                   # before the pin holes
    j -= pin_cuts(DOCK_PIN_X, ys, A_DOCK, DOCK_FIT)
    return j


def _v(s):
    return 0.0 if s is None else round(s.volume, 4)


def checks(name, jig, pins, board):
    assert len(jig.solids()) == 1 and jig.is_valid, f"{name}: {len(jig.solids())} solids"
    bb = jig.bounding_box()
    print(f"{name}: valid, {bb.size.X:.1f} x {bb.size.Y:.1f} x {bb.size.Z:.2f} mm, volume {jig.volume:.0f} mm3")
    print(f"  pins vs jig: {_v(pins & jig)}  board vs jig: {_v(board & jig)}  pins vs board (tails in holes): "
          f"{_v(pins & board)}")
    print(f"  pins dropped 0.1 mm (plunger tips on the floor): {_v(Pos(0, 0, -0.1) * pins & jig)} mm3 (> 0)")


DOCK_KICAD = Path(__file__).resolve().parents[1] / "dock" / "rev-d" / "pcb" / "dock-pcb-rev-c.kicad_pcb"


def courtyards(path):
    """(ref, x0, x1, y0, y1) of every F-side footprint's F.CrtYd, from the .kicad_pcb"""
    import math
    import re
    s = path.read_text()
    starts = [m.start() for m in re.finditer(r'\n\s*\(footprint "', s)] + [len(s)]
    out = []
    for a, b in zip(starts, starts[1:]):
        f = s[a:b]
        if '(layer "F.Cu")' not in f[:400]:
            continue
        ref = re.search(r'\(property "Reference" "([^"]+)"', f).group(1)
        at = re.search(r'\(at ([\d.\-]+) ([\d.\-]+)(?: ([\d.\-]+))?\)', f)
        x, y, r = float(at.group(1)), float(at.group(2)), math.radians(-float(at.group(3) or 0))
        pts = [(float(u), float(v)) for m in re.finditer(r'\(fp_(?:line|rect|poly|circle|arc)[\s\S]*?\(layer "F\.CrtYd"\)', f)
               for u, v in re.findall(r'\((?:start|end|xy|mid|center) ([\d.\-]+) ([\d.\-]+)\)', m.group(0))]
        if not pts or ref.startswith("P"):
            continue
        P = [(x + u * math.cos(r) - v * math.sin(r), y + u * math.sin(r) + v * math.cos(r)) for u, v in pts]
        out.append((ref, min(p[0] for p in P), max(p[0] for p in P), min(p[1] for p in P), max(p[1] for p in P)))
    return out


def dock_parts_board():
    """dock PCB slab (top face at GROW) with its tail holes, and a block per F.CrtYd courtyard (height to the floor)"""
    x0, x1, y0, y1 = DOCK_PCB
    b = rbox(x0, x1, y0, y1, GROW, GROW + 1.6, 1.0)
    for y in DOCK_PIN_Y:
        b -= cyl(DOCK_PIN_X, y, 0.6, GROW - 1, GROW + 3)
    return b


if __name__ == "__main__":
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    band, dock = make_band_jig(), make_dock_jig()
    bpins = None
    for x in BAND_COLS:
        for y in BAND_PIN_Y:
            p = pin_model(x, y, A_BAND); bpins = p if bpins is None else bpins + p
    x0, x1, y0, y1 = BAND_PANEL
    panel = box(x0, x1, y0, y1, GROW, GROW + 1.6)
    for x in BAND_COLS:
        for y in BAND_PIN_Y:
            panel -= cyl(x, y, 0.6, GROW - 1, GROW + 3)
    checks("band jig", band, bpins, panel)
    dpins = None
    for y in DOCK_PIN_Y:
        p = pin_model(DOCK_PIN_X, y, A_DOCK); dpins = p if dpins is None else dpins + p
    dboard = dock_parts_board()
    checks("dock jig", dock, dpins, dboard)
    hits = []
    cy = courtyards(DOCK_KICAD)
    for ref, a, b, c, d in cy:     # each courtyard as a block hanging under the face-down board
        h = {"J1": 3.25, "SW1": 3.0, "U2": 1.9}.get(ref, 1.6)   # SOIC-8 1.75; the rest (0402..SOT-23, QFN, SOD-123F) <= 1.45
        if _v(box(a, b, c, d, GROW - h, GROW) & dock) > 0:
            hits.append(ref)
    print(f"  dock parts (F.CrtYd courtyards, {len(cy)}) touching the jig: {hits or 'none'}")
    for name, part, col in (("band-carrier-pin-jig", band, Color(0.2, 0.55, 0.85)),
                            ("dock-pin-jig", dock, Color(0.9, 0.5, 0.15))):
        part.label, part.color = name, col
        export_step(part, str(out / f"nudgeband-{name}.step"))
        export_stl(part, str(out / f"nudgeband-{name}.stl"), tolerance=0.01, angular_tolerance=0.1)
    export_step(bpins, str(out / "nudgeband-band-carrier-pin-jig-pins.step"))
    export_step(dpins, str(out / "nudgeband-dock-pin-jig-pins.step"))
