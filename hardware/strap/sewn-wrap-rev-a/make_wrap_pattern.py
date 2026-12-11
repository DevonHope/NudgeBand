#!/usr/bin/env python3
"""NudgeBand sewn wrap strap, rev A: a long thin stretch-fabric wrap with a pocket that
encloses the band pod on all sides.

Usage:  python3 make_wrap_pattern.py OUT_DIR
Writes  nudgeband-strap-wrap-pocket-rev-a.pdf  (print at 100 %)
        nudgeband-strap-wrap-pocket-rev-a-preview.png
Needs   reportlab, matplotlib

All lengths are finished millimetres measured along the strap from the ring end (y = 0),
unless a name ends in _CUT. Edit the constants below and re-run to change the pattern.
"""
import os, sys
from reportlab.lib.pagesizes import letter
from reportlab.lib.units import mm
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader

# ---- pod (band case rev H / I, strap loops included) ----------------------------------
POD_L, POD_W, POD_H = 54.2, 20.4, 10.7

# ---- strap geometry (finished) --------------------------------------------------------
SA      = 6.0    # seam allowance, long edges and both ends
HEM     = 8.0    # single-fold hem on the envelope edges
WT      = 19.0   # finished tail / tab width (fits a 20 mm ring)
WP      = 28.0   # finished pocket width (flat). Tube round = 56 vs pod round 62 -> ~10 % negative ease
TAB     = 12.0   # ring end folds round the ring bar here
Y_TAPER0= 24.0   # tab width ends, taper to pocket starts
P0      = 36.0   # pocket start stitch line
POCKET  = 60.0   # pocket length between stitch lines (pod path ~64 -> ~6 % negative ease)
P1      = P0 + POCKET
TAPER   = 12.0
Y_TAPER1= P1 + TAPER
PM      = (P0 + P1) / 2
OVERLAP = 20.0   # envelope overlap in the outer layer, centred on the pocket
B2_EDGE = PM - OVERLAP / 2   # finished (hemmed) edge of outer piece B2
B1_EDGE = PM + OVERLAP / 2   # finished (hemmed) edge of outer piece B1
HOOK    = 25.0   # hook tab length at the tail tip (outer face)
HOOK_IN = 3.0    # hook starts this far in from the finished tip
LOOP0   = TAPER + 1.0   # loop tape starts this far past the pocket end stitch line
LOOP_GAP = 5.0          # loop tape stops this far short of the hook
A_SIDE  = P0 - TAB      # ring bar to pocket start

# sizes: name, largest circumference the size closes round (mm). The smallest it fits
# follows from where the hook can still land fully on the loop tape.
SIZES = [("XS", 150), ("S", 165), ("M", 180), ("L", 200), ("XL", 220), ("Ankle", 270), ("Upper arm", 330)]

def width_at(y):
    """finished width at finished position y"""
    if y <= Y_TAPER0: return WT
    if y <= P0: return WT + (WP - WT) * (y - Y_TAPER0) / (P0 - Y_TAPER0)
    if y <= P1: return WP
    if y <= Y_TAPER1: return WP - (WP - WT) * (y - P1) / TAPER
    return WT

def size_rows():
    rows = []
    for name, W in SIZES:
        # s = distance along the strap past the pocket end stitch line (P1)
        tip_hook_end = (W - A_SIDE - POCKET) + HOOK + 3     # hook end on the tail, so at W the hook stops 3 mm short of the ring
        y_end = P1 + tip_hook_end + HOOK_IN                   # finished tail tip
        hook0 = tip_hook_end - HOOK
        loop1 = hook0 - LOOP_GAP
        loop_len = loop1 - LOOP0
        # check by brute force: ring at s = bp; the folded tail puts the hook on [2bp - tip, 2bp - hook0]
        ok = [bp / 2 for bp in range(0, int(4 * tip_hook_end))
              if 2 * (bp / 2) - tip_hook_end >= LOOP0 and 2 * (bp / 2) - hook0 <= loop1 and 2 * (bp / 2) - hook0 <= bp / 2 - 3]
        fit = (A_SIDE + POCKET + min(ok), A_SIDE + POCKET + max(ok))
        rows.append(dict(name=name, W=W, y_end=y_end,
                         A_cut=y_end + 2 * SA, B1_cut=(B1_EDGE + HEM) + SA,
                         B2_cut=y_end + SA - (B2_EDGE - HEM),
                         loop=loop_len, loop_y0=P1 + LOOP0, fit=fit))
    return rows

ROWS = size_rows()

