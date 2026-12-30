import pcbnew, sys
F=pcbnew.FromMM; V=lambda x,y: pcbnew.VECTOR2I(F(x),F(y))
b=pcbnew.LoadBoard(sys.argv[1]); net=sys.argv[2]; w=float(sys.argv[3]); pts=[tuple(map(float,p.split(','))) for p in sys.argv[4:]]
for (x0,y0),(x1,y1) in zip(pts,pts[1:]):
    t=pcbnew.PCB_TRACK(b); t.SetStart(V(x0,y0)); t.SetEnd(V(x1,y1)); t.SetWidth(F(w)); t.SetLayer(pcbnew.F_Cu); t.SetNet(b.FindNet(net)); b.Add(t)
pcbnew.ZONE_FILLER(b).Fill(b.Zones()); b.Save(sys.argv[1])
