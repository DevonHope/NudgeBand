"""Charger rev A case previews from the exported STLs: plan section through the coil pocket and a long section with
band case rev J seated. usage: python preview_charger_case.py OUT_DIR BAND_REV_J_DIR
(run charger_case_rev_a.py OUT_DIR and ../../../band/rev-j/case/case_rev_j.py BAND_REV_J_DIR first)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import trimesh  # noqa: E402
from matplotlib.patches import Circle, Rectangle  # noqa: E402
from shapely.geometry import Polygon  # noqa: E402

COIL_C, COIL_D, COIL_Z, FER_Z = (115.4, 107.5), 19.0, (-1.48, -0.68), (-1.68, -1.48)
PCB, PCB_Z = (100.0, 140.0, 97.5, 124.0), (-6.34, -4.74)
SEAT = -0.08


def rings(m, origin, normal, cols, flip=1):
    s = m.section(plane_origin=origin, plane_normal=normal)
    return [] if s is None else [np.c_[p[:, cols[0]], flip * p[:, cols[1]]] for p in s.discrete]


def fill_evenodd(ax, rs, color):
    area = None
    for r in rs:
        g = Polygon(r).buffer(0)
        area = g if area is None else area.symmetric_difference(g)
    if area is None:
        return
    for g in getattr(area, "geoms", [area]):
        ax.fill(*g.exterior.xy, color=color, lw=0)
        for h in g.interiors:
            ax.fill(*h.xy, color="white", lw=0)


def main(d, bj):
    d, bj = Path(d), Path(bj)
    top = trimesh.load(d / "nudgeband-charger-rev-a-top.stl")
    tray = trimesh.load(d / "nudgeband-charger-rev-a-tray.stl")
    cover = trimesh.load(bj / "nudgeband-case-rev-j-cover.stl")
    shell = trimesh.load(bj / "nudgeband-case-rev-j-shell.stl")
    fig, axs = plt.subplots(2, 1, figsize=(11, 10), dpi=150, gridspec_kw={"height_ratios": [1.5, 1]})
    ax = axs[0]
    fill_evenodd(ax, rings(top, [0, 0, -1.6], [0, 0, 1], (0, 1), -1), "0.7")
    ax.add_patch(Circle(COIL_C, COIL_D / 2, fill=False, ec="tab:orange", lw=1.5, label="pad coil Ø19 (z -1.48..-0.68)"))
    ax.add_patch(Circle(COIL_C, 7.5, fill=False, ec="tab:green", ls="--", lw=1, label="band's coil Ø15 (above)"))
    for x, y in ((137.6, 108.0), (137.6, 112.4)):
        ax.plot(x, y, "s", color="purple", ms=5)
    ax.annotate("coil pads TP5/TP6 (board)", (137.6, 112.4), fontsize=6, xytext=(4, -10), textcoords="offset points")
    ax.set_xlim(88, 149); ax.set_ylim(88, 127); ax.invert_yaxis(); ax.set_aspect("equal"); ax.grid(alpha=0.25)
    ax.set_title("Top plate at z -1.6 (seen from above): coil pocket, lead channel to the coil pads, end magnet pockets", fontsize=9)
    ax.legend(loc="lower right", fontsize=6)
    ax = axs[1]
    for m, col in ((tray, "0.45"), (top, "0.7")):
        fill_evenodd(ax, rings(m, [0, -107.5, 0], [0, 1, 0], (0, 2)), col)
    for m, col in ((cover, "0.85"), (shell, "0.3")):
        for r in rings(m, [0, -107.5, 0], [0, 1, 0], (0, 2)):
            ax.fill(r[:, 0], r[:, 1] + SEAT, color=col, lw=0, alpha=0.9)
    ax.add_patch(Rectangle((COIL_C[0] - COIL_D / 2, COIL_Z[0]), COIL_D, COIL_Z[1] - COIL_Z[0], color="tab:orange", label="pad coil"))
    ax.add_patch(Rectangle((COIL_C[0] - 9.65, FER_Z[0]), 19.3, FER_Z[1] - FER_Z[0], color="k", label="ferrite"))
    ax.add_patch(Rectangle((COIL_C[0] - 7.5, SEAT + 0.51), 15, 0.6, color="tab:green", label="band coil"))
    ax.add_patch(Rectangle((PCB[0], PCB_Z[0]), PCB[1] - PCB[0], 1.6, color="tab:green", alpha=0.4, label="charger board"))
    ax.set_xlim(88, 149); ax.set_ylim(-9, 11.5); ax.set_aspect("equal"); ax.grid(alpha=0.25)
    ax.set_title("Long section at y 107.5 with band case rev J on the pad: coils 1.8 mm apart (centre to centre)", fontsize=9)
    ax.legend(loc="upper right", fontsize=6, ncol=2)
    fig.tight_layout(); fig.savefig(d / "nudgeband-charger-rev-a-case-preview.png"); plt.close(fig)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