# ============================ PDF =======================================================
def build_pdf(path, preview_png):
    c = canvas.Canvas(path, pagesize=letter)
    c.setTitle("NudgeBand sewn wrap strap with pod pocket, rev A")
    PW, PH = letter

    def line(x1, y1, x2, y2, dash=None, w=0.6, col=(0, 0, 0)):
        c.setStrokeColorRGB(*col); c.setLineWidth(w)
        c.setDash(*dash) if dash else c.setDash()
        c.line(x1 * mm, y1 * mm, x2 * mm, y2 * mm); c.setDash(); c.setStrokeColorRGB(0, 0, 0)

    def txt(x, y, s, size=7, rot=0, bold=False, col=(0, 0, 0), center=False):
        c.saveState(); c.setFillColorRGB(*col)
        c.setFont("Helvetica-Bold" if bold else "Helvetica", size)
        c.translate(x * mm, y * mm); c.rotate(rot)
        (c.drawCentredString if center else c.drawString)(0, 0, s); c.restoreState()

    def poly(pts, dash=None, w=0.9, col=(0, 0, 0), fill=None):
        c.setStrokeColorRGB(*col); c.setLineWidth(w)
        c.setDash(*dash) if dash else c.setDash()
        p = c.beginPath(); p.moveTo(pts[0][0] * mm, pts[0][1] * mm)
        for q in pts[1:]: p.lineTo(q[0] * mm, q[1] * mm)
        p.close()
        if fill: c.setFillColorRGB(*fill); c.drawPath(p, stroke=1, fill=1); c.setFillColorRGB(0, 0, 0)
        else: c.drawPath(p, stroke=1, fill=0)
        c.setDash(); c.setStrokeColorRGB(0, 0, 0)

    BASE = 40.0     # page y (mm) of finished y = 0
    def py(y): return BASE + y

    def outline(xc, y0, y1, extra=0.0):
        """points of a piece outline between finished y0..y1, widened by extra each side"""
        ys = sorted(set([y0, y1] + [v for v in (Y_TAPER0, P0, P1, Y_TAPER1) if y0 < v < y1]))
        right = [(xc + width_at(min(max(y, y0 + 1e-6), y1 - 1e-6)) / 2 + extra, py(y)) for y in ys]
        left = [(xc - width_at(min(max(y, y0 + 1e-6), y1 - 1e-6)) / 2 - extra, py(y)) for y in reversed(ys)]
        return right + left

    def piece(xc, cut0, cut1, fin0, fin1, title, sub, break_at=None):
        """cut0/cut1: cut ends (finished coords). fin0/fin1: finished ends (seam or fold)."""
        top = cut1 if break_at is None else break_at
        # cut line (solid) and seam line (dashed)
        poly(outline(xc, cut0, top, SA), w=1.0, fill=(0.97, 0.97, 0.97))
        sl0, sl1 = fin0, min(fin1, top)
        pts = outline(xc, sl0, sl1, 0)
        # draw only the long-edge seam lines + end seam where it is a seam
        n = len(pts) // 2
        right, left = pts[:n], pts[n:]
        for seg in (right, left):
            for (a, b_) in zip(seg[:-1], seg[1:]):
                line(a[0], a[1], b_[0], b_[1], dash=([2, 1.6],), w=0.5, col=(0.15, 0.3, 0.8))
        # centre line
        line(xc, py(cut0), xc, py(top), dash=([6, 2, 1, 2],), w=0.4, col=(0.4, 0.4, 0.4))
        # stretch arrow across the piece
        yy = py(cut0 + 25)
        hw = WT / 2 - 1
        line(xc - hw, yy, xc + hw, yy, w=0.5)
        for s in (-1, 1):
            line(xc + s * hw, yy, xc + s * (hw - 2), yy + 1.2, w=0.5)
            line(xc + s * hw, yy, xc + s * (hw - 2), yy - 1.2, w=0.5)
        txt(xc, yy + 1.8, "most stretch", 4.8, center=True)
        if break_at is not None:
            # zig-zag break + lengthen note
            x0 = xc - WT / 2 - SA - 2; x1 = xc + WT / 2 + SA + 2
            zz = [(x0 + i * (x1 - x0) / 8, py(top) + (1.5 if i % 2 else -1.5)) for i in range(9)]
            for a, b_ in zip(zz[:-1], zz[1:]): line(a[0], a[1], b_[0], b_[1], w=0.8)
            txt(xc, py(top) + 4, "LENGTHEN HERE", 5.5, bold=True, center=True)
            txt(xc, py(top) + 1.6 + 5.5, "straight, 31 mm wide", 5, center=True)
        txt(xc, py(cut0) - 5, title, 7.5, bold=True, center=True)
        txt(xc, py(cut0) - 8.5, sub, 5.6, center=True)

    def hmark(xc, y, label, side=1, col=(0, 0, 0), dash=None, w=0.7, full=True):
        hw = width_at(y) / 2 + SA
        line(xc - hw, py(y), xc + hw, py(y), dash=dash, w=w, col=col)
        if label:
            tx = xc + side * (hw + 1.5)
            if side > 0: txt(tx, py(y) - 0.9, label, 5, col=col)
            else:
                c.setFont("Helvetica", 5); wdt = c.stringWidth(label, "Helvetica", 5) / mm
                txt(tx - wdt, py(y) - 0.9, label, 5, col=col)

    RED, GRN, BLU = (0.8, 0.1, 0.1), (0.1, 0.5, 0.2), (0.15, 0.3, 0.8)

    # ----------------------------- page 1: pieces 1:1 ------------------------------------
    txt(12, 268, "NudgeBand sewn wrap strap with pod pocket, rev A: pattern pieces", 11, bold=True)
    txt(12, 263, "Print at 100 % (Actual size, no scaling). Check the box. Pieces are drawn as cut: solid = cut line, "
                 "blue dashes = 6 mm seam line.", 6.5)
    c.setLineWidth(0.8); c.rect(160 * mm, 236 * mm, 40 * mm, 20 * mm)
    txt(161, 232, "Check: this box is 40 x 20 mm", 6.5)
    line(160, 228.5, 185.4, 228.5, w=1); line(160, 227, 160, 230); line(185.4, 227, 185.4, 230)
    txt(161, 224.5, "1 inch", 6.5)

    XA, XB1, XB2 = 46, 112, 165
    # A: skin layer, ring end to "lengthen here"
    A_BREAK = Y_TAPER1 + 25
    piece(XA, -SA, None, 0, A_BREAK, "A  SKIN LAYER", "cut 1 (head shown)", break_at=A_BREAK)
    hmark(XA, 0, "ring end (finished)", -1, dash=([3, 1.5],))
    hmark(XA, TAB, "fold round ring bar", -1, col=GRN, dash=([1, 1],))
    hmark(XA, P0, "pocket stitch line 1", -1, col=RED, w=1.0)
    hmark(XA, P1, "pocket stitch line 2", -1, col=RED, w=1.0)
    txt(XA, py(PM) + 1, "POCKET", 6.5, bold=True, center=True, col=RED)
    txt(XA, py(PM) - 2.5, "pod sits here,", 5, center=True); txt(XA, py(PM) - 5, "pin side down", 5, center=True)
    txt(XA, py(PM) - 7.5, "on this layer", 5, center=True)
    # B1: outer layer, ring side, ends in hemmed envelope edge
    piece(XB1, -SA, B1_EDGE + HEM, 0, B1_EDGE, "B1  OUTER, RING END", "cut 1")
    hmark(XB1, 0, "", -1, dash=([3, 1.5],))
    hmark(XB1, TAB, "fold round ring bar", -1, col=GRN, dash=([1, 1],))
    hmark(XB1, P0, "pocket stitch line 1", -1, col=RED, w=1.0)
    hmark(XB1, B1_EDGE, "hem fold (8 mm)", -1, col=GRN, dash=([1, 1],))
    txt(XB1 - width_at(B1_EDGE) / 2 - SA - 15.5, py(B1_EDGE) - 3.5, "envelope edge", 5, col=GRN)
    txt(XB1, py(B1_EDGE + HEM / 2) - 1, "hem", 5, center=True)
    # B2: outer layer, tail side, starts at hemmed envelope edge
    piece(XB2, B2_EDGE - HEM, None, B2_EDGE, A_BREAK, "B2  OUTER, TAIL", "cut 1 (head shown)", break_at=A_BREAK)
    hmark(XB2, B2_EDGE, "hem fold (8 mm)", 1, col=GRN, dash=([1, 1],))
    txt(XB2 + width_at(B2_EDGE) / 2 + SA + 1.5, py(B2_EDGE) - 3.5, "envelope edge", 5, col=GRN)
    txt(XB2, py(B2_EDGE - HEM / 2) - 1, "hem", 5, center=True)
    hmark(XB2, P1, "pocket stitch line 2", 1, col=RED, w=1.0)
    hmark(XB2, P1 + LOOP0, "loop tape starts", 1, col=BLU)
    # loop tape outline on B2 (16 mm wide), up to the break
    line(XB2 - 8, py(P1 + LOOP0), XB2 - 8, py(A_BREAK - 1), w=0.6, col=BLU)
    line(XB2 + 8, py(P1 + LOOP0), XB2 + 8, py(A_BREAK - 1), w=0.6, col=BLU)
    txt(XB2, py(P1 + LOOP0 + 6), "LOOP TAPE", 5.5, bold=True, center=True, col=BLU)
    txt(XB2, py(P1 + LOOP0 + 3.5), "(right side)", 5, center=True, col=BLU)
    # overlap marks between B1 and B2 (where they meet on A)
    for yv, lab in ((B2_EDGE, "B2 edge"), (B1_EDGE, "B1 edge")):
        line(XA - WP / 2 - SA - 3, py(yv), XA - WP / 2 - SA, py(yv), w=0.6, col=GRN)
        txt(XA - WP / 2 - SA - 11, py(yv) - 0.9, lab, 4.8, col=GRN)
    # ring-end notch marker to line up A, B1
    # tail tip template (last 45 mm, used for A and B2)
    XT, TIP0 = 112, 150.0
    tip_len = 40.0
    def ty(v): return TIP0 + v        # page y of template (tip at top)
    c.setLineWidth(1.0); c.setFillColorRGB(0.97, 0.97, 0.97)
    c.rect((XT - WT / 2 - SA) * mm, ty(0) * mm, (WT + 2 * SA) * mm, (tip_len + SA) * mm, stroke=1, fill=1)
    c.setFillColorRGB(0, 0, 0)
    for xx in (XT - WT / 2, XT + WT / 2):
        line(xx, ty(0), xx, ty(tip_len), dash=([2, 1.6],), w=0.5, col=BLU)
    line(XT - WT / 2, ty(tip_len), XT + WT / 2, ty(tip_len), dash=([2, 1.6],), w=0.5, col=BLU)
    c.rect((XT - 8) * mm, ty(tip_len - HOOK_IN - HOOK) * mm, 16 * mm, HOOK * mm, stroke=1, fill=0)
    txt(XT, ty(tip_len - HOOK_IN - HOOK / 2) + 1, "HOOK", 5.5, bold=True, center=True, col=RED)
    txt(XT, ty(tip_len - HOOK_IN - HOOK / 2) - 2, "B2 only,", 4.8, center=True)
    txt(XT, ty(tip_len - HOOK_IN - HOOK / 2) - 4.2, "right side", 4.8, center=True)
    zz = [(XT - WT / 2 - SA - 2 + i * (WT + 2 * SA + 4) / 8, ty(0) + (1.5 if i % 2 else -1.5)) for i in range(9)]
    for a, b_ in zip(zz[:-1], zz[1:]): line(a[0], a[1], b_[0], b_[1], w=0.8)
    txt(XT, ty(tip_len + SA) + 3, "TAIL TIP", 7.5, bold=True, center=True)
    txt(XT, ty(0) - 5, "end of A and B2", 5.6, center=True)
    txt(XT, ty(0) - 8, "(square end, 6 mm seam)", 5.6, center=True)
    line(XT - 8, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), XT + 8, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), w=0.6, col=BLU)
    line(XT - 8, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), XT - 8, ty(0), w=0.6, col=BLU)
    line(XT + 8, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), XT + 8, ty(0), w=0.6, col=BLU)
    tx2 = XT + WT / 2 + SA + 1.5
    line(XT + 8, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), tx2 - 0.5, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP), w=0.4, col=BLU)
    txt(tx2, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP) - 0.9, "loop tape ends", 5, col=BLU)
    txt(tx2, ty(tip_len - HOOK_IN - HOOK - LOOP_GAP) - 3.2, "5 mm before hook", 5, col=BLU)

    # how to make the full length
    ly = 250
    txt(12, ly, "Full length of A and B2", 7.5, bold=True)
    tl = ["Tape paper so each piece is one long strip:",
          "head + straight 31 mm strip + tail tip.",
          "Cut lengths (end to end, mm):",
          ""]
    for i, s in enumerate(tl): txt(12, ly - 4 - i * 3.3, s, 5.8)
    yy = ly - 4 - len(tl) * 3.3
    txt(12, yy, "size", 5.8, bold=True); txt(30, yy, "A", 5.8, bold=True); txt(42, yy, "B2", 5.8, bold=True)
    for i, R in enumerate(ROWS):
        y2 = yy - 3.4 * (i + 1)
        txt(12, y2, R["name"], 5.8); txt(30, y2, f"{R['A_cut']:.0f}", 5.8); txt(42, y2, f"{R['B2_cut']:.0f}", 5.8)
    txt(12, yy - 3.4 * (len(ROWS) + 1) - 1, f"B1 is {ROWS[0]['B1_cut']:.0f} mm for every size.", 5.8)

    # legend
    lgy = 14
    line(12, lgy, 20, lgy, w=1.0); txt(21, lgy - 0.9, "cut line", 5.8)
    line(40, lgy, 48, lgy, dash=([2, 1.6],), w=0.5, col=BLU); txt(49, lgy - 0.9, "seam line (6 mm in)", 5.8)
    line(80, lgy, 88, lgy, w=1.0, col=RED); txt(89, lgy - 0.9, "pocket stitch line (sew across later)", 5.8)
    line(135, lgy, 143, lgy, dash=([1, 1],), w=0.7, col=GRN); txt(144, lgy - 0.9, "fold line", 5.8)
    txt(12, 8, "Fabric: 4-way stretch nylon/spandex tricot (15-20 % spandex). Lay the most stretch ACROSS the strap. "
                "Finished widths: tail 19 mm, pocket 28 mm.", 5.8)
    c.showPage()

    # ----------------------------- page 2: cutting list -----------------------------------
    y = 265
    txt(12, y, "Cutting list, materials and sizes", 11, bold=True); y -= 9
    txt(12, y, "Pick a size", 9, bold=True); y -= 5
    txt(12, y, "Measure round your wrist (or ankle / upper arm) where the band will sit, snug, not tight. Pick the size whose "
               "range covers it. If two sizes fit, take the", 6.8); y -= 3.6
    txt(12, y, "smaller one (less tail folded back). Across each range the 25 mm hook lands fully on the loop tape, "
               "in front of the ring.", 6.8); y -= 7
    cols = [12, 35, 62, 92, 112, 134, 160, 184]
    hdr = ["Size", "Fits (mm)", "Largest C", "A cut", "B1 cut", "B2 cut", "Loop tape", "Hook"]
    for x, h in zip(cols, hdr): txt(x, y, h, 6.8, bold=True)
    y -= 4.2
    for R in ROWS:
        v = [R["name"], f"{R['fit'][0]:.0f} - {R['fit'][1]:.0f}", f"{R['W']}", f"{R['A_cut']:.0f}",
             f"{R['B1_cut']:.0f}", f"{R['B2_cut']:.0f}", f"16 x {R['loop']:.0f}", f"16 x {HOOK:.0f}"]
        for x, s in zip(cols, v): txt(x, y, s, 6.8)
        y -= 4
    y -= 1
    txt(12, y, f"Lengths in mm, seam allowances included. Cut widths: 31 mm along the tail and tab, 40 mm at the pocket "
               f"(see page 1). Custom: cut A = C + {ROWS[0]['A_cut'] - ROWS[0]['W']:.0f},", 6.2); y -= 3.4
    txt(12, y, f"B2 = C + {ROWS[0]['B2_cut'] - ROWS[0]['W']:.0f}, loop tape = C - {ROWS[0]['W'] - ROWS[0]['loop']:.0f}, "
               f"where C is the largest circumference you want it to close round. It fits from about C/2 + {ROWS[0]['fit'][0] - ROWS[0]['W'] / 2:.0f} up to C.", 6.2)
    y -= 9
    txt(12, y, "Materials (one strap)", 9, bold=True); y -= 5
    mats = [
        "- Fabric: 4-way stretch nylon/spandex tricot (swimwear lining) or matte swim Lycra, 15-20 % spandex, about "
        "45 x 10 cm (60 x 10 cm for ankle/arm).",
        "  Smooth, thin and soft on skin. Light colour (white, pale grey) lets the case LED glow through; dark fabric hides it. "
        "No neoprene or padding.",
        "- Sew-on hook-and-loop, 16 mm (5/8 in) wide: loop tape from the table, and 25 mm of hook (the soft, "
        "low-profile kind if you can find it).",
        "- One rectangle ring or strap slide, 20 mm (3/4 in) inside width, at least 3 mm inside height. Plastic or "
        "stainless.",
        "- Polyester thread, ballpoint or stretch needle (70/10 or 75/11), a loop turner or long safety pin, "
        "fabric glue stick or wash-away tape.",
    ]
    for s in mats: txt(12, y, s, 6.6); y -= 3.8
    y -= 4
    txt(12, y, "Cut", 9, bold=True); y -= 5
    cuts = [
        "A   Skin layer      cut 1   head from page 1 + straight 31 mm strip + tail tip.  Plain, nothing sewn on it.",
        "B1  Outer, ring end cut 1   page 1, as drawn.",
        "B2  Outer, tail     cut 1   head from page 1 + straight 31 mm strip + tail tip.  Carries the loop tape "
        "and the hook.",
        "Mark on the wrong side with chalk or a wash-out pen: the red pocket stitch lines, the green fold lines, the "
        "loop tape start and the hook.",
        "Clip a 2 mm notch at each red pocket stitch line, in the seam allowance, so the layers line up.",
    ]
    for s in cuts: txt(12, y, s, 6.6); y -= 3.8
    # preview image
    if preview_png and os.path.exists(preview_png):
        img = ImageReader(preview_png); iw, ih = img.getSize()
        wmm = 188; hmm = wmm * ih / iw
        c.drawImage(img, 12 * mm, 14 * mm, wmm * mm, hmm * mm)
    c.showPage()

    # ----------------------------- page 3: sewing steps -----------------------------------
    L = [
        ("Sewing steps", 11, True),
        ("Use a narrow zigzag (1.5 wide, 2.5 long) or your machine's stretch stitch for every seam unless a step says "
         "straight stitch.", 6.8, False),
        ("", 4, False),
        ("1. Hem the envelope edges. On B1 and B2, fold the short envelope edge 8 mm to the wrong side on the green "
         "line and stitch 6 mm from the fold.", 6.8, False),
        ("2. Loop tape. On the RIGHT side of B2, centre the loop tape across the strap, starting at the 'loop tape starts' "
         "line, running toward the tail", 6.8, False),
        ("   and stopping 5 mm before the hook. Stitch round its edges. Keep it inside the seam lines (1.5 mm clear each side).", 6.8, False),
        ("3. Hook. On the RIGHT side of B2, at the tail tip, stitch the 25 mm hook piece 3 mm in from the seam line "
         "(see the tail tip template).", 6.8, False),
        ("4. Stack. Lay A right side UP. Lay B1 on it right side DOWN, ring ends level. Lay B2 right side DOWN, tail ends "
         "level, so its hemmed", 6.8, False),
        ("   edge overlaps B1's hemmed edge by 20 mm over the pocket (match the 'B1 edge' / 'B2 edge' marks on A). "
         "Pin or glue-baste the overlap", 6.8, False),
        ("   inside the seam allowance. (After turning, B1 ends up on the outside of the overlap and B2 under it.)",
         6.8, False),
        ("5. Sew all the way round, 6 mm in, both long edges and both short ends. Pivot at the corners. Trim corners "
         "and the tapers to 3 mm.", 6.8, False),
        ("6. Turn right side out through the envelope opening: tail first with a loop turner, then the ring end. "
         "Push out the corners.", 6.8, False),
        ("   Roll the edges so the seams sit exactly on the edge. Finger-press (nylon melts: no hot iron).", 6.8, False),
        ("7. Edge-stitch both long edges of the tail and the tab, 2 mm in, stopping 5 mm short of the pocket stitch lines. "
         "Leave the pocket edges", 6.8, False),
        ("   plain so they can stretch round the pod.", 6.8, False),
        ("8. Close the pocket ends. Straight stitch across the strap on both red pocket stitch lines, through both layers, "
         "backstitching at each", 6.8, False),
        ("   edge. Now the pocket is closed on all four sides and only the envelope opens.", 6.8, False),
        ("9. Ring. Slide the ring onto the ring end, fold the end 12 mm round the ring bar onto the OUTER side (B1), "
         "and stitch across twice:", 6.8, False),
        ("   once 2 mm from the ring and once 2 mm from the folded end, or a box-X.", 6.8, False),
        ("10. Pod. Push the pod into the pocket through the envelope, wrist cover (pin windows, motor) DOWN against "
         "layer A, strap loops along", 6.8, False),
        ("    the strap. Smooth the outer flaps closed over it.", 6.8, False),
        ("", 4, False),
        ("Wearing", 9, True),
        ("- Layer A goes against your skin. Wrap the tail round, pass it up through the ring from underneath, pull "
         "snug and fold it back so the hook", 6.8, False),
        ("  presses onto the loop tape. One finger should slide under the strap. The ring sits beside the pod on the "
         "back of your wrist, not underneath.", 6.8, False),
        ("- The motor sits on the skin through one thin layer of tricot, and the snug pocket holds the pod flat, so the "
         "buzz still reaches you.", 6.8, False),
        ("  Don't add interfacing, padding or a second fabric layer on the skin side.", 6.8, False),
        ("", 4, False),
        ("Docking and charging", 9, True),
        ("- The dock's spring pins and magnets need the bare case, so take the pod out to charge: lift the top flap of the "
         "envelope, tip one end", 6.8, False),
        ("  of the pod out through the opening and slide it free. The strap never goes on the dock.", 6.8, False),
        ("- A light fabric lets the case LED glow through. With a dark fabric, check the band's status in the app.",
         6.8, False),
        ("", 4, False),
        ("Notes and checks", 9, True),
        (f"- Pod size used: {POD_L} x {POD_W} x {POD_H} mm (case rev H / I, strap loops included). Pocket: "
         f"{POCKET:.0f} mm long, {WP:.0f} mm wide flat, about", 6.8, False),
        ("  6 % shorter and 10 % smaller round than the pod, so the fabric grips it. If your fabric has less stretch, "
         "cut the pocket 2 mm wider each side.", 6.8, False),
        ("- Make a test pocket first from scraps (A and B1/B2 heads only, no tail) to check the fit with your fabric.",
         6.8, False),
        ("- If the pod works loose at night, add a 10 mm hook-and-loop dot inside the envelope overlap, or one snap.",
         6.8, False),
        ("- Care: take the pod out, hand wash cool, dry flat. Close the hook on its loop before washing so it doesn't "
         "catch.", 6.8, False),
        ("- Generator: make_wrap_pattern.py (edit the constants and re-run).", 6.8, False),
    ]
    y = 266
    for s, sz, b in L:
        txt(12, y, s, sz, bold=b); y -= sz * 0.5 + 1.9
    c.showPage(); c.save()

