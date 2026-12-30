import pcbnew, sys
b=pcbnew.LoadBoard(sys.argv[1]); x,y,sz=map(float,sys.argv[2:5])
for d in list(b.GetDrawings()):
    if d.GetClass()!='PCB_TEXT': continue
    if d.GetText() in ('P1 CLK','P2 DIO','GND P3','VIN P4'): b.Delete(d); continue
    if 'charger rev A' in d.GetText():
        d.SetText('NudgeBand charger rev A'); d.SetPosition(pcbnew.VECTOR2I(pcbnew.FromMM(x),pcbnew.FromMM(y))); d.SetTextAngleDegrees(0)
        d.SetTextSize(pcbnew.VECTOR2I(pcbnew.FromMM(sz),pcbnew.FromMM(sz))); d.SetTextThickness(pcbnew.FromMM(0.12))
b.Save(sys.argv[1])
