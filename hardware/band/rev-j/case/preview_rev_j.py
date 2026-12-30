"""Rev J cover previews from the exported STLs: plan sections and a long section through the coil and receiver.
usage: python preview_rev_j.py OUT_DIR   (needs trimesh, shapely, matplotlib; run case_rev_j.py OUT_DIR first)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import trimesh  # noqa: E402
from matplotlib.patches import Circle, PathPatch, Rectangle  # noqa: E402
from matplotlib.path import Path as MPath  # noqa: E402
import numpy as np  # noqa: E402
from shapely.geometry import Polygon  # noqa: E402

CELL_X, CELL_Y, CELL_Z = (106.75, 124.0), (102.5, 112.5), (1.70, 6.75)
COIL_C, COIL_D, COIL_Z = (115.4, 107.5), 15.0, (0.51, 1.11)
FER_Z = (1.16, 1.36)
RX_X, RX_Y, RX_Z = (100.7, 106.1), (100.7, 109.1), (0.61, 2.21)
BCU, TOP = 7.70, 10.7


def polys(m, origin, normal, cols):
    s = m.section(plane_origin=origin, plane_normal=normal)
    return [] if s is None else [p[:, cols] for p in s.discrete]


def main(d):
    d = Path(d)
    cover = trimesh.load(d / "nudgeband-case-rev-j-cover.stl")
    shell = trimesh.load(d / "nudgeband-case-rev-j-shell.stl")
    fig, axs = plt.subplots(3, 1, figsize=(11, 12), dpi=150, gridspec_kw={"height_ratios": [1.4, 1.4, 1]})
    for ax, z, title in ((axs[0], 0.8, "Plan at z 0.8: coil recess (floor 0.5 under it) and receiver pocket (0.4 deep)"),
                         (axs[1], 1.5, "Plan at z 1.5: cell rest ribs at the cell ends, end stop cut back beside the receiver")):
        area = None
        for p in polys(cover, [0, 0, z], [0, 0, 1], [0, 1]):
            g = Polygon(np.c_[p[:, 0], -p[:, 1]]).buffer(0)
            area = g if area is None else area.symmetric_difference(g)   # even-odd: inner rings are holes
        for g in getattr(area, "geoms", [area]):
            ax.fill(*g.exterior.xy, color="0.6", lw=0)
            for h in g.interiors:
                ax.fill(*h.xy, color="white", lw=0)
        ax.add_patch(Circle(COIL_C, COIL_D / 2, fill=False, ec="tab:orange", lw=1.5, label="coil Ø15"))
        ax.add_patch(Rectangle((RX_X[0], RX_Y[0]), RX_X[1] - RX_X[0], RX_Y[1] - RX_Y[0], fill=False, ec="tab:green", lw=1.5, label="receiver board 5.4 x 8.4"))
        ax.add_patch(Rectangle((CELL_X[0], CELL_Y[0]), CELL_X[1] - CELL_X[0], CELL_Y[1] - CELL_Y[0], fill=False, ec="tab:blue", ls="--", lw=1, label="cell (above)"))
        ax.add_patch(Rectangle((100, 109.1), 4.2, 5.9, fill=False, ec="tab:red", ls=":", lw=1, label="antenna keep-out (board above)"))
        for x, y, n in ((127.6, 108.15, "TP801"), (125.65, 107.5, "TP802")):
            ax.plot(x, y, "s", color="purple", ms=4); ax.annotate(n, (x, y), fontsize=6, xytext=(2, 2), textcoords="offset points")
        ax.set_xlim(90, 147); ax.set_ylim(96.5, 118.5); ax.invert_yaxis(); ax.set_aspect("equal"); ax.grid(alpha=0.25)
        ax.set_title(title, fontsize=9); ax.legend(loc="upper right", fontsize=6)
    ax = axs[2]
    for m, col in ((cover, "0.6"), (shell, "0.3")):
        for p in polys(m, [0, -105.0, 0], [0, 1, 0], [0, 2]):
            ax.fill(p[:, 0], p[:, 1], color=col, lw=0)
    ax.add_patch(Rectangle((CELL_X[0], CELL_Z[0]), CELL_X[1] - CELL_X[0], CELL_Z[1] - CELL_Z[0], color="tab:blue", alpha=0.5, label="cell"))
    ax.add_patch(Rectangle((COIL_C[0] - COIL_D / 2, COIL_Z[0]), COIL_D, COIL_Z[1] - COIL_Z[0], color="tab:orange", label="coil 0.6"))
    ax.add_patch(Rectangle((COIL_C[0] - 7.65, FER_Z[0]), 15.3, FER_Z[1] - FER_Z[0], color="k", label="ferrite 0.2"))
    ax.add_patch(Rectangle((RX_X[0], RX_Z[0]), RX_X[1] - RX_X[0], RX_Z[1] - RX_Z[0], color="tab:green", alpha=0.8, label="receiver + parts"))
    ax.add_patch(Rectangle((100, BCU), 33, 0.8, color="tab:green", alpha=0.4, label="band board"))
    ax.set_xlim(90, 147); ax.set_ylim(-0.5, 11.5); ax.set_aspect("equal"); ax.grid(alpha=0.25)
    ax.set_title("Long section at y 105: case still 10.7 mm tall; cell at z 1.70 as in rev I", fontsize=9)
    ax.legend(loc="upper right", fontsize=6, ncol=3)
    fig.tight_layout(); fig.savefig(d / "nudgeband-case-rev-j-preview.png"); plt.close(fig)


if __name__ == "__main__":
    main(sys.argv[1])
