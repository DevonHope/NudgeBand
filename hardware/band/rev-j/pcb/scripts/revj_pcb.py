"""Rev J board edits on top of the rev C layout (KiCad 10 Python), applied in place:
1. DRV2605L (U501) supply from VBAT to PMID: the VBAT island that feeds U501 pins 6 and 10 and C501 (F tracks, the
   B track and three vias) is cut from TP706 and renamed PMID, then joined to the PMID B track that runs past it.
2. Two B-side wire pads for the inductive charging receiver add-on: TP801 (VIN, joined to the VIN via at 127.4, 107.0)
   and TP802 (GND, on the B ground pour). Both sit over the motor, where there is 1.4 mm under the board.
Run once on the rev C copy: rigid-rev-j.kicad_pcb.
usage: revj_pcb.py BOARD.kicad_pcb"""
import os, sys
import pcbnew
HERE = os.path.dirname(os.path.abspath(__file__))
F, T = pcbnew.FromMM, pcbnew.ToMM
P = lambda x, y: pcbnew.VECTOR2I(F(x), F(y))


def near(a, x, y, tol=0.02):
    return abs(T(a.x) - x) < tol and abs(T(a.y) - y) < tol


def main(path):
    b = pcbnew.LoadBoard(path)
    vbat, pmid, vin, gnd = (b.FindNet(n) for n in ('/VBAT', '/PMID', '/VIN', '/GND'))
    # 1. cut the U501 VBAT island from TP706 and rename it PMID
    cut = [t for t in b.GetTracks() if t.GetClass() == 'PCB_TRACK' and t.GetNetname() == '/VBAT' and t.GetLayer() == pcbnew.F_Cu
           and {(round(T(t.GetStart().x), 2), round(T(t.GetStart().y), 2)), (round(T(t.GetEnd().x), 2), round(T(t.GetEnd().y), 2))}
           == {(126.4, 109.75), (127.5, 109.75)}]
    assert len(cut) == 1, cut
    b.Remove(cut[0])
    island_pts = {(127.6, 109.15), (127.5, 109.25), (127.5, 109.75), (127.6, 109.65), (128.2, 110.45), (128.5, 110.45),
                  (129.7, 109.25), (128.4, 110.65), (128.42, 110.65)}
    n = 0
    for t in b.GetTracks():
        if t.GetNetname() != '/VBAT':
            continue
        ends = [(round(T(t.GetStart().x), 2), round(T(t.GetStart().y), 2)), (round(T(t.GetEnd().x), 2), round(T(t.GetEnd().y), 2))]
        if all(e in island_pts for e in ends):
            t.SetNet(pmid); n += 1
    print('renamed', n, 'island items to PMID')
    for f in b.GetFootprints():
        for p in f.Pads():
            if (f.GetReference(), p.GetNumber()) in (('U501', '6'), ('U501', '10'), ('C501', '1')):
                p.SetNet(pmid)
    # join: island B track end (128.5, 110.45) to the PMID B track at (128.7, 110.95)
    t = pcbnew.PCB_TRACK(b); t.SetLayer(pcbnew.B_Cu); t.SetWidth(F(0.3)); t.SetNet(pmid)
    t.SetStart(P(128.5, 110.45)); t.SetEnd(P(128.7, 110.95)); b.Add(t)
    # 2. receiver wire pads on B
    lib = os.path.join(HERE, '..', 'wakeband.pretty')
    for ref, val, net, x, y in (('TP801', 'WLC IN', vin, 127.6, 108.15), ('TP802', 'WLC GND', gnd, 125.65, 107.5)):
        m = pcbnew.FootprintLoad(lib, 'Pad_SMD_0.8x1.2mm')
        m.SetReference(ref); m.SetValue(val); m.SetFPIDAsString('wakeband:Pad_SMD_0.8x1.2mm')
        m.SetPosition(P(x, y)); b.Add(m); m.Flip(P(x, y), pcbnew.FLIP_DIRECTION_LEFT_RIGHT)
        for p in m.Pads():
            p.SetNet(net)
        m.Reference().SetVisible(False)
    t = pcbnew.PCB_TRACK(b); t.SetLayer(pcbnew.B_Cu); t.SetWidth(F(0.3)); t.SetNet(vin)
    t.SetStart(P(127.4, 107.0)); t.SetEnd(P(127.6, 107.8)); b.Add(t)
    # footprint descriptions follow parts.py (schematic parity)
    sys.path.insert(0, HERE)
    import parts
    desc = {p[0]: p[8] for p in parts.PARTS}
    for f in b.GetFootprints():
        if f.GetReference() in desc:
            f.GetField(pcbnew.FIELD_T_DESCRIPTION).SetText(desc[f.GetReference()])
    pcbnew.ZONE_FILLER(b).Fill(b.Zones())
    b.Save(path)
    print('saved', path)


if __name__ == '__main__':
    main(sys.argv[1])
