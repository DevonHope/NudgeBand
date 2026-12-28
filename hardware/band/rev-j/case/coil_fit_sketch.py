"""Plan + section sketch: does the receiver coil fit in the band case (rev I geometry)?
Numbers come from hardware/band/rev-a..rev-i case scripts and READMEs; this is a 2D check, not the case model.
    python3 coil_fit_sketch.py   -> nudgeband-rev-j-coil-fit.png
"""
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import Rectangle, Circle

BOARD = (100.0, 133.0, 100.0, 115.0)
CAV = (99.85, 133.15, 99.85, 115.15)          # board pocket = cover inner wall (rev A CLR 0.15)
OUTER_Y = (97.85, 117.15)                      # 19.3 mm case
CELL = (106.75, 124.0, 102.5, 112.5)           # 17.25 x 10 (rev E)
LRA_C, LRA_R = (128.75, 107.5), 4.25
OLD_MAG = ((112.5, 107.5), (120.5, 107.5))     # rev E-I under-cell magnets, removed in rev J
END_MAG = ((137.0, 101.5), (137.0, 113.5))     # rev I end magnets, kept
CARRIER = (130.4, 132.6, 99.95, 115.05)
ANT = (100.0, 104.2, 109.1, 115.0)
COIL_C, COIL_D = (115.4, 107.5), 15.0          # Wurth 760308101219 (15 +-0.5 mm)
FERRITE = 16.0

fig, (ax, bx) = plt.subplots(2, 1, figsize=(11, 9.5), gridspec_kw=dict(height_ratios=[1.15, 1]))
ax.set_title("Plan, wrist side up (cover floor): receiver coil under the cell", loc="left")
ax.add_patch(Rectangle((96.5, OUTER_Y[0]), 45.0, OUTER_Y[1] - OUTER_Y[0], fc="#f2f2f2", ec="k", lw=1, label="case outline (approx.)"))
ax.add_patch(Rectangle((CAV[0], CAV[2]), CAV[1] - CAV[0], CAV[3] - CAV[2], fc="none", ec="k", ls="--", lw=0.8, label="cover inner wall (15.3 mm)"))
ax.add_patch(Rectangle((ANT[0], ANT[2]), ANT[1] - ANT[0], ANT[3] - ANT[2], fc="#ffe0e0", ec="r", lw=0.8, label="antenna keep-out"))
ax.add_patch(Rectangle((CELL[0], CELL[2]), CELL[1] - CELL[0], CELL[3] - CELL[2], fc="#d9e8ff", ec="b", lw=1, label="cell 17.25 x 10"))
ax.add_patch(Rectangle((COIL_C[0] - FERRITE / 2, COIL_C[1] - 7.65), FERRITE, 15.3, fc="none", ec="#555", ls=":", lw=1.2, label="ferrite 16 x 15.3 (cut to fit)"))
ax.add_patch(Circle(COIL_C, COIL_D / 2, fc="#ffd27f", ec="#b36b00", alpha=0.6, lw=1.5, label="coil Ø15 x 0.6"))
ax.add_patch(Circle(LRA_C, LRA_R, fc="#e0e0e0", ec="k", lw=1, label="motor Ø8.5 envelope"))
ax.add_patch(Rectangle((CARRIER[0], CARRIER[2]), CARRIER[1] - CARRIER[0], CARRIER[3] - CARRIER[2], fc="#d8f0d8", ec="g", lw=1, label="contact carrier (dock pins kept)"))
for x, y in OLD_MAG:
    ax.add_patch(Circle((x, y), 2.0, fc="none", ec="r", ls="--", lw=1.2))
ax.plot([], [], "o", mfc="none", mec="r", ls="none", label="rev I under-cell magnets: removed")
for x, y in END_MAG:
    ax.add_patch(Circle((x, y), 2.0, fc="#777", ec="k"))
ax.plot([], [], "o", color="#777", ls="none", label="end magnets Ø4x1.5: kept")
ax.annotate("", (COIL_C[0] - 7.5, 99.2), (COIL_C[0] + 7.5, 99.2), arrowprops=dict(arrowstyle="<->"))
ax.text(COIL_C[0], 98.6, "15.0 (wall 15.3: 0.15 a side; +0.2 mm relief in the wall if the coil is at +0.5 tol.)", ha="center", va="top", fontsize=8)
ax.annotate("3.7 mm to antenna", (104.2, 111.0), (99.0, 119.5), fontsize=8, arrowprops=dict(arrowstyle="->"))
ax.annotate("12 mm coil edge\nto end magnets", (135.0, 107.5), (136.0, 119.5), fontsize=8, arrowprops=dict(arrowstyle="->"))
ax.set_xlim(95, 143); ax.set_ylim(96, 121); ax.set_aspect("equal"); ax.set_xlabel("x (mm, board coords)")
ax.legend(loc="upper left", bbox_to_anchor=(1.01, 1.0), fontsize=8, frameon=False)

bx.set_title("Section through the cell centre (z up from the wrist face): rev I vs rev J", loc="left")
def stack(x0, items, title):
    for it in items:
        z0, z1, c, t = it[:4]
        ty = it[4] if len(it) > 4 else (z0 + z1) / 2
        bx.add_patch(Rectangle((x0, z0), 4.0, z1 - z0, fc=c, ec="k", lw=0.6))
        bx.annotate(t, ((x0 + 4.0), (z0 + z1) / 2), (x0 + 5.0, ty), va="center", fontsize=8,
                    arrowprops=dict(arrowstyle="-", lw=0.5) if len(it) > 4 else None)
    bx.text(x0 + 2, -1.35, title, ha="center", fontsize=9, weight="bold")
stack(0, [(0, 0.2, "#bbb", "floor skin 0.2 (under magnets)", -0.4), (0.2, 1.7, "#777", "Ø4 x 1.5 magnets, cell sits on them", 1.1),
          (1.7, 6.75, "#d9e8ff", "cell 5.05"), (6.75, 7.7, "white", "0.95 room"), (7.7, 8.5, "#2e7d32", "board 0.8"),
          (8.5, 10.7, "#eee", "parts + roof  (top 10.7)")], "rev I (now)")
stack(16, [(0, 0.6, "#bbb", "floor 0.6 PETG (no magnet holes under the cell)", -0.6), (0.6, 1.2, "#ffd27f", "coil 0.6 (tol. +-0.25)", 0.3),
           (1.2, 1.4, "#555", "ferrite 0.2 (Wurth 354005)", 1.2), (1.4, 1.7, "white", "0.3 slack + tape (0.05 at worst-case coil)", 2.1),
           (1.7, 6.75, "#d9e8ff", "cell 5.05 (same z as rev I)"), (6.75, 7.7, "white", "0.95 room"), (7.7, 8.5, "#2e7d32", "board 0.8"),
           (8.5, 10.7, "#eee", "parts + roof  (top 10.7, unchanged)")], "rev J (proposed)")
bx.text(32, 3.5, "charger pad below: 0.6 mm top skin, Tx coil Ø19 x 0.8,\nferrite under it -> coil centres ~1.9-2.3 mm apart, k ~0.45-0.5",
        fontsize=8, va="center")
bx.set_xlim(-1, 48); bx.set_ylim(-1.6, 11.5); bx.set_ylabel("z (mm)"); bx.set_xticks([])
fig.tight_layout()
fig.savefig("nudgeband-rev-j-coil-fit.png", dpi=150, bbox_inches="tight")
print("wrote nudgeband-rev-j-coil-fit.png")
