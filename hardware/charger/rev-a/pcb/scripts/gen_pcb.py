"""Build nudgeband-charger-rev-a.kicad_pcb from the dock rev C board (KiCad 10 Python).

The RP2040 core (U1 RP2040, U2 flash, Y1, J1 USB-C, U3 ESD, F1, U4 3.3 V, SW1 and their passives) is kept where it
was placed and routed on dock rev C, which passed bring-up. The dock-only parts (1.8 V level shifters, spring pins,
band supply switch, 1.8 V LDO, SWD test pads) and their tracks go. The coil driver, tank, sense and NTC parts are
added at NEW_POS and routed afterwards (route.sh: Specctra export, Freerouting, import, then DRC).
usage: gen_pcb.py OUT.kicad_pcb"""
import os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import pcbnew, parts
F, T = pcbnew.FromMM, pcbnew.ToMM
P = lambda x, y: pcbnew.VECTOR2I(F(x), F(y))
D = os.path.normpath(os.path.join(HERE, '..'))
DOCK = os.path.normpath(os.path.join(D, '..', '..', '..', 'dock', 'rev-c', 'pcb', 'dock-pcb-rev-c.kicad_pcb'))
FPL = os.environ.get('KICAD_FOOTPRINT_DIR', '/usr/share/kicad/footprints')
# charger ref -> the dock rev C footprint it takes over (same footprint, kept in place with its routing)
TAKE = {'D1': 'D2', 'R13': 'R14', 'D2': 'D1', 'R14': 'R13'}
# dock nets renamed on the kept tracks (the green charge LED takes the dock's GPIO16 LED and its routing)
NETMAP = {'/LED_ACT': '/LED_CHG', '/LED_ACT_K': '/LED_CHG_K', '/LED_USB_K': '/LED_FAULT_K'}
TITLE_AT = (106.0, 104.0)   # board name on F.Silkscreen, clear of the coil pads
CLEAR_X = 123.6   # dock copper right of this goes (level shifters, spring pins, band switch)
# new parts: ref -> (x, y, rotation)
NEW_POS = {
    'U6': (127.4, 107.2, 0), 'R22': (124.3, 103.2, 90), 'C27': (131.2, 102.6, 0), 'C28': (132.0, 105.4, 90), 'C29': (132.0, 107.6, 90),
    'C30': (134.2, 103.8, 90), 'C31': (136.1, 103.8, 90), 'C32': (137.7, 103.8, 90),
    'TP5': (137.6, 108.0, 0), 'TP6': (137.6, 112.4, 0),
    'D3': (134.6, 109.2, 90), 'C33': (134.6, 112.0, 90), 'R23': (133.2, 112.0, 90), 'R24': (132.0, 112.0, 90),
    'TH1': (130.6, 111.2, 90), 'R25': (128.4, 113.2, 0), 'C34': (128.4, 114.3, 0),
    'R20': (129.4, 119.6, 0), 'U5': (130.2, 116.6, 0), 'C26': (132.8, 116.6, 90), 'R21': (127.2, 116.4, 90), 'C25': (126.2, 116.4, 90),
}


def stage1(out):
    """drop the dock footprints the charger doesn't take over, rename the ones it does"""
    want = {p[0]: p for p in parts.PARTS if p[0] not in getattr(parts, 'OFFBOARD', ())}
    b = pcbnew.LoadBoard(DOCK)
    fpname = {f.GetReference(): f.GetFPIDAsString().split(':')[-1] for f in b.GetFootprints()}
    keep_src = {TAKE.get(r, r): r for r, p in want.items() if fpname.get(TAKE.get(r, r)) == p[3].split(':')[-1]}
    for f in [f for f in b.GetFootprints() if f.GetReference() not in keep_src]:
        b.Delete(f)
    b.Save(out)
    b = None
    b = pcbnew.LoadBoard(out)
    fps = list(b.GetFootprints())
    for f in fps:   # two loops: TAKE swaps refs
        f.SetReference('~' + keep_src[f.GetReference()])
    for f in fps:
        f.SetReference(f.GetReference()[1:])
    b.Save(out)


