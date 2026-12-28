"""Build nudgeband-receiver-rev-j.kicad_pcb (unrouted) from parts.py: 4-layer 0.8 mm board (same JLC stackup as the main board; 0.35/0.2 mm vias), outline, rules,
footprints with nets at PLACE. Routing is done afterwards (route.sh: Specctra export, Freerouting, import).
Board coordinates: origin (100, 100) = the board's top-left corner; the board sits in the band's wrist cover
with that corner at band-board (100.7, 100.7), +x towards the cell, same orientation as the main board (see ../README.md).
usage (KiCad 10 Python): gen_pcb.py OUT.kicad_pcb"""
import os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import pcbnew, parts
FPL = os.environ.get('KICAD_FOOTPRINT_DIR', '/usr/share/kicad/footprints')
LOCAL = os.path.join(HERE, '..', 'wakeband.pretty')
W, H, R = 5.4, 8.4, 0.4          # board size and corner radius (mm)
X0, Y0 = 100.0, 100.0
# ref: (x, y, rotation) in board mm from the top-left corner
PLACE = {
    'C2': (0.9, 1.0, 270), 'C1': (1.83, 1.0, 270), 'TP1': (2.85, 0.85, 0), 'TP2': (3.95, 0.85, 0),
    'D1': (1.97, 3.05, 180), 'D2': (4.15, 2.97, 270),
    'U1': (1.33, 5.42, 0), 'C5': (3.4, 5.72, 270), 'D3': (4.85, 5.5, 90),
    'TP4': (1.2, 7.75, 90), 'C4': (2.9, 7.75, 0), 'TP3': (4.55, 7.75, 90),
}
F = pcbnew.FromMM


def main(out):
    b = pcbnew.BOARD()
    b.SetCopperLayerCount(4)
    ds = b.GetDesignSettings()
    ds.SetBoardThickness(F(0.8))
    ds.m_TrackMinWidth = F(0.127); ds.m_MinClearance = F(0.127); ds.m_ViasMinSize = F(0.35); ds.m_MinThroughDrill = F(0.2)
    ds.m_CopperEdgeClearance = F(0.2); ds.m_HoleToHoleMin = F(0.25)
    nc = ds.m_NetSettings.GetDefaultNetclass()
    nc.SetTrackWidth(F(0.15)); nc.SetClearance(F(0.13)); nc.SetViaDiameter(F(0.35)); nc.SetViaDrill(F(0.2))
    # outline: rounded rectangle on Edge.Cuts
    pts = [(R, 0, W - R, 0), (W, R, W, H - R), (W - R, H, R, H), (0, H - R, 0, R)]
    for x1, y1, x2, y2 in pts:
        s = pcbnew.PCB_SHAPE(b); s.SetShape(pcbnew.SHAPE_T_SEGMENT); s.SetLayer(pcbnew.Edge_Cuts); s.SetWidth(F(0.05))
        s.SetStart(pcbnew.VECTOR2I(F(X0 + x1), F(Y0 + y1))); s.SetEnd(pcbnew.VECTOR2I(F(X0 + x2), F(Y0 + y2))); b.Add(s)
    for cx, cy, sx, sy in ((R, R, 0, R), (W - R, R, W - R, 0), (W - R, H - R, W, H - R), (R, H - R, R, H)):
        s = pcbnew.PCB_SHAPE(b); s.SetShape(pcbnew.SHAPE_T_ARC); s.SetLayer(pcbnew.Edge_Cuts); s.SetWidth(F(0.05))
        s.SetCenter(pcbnew.VECTOR2I(F(X0 + cx), F(Y0 + cy))); s.SetStart(pcbnew.VECTOR2I(F(X0 + sx), F(Y0 + sy)))
        s.SetArcAngleAndEnd(pcbnew.EDA_ANGLE(90, pcbnew.DEGREES_T), True); b.Add(s)
    nets = {}
    def net(n):
        if n not in nets:
            nets[n] = pcbnew.NETINFO_ITEM(b, n); b.Add(nets[n])
        return nets[n]
    for ref, libid, val, fp, lcsc, mpn, pinnets, ncs, desc in parts.PARTS:
        if ref in getattr(parts, 'OFFBOARD', ()): continue
        lib, name = fp.split(':')
        m = pcbnew.FootprintLoad(LOCAL if lib == 'wakeband' else os.path.join(FPL, lib + '.pretty'), name)
        m.SetReference(ref); m.SetValue(val)
        m.SetFPIDAsString(fp)
        for k, v in (('LCSC', lcsc), ('MPN', mpn)):
            if v:
                m.SetField(k, v)
                m.GetField(k).SetVisible(False)
        if ref in parts.DNP:
            m.SetDNP(True); m.SetExcludedFromBOM(True); m.SetExcludedFromPosFiles(True)
        if ref.startswith('TP'):
            m.SetExcludedFromBOM(True); m.SetExcludedFromPosFiles(True)
        x, y, rot = PLACE[ref]
        m.SetPosition(pcbnew.VECTOR2I(F(X0 + x), F(Y0 + y)))
        m.SetOrientationDegrees(rot)
        for p in m.Pads():
            if p.GetNumber() in pinnets:
                p.SetNet(net(pinnets[p.GetNumber()]))
        # no silkscreen on a 5 x 8 mm board: drop the footprints' silk outlines (fab layer keeps them)
        for g in list(m.GraphicalItems()):
            if g.GetLayer() == pcbnew.F_SilkS: m.Remove(g)
        # small silkscreen reference: on a 5 x 8 mm board the refs go on the fab layer only
        m.Value().SetVisible(False)
        m.Reference().SetLayer(pcbnew.F_Fab)
        m.Reference().SetTextSize(pcbnew.VECTOR2I(F(0.4), F(0.4))); m.Reference().SetTextThickness(F(0.06))
        b.Add(m)
    gnd = net('GND')
    for layer in (pcbnew.F_Cu, pcbnew.In1_Cu, pcbnew.In2_Cu, pcbnew.B_Cu):
        z = pcbnew.ZONE(b); z.SetLayer(layer); z.SetNet(gnd)
        o = z.Outline(); o.NewOutline()
        for x, y in ((0, 0), (W, 0), (W, H), (0, H)): o.Append(F(X0 + x), F(Y0 + y))
        z.SetLocalClearance(F(0.15)); z.SetMinThickness(F(0.15)); z.SetThermalReliefGap(F(0.15)); z.SetThermalReliefSpokeWidth(F(0.2))
        z.SetPadConnection(pcbnew.ZONE_CONNECTION_FULL)
        b.Add(z)
    b.Save(out)
    print('wrote', out)


if __name__ == '__main__':
    main(sys.argv[1])
