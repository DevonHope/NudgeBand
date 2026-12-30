import pcbnew, sys
F=pcbnew.FromMM; V=lambda x,y: pcbnew.VECTOR2I(F(x),F(y))
path=sys.argv[1]; b=pcbnew.LoadBoard(path)
def near(a,x,y,d=0.02): return (a-V(x,y)).EuclideanNorm()<F(d)
for t in list(b.GetTracks()):
    if t.GetClass()=='PCB_VIA':
        if near(t.GetPosition(),111.73,108.75) and t.GetNetname()=='/GND': b.Delete(t)
    elif t.GetNetname()=='/GND' and (near(t.GetStart(),111.73,108.75) or near(t.GetEnd(),111.73,108.75)): b.Delete(t)
def via(x,y,net):
    v=pcbnew.PCB_VIA(b); v.SetPosition(V(x,y)); v.SetWidth(F(0.45)); v.SetDrill(F(0.3)); v.SetNet(b.FindNet(net)); b.Add(v)
def trk(pts,net,w=0.15):
    for (x0,y0),(x1,y1) in zip(pts,pts[1:]):
        t=pcbnew.PCB_TRACK(b); t.SetStart(V(x0,y0)); t.SetEnd(V(x1,y1)); t.SetWidth(F(w)); t.SetLayer(pcbnew.F_Cu); t.SetNet(b.FindNet(net)); b.Add(t)
ISX,ISY=[float(a) for a in (sys.argv[2] if len(sys.argv)>2 else '111.65,107.2').split(',')]
PTX,PTY=[float(a) for a in (sys.argv[3] if len(sys.argv)>3 else '111.6,108.9').split(',')]
via(ISX,ISY,'/ISENSE'); trk([(112.5625,107.6),(ISX+0.4,107.6),(ISX,ISY)],'/ISENSE')
via(PTX,PTY,'/PAD_TEMP'); trk([(112.5625,108.4),(PTX+0.5,108.4),(PTX,PTY)],'/PAD_TEMP')
for t in b.GetTracks(): t.SetLocked(True)
pcbnew.ZONE_FILLER(b).Fill(b.Zones()); b.Save(path); print('fixed')