ADD_NEW = False


def stage4(out):
    """add the new footprints (after the cleanup, so leftover dock copper can't be mistaken for their connections)"""
    global ADD_NEW
    ADD_NEW = True
    stage2(out, fill=True)


def stage2(out, fill=False):
    """nets and fields for the kept footprints; drop tracks on nets the charger doesn't have"""
    want = {p[0]: p for p in parts.PARTS if p[0] not in getattr(parts, 'OFFBOARD', ())}
    b = pcbnew.LoadBoard(out)
    kept = {f.GetReference(): f for f in b.GetFootprints()}
    nets = {}
    def net(n):
        n = '/' + n
        if n not in nets:
            ni = b.FindNet(n)
            if ni is None:
                ni = pcbnew.NETINFO_ITEM(b, n); b.Add(ni)
            nets[n] = ni
        return nets[n]
    for oldn, newn in NETMAP.items():
        for t in b.GetTracks():
            if t.GetNetname() == oldn:
                t.SetNet(net(newn[1:]))
    allnets = {'/' + n for p in want.values() for n in p[6].values()}
    for ref, (r, libid, val, fp, lcsc, mpn, pinnets, ncs, desc) in want.items():
        if ref in kept:
            m = kept[ref]
            m.SetFPIDAsString(fp)
        elif not ADD_NEW:
            continue
        else:
            lib, name = fp.split(':')
            m = pcbnew.FootprintLoad(os.path.join(D, 'charger.pretty') if lib == 'charger' else os.path.join(FPL, lib + '.pretty'), name)
            m.SetFPIDAsString(fp); m.SetReference(ref)
            x, y, rot = NEW_POS[ref]
            m.SetPosition(P(x, y)); m.SetOrientationDegrees(rot)
            m.Reference().SetLayer(pcbnew.F_Fab)
            b.Add(m)
        m.SetValue(val)
        for k, v in (('LCSC', lcsc), ('MPN', mpn)):
            if v:
                m.SetField(k, v); m.GetField(k).SetVisible(False)
        m.GetField(pcbnew.FIELD_T_DESCRIPTION).SetText(desc)
        m.SetDNP(ref in parts.DNP)
        if ref in parts.DNP or ref.startswith('TP'):
            m.SetExcludedFromBOM(True); m.SetExcludedFromPosFiles(True)
        for pad in m.Pads():
            n = pinnets.get(pad.GetNumber())
            if n:
                pad.SetNet(net(n))
            elif pad.GetNumber():
                pad.SetNetCode(0)
    for t in [t for t in b.GetTracks() if t.GetNetname() not in allnets]:
        b.Delete(t)
    for d in b.GetDrawings():
        if d.GetClass() == 'PCB_TEXT' and 'dock' in d.GetText().lower():
            d.SetText(d.GetText().replace('dock', 'charger').replace('Dock', 'Charger').replace('DOCK', 'CHARGER').replace('rev C', 'rev A').replace('WakeBand', 'NudgeBand'))
            if 'charger rev A' in d.GetText():
                d.SetPosition(pcbnew.VECTOR2I(pcbnew.FromMM(TITLE_AT[0]), pcbnew.FromMM(TITLE_AT[1]))); d.SetTextAngleDegrees(0)
    tb = b.GetTitleBlock()
    tb.SetTitle('NudgeBand inductive charger rev A'); tb.SetRevision('A'); tb.SetDate('2026-12-28')
    if fill:
        pcbnew.ZONE_FILLER(b).Fill(b.Zones())
    b.Save(out)


