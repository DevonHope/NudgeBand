"""Rev H vs rev I: section across the band through the cell and the magnets (KiCad y 107.5), from the exported STLs.
usage: python preview_rev_i.py OUT_DIR   (needs trimesh, shapely, matplotlib; run case_rev_i.py first)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import trimesh  # noqa: E402
from matplotlib.patches import Rectangle  # noqa: E402

BAND = Path(__file__).resolve().parents[2]
REVS = (("H", 7.20, 10.2, "0906-2 band pins"), ("I", 7.70, 10.7, "0906-3 band pins"))
CELL_X, CELL_Z = (106.75, 124.0), (1.70, 6.75)
BOARD_X = (100.0, 133.0)


def section(path, y=-107.5):
    m = trimesh.load(path)
    s = m.section(plane_origin=[0, y, 0], plane_normal=[0, 1, 0])
    if s is None:
        return []
    return [p[:, [0, 2]] for p in s.discrete]


def main(out):
    fig, axs = plt.subplots(2, 1, figsize=(12, 7.5), dpi=150)
    for ax, (rev, bcu, top, pins) in zip(axs, REVS):
        d = BAND / f"rev-{rev.lower()}" / "case"
        for part, col in (("cover", "0.55"), ("shell", "0.25")):
            for p in section(d / f"nudgeband-case-rev-{rev.lower()}-{part}.stl"):
                ax.fill(p[:, 0], p[:, 1], color=col, lw=0)
        ax.add_patch(Rectangle((CELL_X[0], CELL_Z[0]), CELL_X[1] - CELL_X[0], CELL_Z[1] - CELL_Z[0], color="tab:blue",
                               alpha=0.6, label="cell 5.05 (measured)"))
        ax.add_patch(Rectangle((BOARD_X[0], bcu), BOARD_X[1] - BOARD_X[0], 0.8, color="tab:green", alpha=0.8,
                               label="band board"))
        for x in (112.5, 120.5):
            ax.add_patch(Rectangle((x - 2, 0.2), 4, 1.5, color="tab:red", alpha=0.7))
        ax.set_xlim(88, 149); ax.set_ylim(-0.5, 11.5); ax.set_aspect("equal"); ax.grid(alpha=0.25)
        ax.set_title(f"Rev {rev}: board on the cover ledges at z {bcu:.2f}, {bcu - CELL_Z[1]:.2f} mm over the cell, "
                     f"case {top} mm tall, {pins}. Red: Ø4 x 1.5 magnets", fontsize=9)
        ax.legend(loc="upper right", fontsize=7)
    fig.tight_layout(); fig.savefig(Path(out) / "nudgeband-case-rev-i-vs-h-section.png"); plt.close(fig)


if __name__ == "__main__":
    main(sys.argv[1])
