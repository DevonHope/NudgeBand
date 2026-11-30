"""Section views of the dock rev E screw joints (through both screws, y 121.1) and a top view of the plate.
usage: python preview_rev_e.py OUT_DIR   (needs build123d, matplotlib)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.patches import Circle, Polygon as MPoly  # noqa: E402

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2] / "band" / "rev-d" / "case"))
import preview_rev_d as band_preview  # noqa: E402  (band's section drawing helpers)
import dock_rev_e as E  # noqa: E402


def draw(ax, shape, color, y):
    for pts, outer in band_preview.section(shape, y):
        ax.add_patch(MPoly(pts, closed=True, fc=color if outer else "white", ec="#222", lw=0.6, zorder=2 if outer else 3))


def main(out):
    top, tray = E.make_top(), E.make_tray()
    screws, inserts = E.make_hardware()
    y = E.SCREWS[0][1]
    fig = plt.figure(figsize=(16, 8.4), dpi=150)
    gs = fig.add_gridspec(2, 2, height_ratios=[1, 1.15])
    views = (("Left screw (section y 121.1)", (88.5, 100.5)), ("Right screw (section y 120.8)", (137.5, 149)))
    for k, (title, (x0, x1)) in enumerate(views):
        ax = fig.add_subplot(gs[0, k])
        draw(ax, tray, "#5a5e66", y); draw(ax, top, "#e7e6df", y)
        draw(ax, inserts, "#c9a227", y); draw(ax, screws, "#26282c", y)
        ax.set_xlim(x0, x1); ax.set_ylim(-8.8, 1.8); ax.set_aspect("equal"); ax.grid(alpha=0.25)
        ax.set_title(title, fontsize=10); ax.set_xlabel("x (mm)")
        if k == 0:
            ax.set_ylabel("z (mm)")
    ax = fig.add_subplot(gs[1, :])
    sec = top & E.case.box(80, 160, 90, 130, E.TOP_Z - 0.05, E.TOP_Z - 0.04)
    for f in sec.faces():
        for w in f.wires():
            pts = []
            for e in w.order_edges():
                n = max(2, int(e.length / 0.1))
                pts += [(p.X, p.Y) for p in (e.position_at(i / n) for i in range(n))]
            outer = w.is_same(f.outer_wire())
            ax.add_patch(MPoly(pts, closed=True, fc="#e7e6df" if outer else "white", ec="#222", lw=0.6, zorder=2 if outer else 3))
    for x, yy in E.SCREWS:
        ax.add_patch(Circle((x, yy), 2.35, fc="#26282c", zorder=4))
        ax.annotate("M2.5 x 8 flat head\n(hex socket)", (x, yy), (x + (6 if x < 120 else -16), yy + 3.5), fontsize=8,
                    arrowprops=dict(arrowstyle="-", lw=0.6))
    ax.set_xlim(88, 149.5); ax.set_ylim(126.5, 93.5); ax.set_aspect("equal"); ax.grid(alpha=0.25)
    ax.set_title("Top plate from above (USB-C side at the top of this view): two flush screws in the back corners", fontsize=10)
    ax.set_xlabel("x (mm)"); ax.set_ylabel("y (mm)")
    fig.suptitle("NudgeBand dock rev E: plate held by two M2.5 countersunk hex socket screws into M2.5 x 4 heat-set "
                 "inserts in the tray (light = top plate, grey = tray, gold = insert)", fontsize=10)
    fig.tight_layout()
    fig.savefig(Path(out) / "wakeband-dock-rev-e-screw-section.png")


if __name__ == "__main__":
    main(sys.argv[1])