# ============================ preview ===================================================
def build_preview(path):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from matplotlib.patches import Rectangle, FancyBboxPatch, Circle, Polygon, Arc
    import numpy as np
    R = [r for r in ROWS if r["name"] == "M"][0]
    fig = plt.figure(figsize=(12, 5.2), dpi=150)
    # --- flat view, outer face
    ax = fig.add_axes([0.02, 0.52, 0.96, 0.44])
    ax.set_aspect("equal"); ax.axis("off")
    ys = np.linspace(0, R["y_end"], 600)
    w = np.array([width_at(v) for v in ys])
    ax.fill_between(ys, -w / 2, w / 2, color="#e9eef5", ec="#334", lw=1.2)
    ax.add_patch(Rectangle((PM - POD_L / 2, -POD_W / 2), POD_L, POD_W, fill=False, ls="--", ec="#555", lw=1))
    ax.text(PM, -POD_W / 2 - 4, "pod inside", ha="center", va="top", fontsize=7, color="#555")
    for yv in (P0, P1): ax.plot([yv, yv], [-WP / 2, WP / 2], color="#c22", lw=1.2)
    ax.add_patch(Rectangle((B2_EDGE, -WP / 2), OVERLAP, WP, color="#9ab", alpha=0.45))
    ax.text(PM, WP / 2 + 2, "envelope opening\n(20 mm overlap)", ha="center", va="bottom", fontsize=7)
    ax.add_patch(Rectangle((P1 + LOOP0, -8), R["loop"], 16, color="#7aa7d8", alpha=0.7))
    ax.text(P1 + LOOP0 + R["loop"] / 2, 0, "loop tape", ha="center", va="center", fontsize=7)
    ax.add_patch(Rectangle((R["y_end"] - HOOK_IN - HOOK, -8), HOOK, 16, color="#d88", alpha=0.85))
    ax.text(R["y_end"] - HOOK_IN - HOOK / 2, 0, "hook", ha="center", va="center", fontsize=7)
    ax.add_patch(Rectangle((TAB - 2.5, -12.5), 5, 25, fill=False, ec="#333", lw=2))
    ax.text(TAB, WT / 2 + 6, "ring", ha="center", fontsize=7)
    ax.text(R["y_end"] / 2, -WP / 2 - 13,
            f"Outer face, flat (size M, fits {R['fit'][0]:.0f}-{R['fit'][1]:.0f} mm). Red = pocket ends sewn shut. Tail 19 mm wide, pocket 28 mm.",
            ha="center", fontsize=8)
    ax.set_xlim(-8, R["y_end"] + 8); ax.set_ylim(-WP / 2 - 18, WP / 2 + 14)
    # --- section across the pocket
    ax2 = fig.add_axes([0.03, 0.02, 0.34, 0.46]); ax2.set_aspect("equal"); ax2.axis("off")
    ax2.add_patch(FancyBboxPatch((-POD_W / 2 + 0.8, 0.8), POD_W - 1.6, POD_H - 1.6,
                                 boxstyle="round,pad=0.8", fc="#ccd", ec="#334"))
    ax2.add_patch(Rectangle((-6, 0.6), 12, 3.3, fc="#a88", ec="none"))
    ax2.text(0, 2.2, "motor", ha="center", va="center", fontsize=6.5)
    ax2.text(0, 7.6, "pod", ha="center", fontsize=7)
    t = 0.6
    ax2.add_patch(FancyBboxPatch((-POD_W / 2 - t + 0.8, -t + 0.8), POD_W + 2 * t - 1.6, POD_H + 2 * t - 1.6,
                                 boxstyle="round,pad=0.8", fill=False, ec="#2a5", lw=2))
    ax2.plot([-16, 16], [-t - 0.3, -t - 0.3], color="#b97", lw=6, alpha=0.5)
    ax2.text(0, -3.8, "skin: one thin layer A over the motor", ha="center", fontsize=7)
    ax2.text(0, POD_H + 2.0, "outer layers B1 / B2 (envelope)", ha="center", fontsize=7)
    ax2.set_xlim(-18, 18); ax2.set_ylim(-6, POD_H + 5)
    ax2.set_title("Section across the pocket", fontsize=8)
    # --- worn view
    ax3 = fig.add_axes([0.42, 0.02, 0.56, 0.46]); ax3.set_aspect("equal"); ax3.axis("off")
    rx, ry = 32, 22
    th = np.linspace(0, 2 * np.pi, 300)
    ax3.fill(rx * np.cos(th), ry * np.sin(th), color="#f1d9c6", ec="#a87")
    ax3.text(0, 0, "wrist", ha="center", va="center", fontsize=8)
    ax3.plot((rx + 1) * np.cos(th), (ry + 1) * np.sin(th), color="#2a5", lw=2.4)
    ax3.add_patch(Rectangle((-POD_L / 2 * 0.62, ry + 1), POD_L * 0.62, POD_H * 0.7, fc="#ccd", ec="#2a5", lw=2))
    ax3.text(0, ry + 1 + POD_H * 0.35, "pod in pocket", ha="center", va="center", fontsize=6.5)
    a = np.deg2rad(35)
    ax3.add_patch(Rectangle(((rx + 1) * np.cos(a) - 1.5, (ry + 1) * np.sin(a) - 2), 4, 4, fill=False, ec="#333", lw=2))
    ax3.text((rx + 1) * np.cos(a) + 5, (ry + 1) * np.sin(a) + 1, "ring", fontsize=7)
    tt = np.linspace(np.deg2rad(34), np.deg2rad(-30), 40)
    ax3.plot((rx + 3.4) * np.cos(tt), (ry + 3.4) * np.sin(tt), color="#2a5", lw=2.4)
    ax3.add_patch(Rectangle(((rx + 3.4) * np.cos(np.deg2rad(-30)) - 2, (ry + 3.4) * np.sin(np.deg2rad(-30)) - 1),
                            4, 3, color="#d88"))
    ax3.text(rx + 8, -6, "tail goes up through the ring,\nfolds back down; hook\npresses onto the loop tape", fontsize=6.5)
    ax3.text(-rx - 14, -ry - 1, "skin layer A all round", fontsize=6.5)
    ax3.set_xlim(-48, 60); ax3.set_ylim(-26, 38)
    ax3.set_title("Worn: ring beside the pod, nothing hard under the wrist", fontsize=8)
    fig.savefig(path, dpi=150); plt.close(fig)

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(out, exist_ok=True)
    png = os.path.join(out, "nudgeband-strap-wrap-pocket-rev-a-preview.png")
    pdf = os.path.join(out, "nudgeband-strap-wrap-pocket-rev-a.pdf")
    build_preview(png)
    build_pdf(pdf, png)
    for R in ROWS:
        print(f"{R['name']:10s} C {R['W']}  fits {R['fit'][0]:.0f}-{R['fit'][1]:.0f}  "
              f"A {R['A_cut']:.0f}  B1 {R['B1_cut']:.0f}  B2 {R['B2_cut']:.0f}  loop {R['loop']:.0f}")
