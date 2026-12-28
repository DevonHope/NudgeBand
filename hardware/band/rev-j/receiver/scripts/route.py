"""Hand routing for the receiver add-on (KiCad 10 Python): adds the tracks and vias below to the board that
gen_pcb.py placed, then fills the GND zones (F.Cu, In1, In2, B.Cu).
usage: route.py BOARD.kicad_pcb   (edits in place)"""
import sys
import pcbnew
F = pcbnew.FromMM
FC, IN2 = pcbnew.F_Cu, pcbnew.In2_Cu
SIG, PWR = 0.15, 0.2
# (net, layer, width, [(x, y), ...]) in board mm
TRACKS = [
    # coil and tank: RX_A along the top and down the left edge to D1 pin 6
    ('RX_A', FC, SIG, [(100.9, 100.52), (102.85, 100.52)]),
    ('RX_A', FC, SIG, [(100.9, 100.52), (100.35, 100.52), (100.35, 103.7), (101.13, 103.7)]),
    # RX_B under the coil pads to TP2 and down to D1 pin 3
    ('RX_B', FC, SIG, [(100.9, 101.48), (101.83, 101.48), (102.2, 101.85), (103.4, 101.85), (103.75, 101.5), (103.85, 101.2)]),
    ('RX_B', FC, SIG, [(102.81, 101.85), (102.81, 102.4)]),
    # VRECT: the two bridge outputs, down the column gap to the LDO input (pins 6-5-4) and on to C4; across to the zener
    ('VRECT', FC, PWR, [(101.13, 103.05), (102.81, 103.05)]),
    ('VRECT', FC, PWR, [(101.97, 103.05), (101.97, 104.35), (102.22, 104.6), (102.22, 106.07), (102.6, 106.45), (102.6, 107.3), (102.42, 107.5)]),
    ('VRECT', FC, PWR, [(102.81, 103.05), (103.55, 103.05), (104.15, 102.45), (104.15, 102.27)]),
    # V5: LDO output (U1 pin 1) by In2 to C5 and the output diode
    ('V5', FC, PWR, [(100.44, 104.77), (100.5, 104.25)]),
    ('V5', IN2, PWR, [(100.5, 104.25), (102.4, 104.25), (103.0, 104.85), (104.19, 104.85), (104.19, 104.88)]),
    ('V5', FC, PWR, [(103.4, 104.9), (104.85, 104.9)]),
    # VOUT to its wire pad
    ('VOUT', FC, PWR, [(104.85, 106.2), (104.85, 107.0), (104.55, 107.3), (104.55, 107.75)]),
    # GND pads to their stitching vias (the pours also reach most of them)
    ('GND', FC, PWR, [(101.13, 102.4), (101.97, 102.4)]),
    ('GND', FC, PWR, [(102.81, 103.7), (104.15, 103.7)]),
    ('GND', FC, PWR, [(103.55, 103.7), (103.55, 104.1)]),
    ('GND', FC, PWR, [(101.33, 106.0), (101.33, 106.6)]),
    ('GND', FC, PWR, [(100.44, 106.07), (100.8, 106.6), (101.33, 106.6)]),
    ('GND', FC, PWR, [(103.4, 106.5), (103.4, 107.75)]),
]
VIAS = [('V5', 100.5, 104.25), ('V5', 104.19, 104.88),
        ('GND', 101.97, 102.4), ('GND', 103.55, 104.1), ('GND', 101.33, 106.6), ('GND', 103.4, 107.15),
        ('GND', 104.95, 101.0), ('GND', 104.95, 103.2)]


def main(path):
    b = pcbnew.LoadBoard(path)
    for t in list(b.GetTracks()):
        b.Remove(t)
    for net, layer, w, pts in TRACKS:
        n = b.FindNet(net)
        for (x1, y1), (x2, y2) in zip(pts, pts[1:]):
            t = pcbnew.PCB_TRACK(b); t.SetLayer(layer); t.SetWidth(F(w)); t.SetNet(n)
            t.SetStart(pcbnew.VECTOR2I(F(x1), F(y1))); t.SetEnd(pcbnew.VECTOR2I(F(x2), F(y2))); b.Add(t)
    for net, x, y in VIAS:
        v = pcbnew.PCB_VIA(b); v.SetPosition(pcbnew.VECTOR2I(F(x), F(y))); v.SetWidth(F(0.35)); v.SetDrill(F(0.2))
        v.SetNet(b.FindNet(net)); b.Add(v)
    pcbnew.ZONE_FILLER(b).Fill(b.Zones())
    b.Save(path)
    print('routed', path)


if __name__ == '__main__':
    main(sys.argv[1])