def stage3(out):
    """drop copper islands left where dock parts were: tracks and vias (GND aside, it has the pours) that no
    longer reach any pad, then dangling stubs, until nothing changes"""
    b = pcbnew.LoadBoard(out)
    # the right-hand part of the board (x > CLEAR_X) is rebuilt for the coil driver: clear all its dock copper
    for t in list(b.GetTracks()):
        pts = [t.GetPosition()] if t.GetClass() == 'PCB_VIA' else [t.GetStart(), t.GetEnd()]
        if any(T(p.x) > CLEAR_X for p in pts):
            b.Delete(t)
    b.Save(out)
    b = pcbnew.LoadBoard(out)
    for t in [t for t in b.GetTracks() if t.GetClass() != 'PCB_VIA' and (t.GetEnd() - t.GetStart()).EuclideanNorm() < F(0.05)]:
        b.Delete(t)   # zero-length jogs make dangling ends look connected
    pads = [p for f in b.GetFootprints() for p in f.Pads()]
    def W(t):
        return t.GetWidth(pcbnew.F_Cu) if t.GetClass() == 'PCB_VIA' else t.GetWidth()
    def ends(t):
        return [t.GetPosition()] if t.GetClass() == 'PCB_VIA' else [t.GetStart(), t.GetEnd()]
    def layers(t):
        return None if t.GetClass() == 'PCB_VIA' else t.GetLayer()
    def touch(t, u):   # does u touch one of t's ends (on a shared layer)?
        lt, lu = layers(t), layers(u)
        for pt in ends(t):
            if u.GetClass() == 'PCB_VIA':
                if (u.GetPosition() - pt).EuclideanNorm() <= W(u) // 2 + W(t) // 2:
                    return True
            elif (lt is None or lt == lu) and u.HitTest(pt, W(t) // 2 if t.GetClass() == 'PCB_VIA' else 0):
                return True
        return False
    while True:
        items = [t for t in b.GetTracks() if t.GetNetname() != '/GND']
        adj = {id(t): [] for t in items}
        for a in items:
            for c in items:
                if a is not c and a.GetNetname() == c.GetNetname() and (touch(a, c) or touch(c, a)):
                    adj[id(a)].append(c)
        npads = {}
        for t in items:
            n = 0
            for pt in ends(t):
                for p in pads:
                    if p.GetNetname() == t.GetNetname() and p.HitTest(pt) and (layers(t) is None or p.IsOnLayer(layers(t))):
                        n += 1
            npads[id(t)] = n
        seen, dead = set(), []
        for t in items:
            if id(t) in seen:
                continue
            comp, stack = [], [t]
            seen.add(id(t))
            while stack:
                x = stack.pop(); comp.append(x)
                for y in adj[id(x)]:
                    if id(y) not in seen:
                        seen.add(id(y)); stack.append(y)
            if sum(npads[id(x)] for x in comp) < 2:
                dead += comp   # touches no pad or only one: a leftover branch
        # stubs: a track end that touches nothing (GND tracks too)
        allt = list(b.GetTracks())
        for t in [t for t in allt if t.GetNetname() == '/GND'] + items:
            if t.GetClass() != 'PCB_VIA' and t not in dead:
                for pt in ends(t):
                    ok = any(p.GetNetname() == t.GetNetname() and p.HitTest(pt) and p.IsOnLayer(t.GetLayer()) for p in pads) or \
                         any(u is not t and u.GetNetname() == t.GetNetname() and
                             ((u.GetClass() == 'PCB_VIA' and (u.GetPosition() - pt).EuclideanNorm() <= u.GetWidth(pcbnew.F_Cu) // 2) or
                              (u.GetClass() != 'PCB_VIA' and u.GetLayer() == t.GetLayer() and u.HitTest(pt, 0))) for u in allt)
                    if not ok and t.GetNetname() == '/GND':
                        ok = True   # GND ends on the pours: keep
                    if not ok:
                        dead.append(t); break
        if not dead:
            break
        for t in dead:
            b.Delete(t)
        b.Save(out)
        b = pcbnew.LoadBoard(out)
        pads = [p for f in b.GetFootprints() for p in f.Pads()]
    pcbnew.ZONE_FILLER(b).Fill(b.Zones())
    b.Save(out)


def main(out):
    import subprocess
    for st in ('stage1', 'stage2', 'stage3', 'stage4'):
        subprocess.check_call([sys.executable, __file__, out, st])
    print('wrote', out)


if __name__ == '__main__':
    if len(sys.argv) > 2:
        globals()[sys.argv[2]](sys.argv[1])
    else:
        main(sys.argv[1])
