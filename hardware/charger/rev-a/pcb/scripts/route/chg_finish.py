import pcbnew, sys, re, subprocess
F=pcbnew.FromMM
path, ses = sys.argv[1], sys.argv[2]
b=pcbnew.LoadBoard(path)
print('ses', pcbnew.ImportSpecctraSES(b, ses))
pcbnew.ZONE_FILLER(b).Fill(b.Zones())
b.Save(path)
# remove dangling tracks/vias that DRC reports, until none
for it in range(8):
    subprocess.run(['kicad-cli','pcb','drc','-o','/tmp/d.rpt',path],capture_output=True)
    txt=open('/tmp/d.rpt').read()
    pts=[]
    for m in re.finditer(r'\[(track_dangling|via_dangling)\][^\n]*\n[^\n]*\n\s*@\(([\d.]+) mm, ([\d.]+) mm\)', txt):
        pts.append((float(m.group(2)),float(m.group(3))))
    if not pts: break
    b=pcbnew.LoadBoard(path)
    n=0
    for t in list(b.GetTracks()):
        for x,y in pts:
            p=pcbnew.VECTOR2I(F(x),F(y))
            if (t.GetClass()=='PCB_VIA' and (t.GetPosition()-p).EuclideanNorm()<F(0.02)) or (t.GetClass()!='PCB_VIA' and (( t.GetStart()-p).EuclideanNorm()<F(0.02) or (t.GetEnd()-p).EuclideanNorm()<F(0.02) or t.HitTest(p,0))):
                b.Delete(t); n+=1; break
    pcbnew.ZONE_FILLER(b).Fill(b.Zones()); b.Save(path); print('removed dangling', n)
