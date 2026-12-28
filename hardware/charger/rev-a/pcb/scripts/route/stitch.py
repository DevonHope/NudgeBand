import pcbnew, sys, math
F=pcbnew.FromMM; T=pcbnew.ToMM
path=sys.argv[1]
b=pcbnew.LoadBoard(path)
filler=pcbnew.ZONE_FILLER(b); filler.Fill(b.Zones())
VIA_D, VIA_H, CL = 0.45, 0.3, 0.2
gnd=b.FindNet('/GND')
# obstacles: non-GND copper on any layer (tracks, vias, pads), as (shape, layerset)
obs=[]
for t in b.GetTracks():
    if t.GetNetname()=='/GND': continue
    obs.append(t)
pads=[p for m in b.GetFootprints() for p in m.Pads() if p.GetNetname()!='/GND']
holes=[p for m in b.GetFootprints() for p in m.Pads() if p.HasHole()]
def ok(x,y):
    P=pcbnew.VECTOR2I(F(x),F(y))
    r=F(VIA_D/2+CL)
    for t in obs:
        if t.HitTest(P, r): return False
    for p in pads:
        for L in (pcbnew.F_Cu,pcbnew.B_Cu):
            if p.IsOnLayer(L) and p.GetEffectivePolygon(L).Collide(P, r): return False
    for p in holes:
        if (p.GetPosition()-P).EuclideanNorm() < F(VIA_D/2+0.5+p.GetDrillSize().x/2/1e6): return False
    # GND vias too close (keep 0.2 hole-hole)
    for t in b.GetTracks():
        if t.GetClass()=='PCB_VIA' and (t.GetPosition()-P).EuclideanNorm()<F(VIA_D+0.2): return False
    # edge
    e=b.GetBoardEdgesBoundingBox()
    return True
added=0
for z in b.Zones():
    if z.GetNetname()!='/GND' or z.GetIsRuleArea(): continue
    for L in (pcbnew.F_Cu, pcbnew.B_Cu):
        if not z.IsOnLayer(L): continue
        polys=z.GetFilledPolysList(L)
        for i in range(polys.OutlineCount()):
            sp=pcbnew.SHAPE_POLY_SET(); sp.AddOutline(polys.Outline(i))
            for h in range(polys.HoleCount(i)): sp.AddHole(polys.Hole(i,h))
            has=any(t.GetClass()=='PCB_VIA' and t.GetNetname()=='/GND' and sp.Contains(t.GetPosition()) for t in b.GetTracks())
            if has: continue
            bb=sp.BBox(); done=False
            # deflate so the via sits inside the island
            sh=pcbnew.SHAPE_POLY_SET(sp); sh.Deflate(F(VIA_D/2), pcbnew.CORNER_STRATEGY_ROUND_ALL_CORNERS if hasattr(pcbnew,'CORNER_STRATEGY_ROUND_ALL_CORNERS') else 0, F(0.01))
            if sh.OutlineCount()==0: continue
            step=F(0.05); y=bb.GetTop()
            while y<bb.GetBottom() and not done:
                x=bb.GetLeft()
                while x<bb.GetRight():
                    P=pcbnew.VECTOR2I(x,y)
                    if sh.Contains(P) and ok(T(x),T(y)):
                        v=pcbnew.PCB_VIA(b); v.SetPosition(P); v.SetWidth(F(VIA_D)); v.SetDrill(F(VIA_H)); v.SetNet(gnd)
                        b.Add(v); added+=1; done=True; print('via', L, round(T(x),2), round(T(y),2)); break
                    x+=step
                y+=step
filler.Fill(b.Zones()); b.Save(path); print('added', added)
