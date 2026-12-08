"""Pictures for review: print layout, closed band with parts, and sections. usage: python preview_tpu_rev_a.py OUT_DIR
(needs build123d, matplotlib)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.collections import PolyCollection  # noqa: E402
from mpl_toolkits.mplot3d.art3d import Poly3DCollection  # noqa: E402
import numpy as np  # noqa: E402
from build123d import Plane, section  # noqa: E402

import band_tpu_rev_a as T  # noqa: E402

TPU = (0.30, 0.62, 0.70)
COL = dict(board=(0.10, 0.45, 0.20), cell=(0.85, 0.70, 0.15), motor=(0.55, 0.55, 0.60), carrier=(0.15, 0.55, 0.30),
           pins="goldenrod", magnets=(0.55, 0.20, 0.20))


def tris(shape, tol=0.05):
    verts, tri = shape.tessellate(tol, 0.3)
    P = np.array([(p.X, p.Y, p.Z) for p in verts])
    return P[np.array(tri)]


def shade(t, base, light=(-0.4, -0.6, 0.75)):
    n = np.cross(t[:, 1] - t[:, 0], t[:, 2] - t[:, 0])
    n /= np.linalg.norm(n, axis=1, keepdims=True) + 1e-12
    L = np.array(light) / np.linalg.norm(light)
    k = 0.45 + 0.55 * np.clip(n @ L, 0, 1)
    return np.clip(np.array(matplotlib.colors.to_rgb(base))[None, :] * k[:, None], 0, 1)


def view3d(ax, items, elev, azim, lim):
    for shape, col in items:
        t = tris(shape)
        pc = Poly3DCollection(t, facecolors=shade(t, col), edgecolors="none", linewidths=0)
        ax.add_collection3d(pc)
    (x0, x1), (y0, y1), (z0, z1) = lim
    ax.set_xlim(x0, x1); ax.set_ylim(y0, y1); ax.set_zlim(z0, z1)
    ax.set_box_aspect((x1 - x0, y1 - y0, z1 - z0))
    ax.view_init(elev=elev, azim=azim); ax.set_axis_off()


def faces2d(shape, plane, h, v, tol=0.005):
    out = []
    try:
        fs = section(shape, section_by=plane).faces()
    except Exception:
        return np.zeros((0, 3, 2))
    for f in fs:
        verts, tri = f.tessellate(tol, 0.2)
        P = np.array([(p.X, p.Y, p.Z) for p in verts])[np.array(tri)]
        out.append(np.stack([P[:, :, h], P[:, :, v]], axis=-1))
    return np.concatenate(out) if out else np.zeros((0, 3, 2))


def draw(ax, shape, plane, h, v, col):
    t = faces2d(shape, plane, h, v)
    ax.add_collection(PolyCollection(t, facecolors=col, edgecolors=col, linewidths=0.2))


def main(out):
    out.mkdir(parents=True, exist_ok=True)
    sys.path.insert(0, str(T.HW / "dock" / "rev-e" / "case"))
    import dock_rev_e as E
    body, lb, lc, strips = T.body_closed(), T.lid_board(), T.lid_cell(), T.strips_closed()
    P = T.parts()
    st, _ = T.strap("L")
    printed, _ = T.make_print("L")
    dock = E.make_top()

    # 1) print layout + 3D of the printed part
    fig = plt.figure(figsize=(14, 9), dpi=140)
    ax = fig.add_subplot(2, 1, 1)
    t = faces2d(printed, Plane.XY.offset(0.1), 0, 1)
    ax.add_collection(PolyCollection(t, facecolors=TPU, edgecolors=TPU, linewidths=0.2))
    t = faces2d(printed, Plane.XY.offset(1.2), 0, 1)
    ax.add_collection(PolyCollection(t, facecolors=(0.18, 0.42, 0.5), edgecolors="none", alpha=0.6))
    ax.set_xlim(55, 310); ax.set_ylim(90, 150); ax.set_aspect("equal"); ax.grid(alpha=0.2)
    ax.set_title("As printed (top view, wrist face / lid outer faces on the bed): one TPU part, 240.5 x 48.6 mm, size L. "
                 "Lids lie beside their pods, joined by 0.6 mm strips.", fontsize=9)
    ax = fig.add_subplot(2, 1, 2, projection="3d")
    view3d(ax, [(printed & T.box(85, 170, 80, 160, -1, 20), TPU)], 38, -62, ((88, 168), (92, 150), (0, 10)))
    ax.set_title("As printed, pods and lids (3D)", fontsize=9)
    fig.tight_layout(); fig.savefig(out / "nudgeband-tpu-rev-a-print-layout.png"); plt.close(fig)

    # 2) closed band with parts (lids hidden / shown)
    fig = plt.figure(figsize=(14, 9), dpi=140)
    ax = fig.add_subplot(2, 1, 1, projection="3d")
    cut = T.box(0, 400, 0, 107.5, -5, 20)
    items = [(body & cut, TPU)] + [(P[k], COL[k]) for k in P] + [(st & T.box(70, 185, 0, 200, -1, 5), TPU)]
    view3d(ax, items, 28, -70, ((80, 175), (95, 120), (0, 10)))
    ax.set_title("Closed, lids off, cut along the centre line: board, motor on its pedestal over the contact carrier, "
                 "spring pins, magnets under the board; cell in its own pod beyond the motor end", fontsize=9)
    ax = fig.add_subplot(2, 1, 2, projection="3d")
    items = [(body + lb + lc + strips + (st & T.box(70, 185, 0, 200, -1, 5)), TPU)]
    view3d(ax, items, 30, -60, ((80, 175), (95, 120), (0, 10)))
    ax.set_title("Closed (lids shut, strips folded up the hinge side)", fontsize=9)
    fig.tight_layout(); fig.savefig(out / "nudgeband-tpu-rev-a-closed.png"); plt.close(fig)

    # 3) sections with the dock rev E top under the band
    closed = body + lb + lc
    fig, axs = plt.subplots(3, 1, figsize=(14, 12), dpi=140, gridspec_kw=dict(height_ratios=[1.3, 1, 1]))
    ax = axs[0]
    pl = Plane.XZ.offset(-107.5)
    for shp, col in ((dock, "0.55"), (closed, TPU), (strips, TPU)):
        draw(ax, shp, pl, 0, 2, col)
    for k in ("board", "cell", "motor", "carrier", "magnets"):
        draw(ax, P[k], pl, 0, 2, COL[k])
    draw(ax, P["pins"], Plane.XZ.offset(-T.SP_Y[1]), 0, 2, "goldenrod")
    ax.set_xlim(88, 165); ax.set_ylim(-3, 11); ax.set_aspect("equal"); ax.grid(alpha=0.25)
    ax.set_title("Long section on the centre line (y 107.5), seated on the dock rev E top (grey). Pins drawn at y 103.3. "
                 f"Board pod {T.TOP:.2f} mm, cell pod {T.C_TOP:.2f} mm thick", fontsize=9)
    for ax, x, title in ((axs[1], T.SP_X, "Across the spring pins (x 131.5): carrier on the floor step, pin tails behind "
                          "the wrist-face windows, lid land / post pressing the board onto the pins"),
                         (axs[2], 120.5, "Across a magnet (x 120.5): magnet under a 0.24 mm skin, rails under the board "
                          "edges, plug + snap bead (far side) and the hinge strip (near side)")):
        pl = Plane.YZ.offset(x)
        for shp, col in ((dock, "0.55"), (closed, TPU), (strips, TPU)):
            draw(ax, shp, pl, 1, 2, col)
        for k in P:
            draw(ax, P[k], pl, 1, 2, COL[k])
        ax.set_xlim(95, 120); ax.set_ylim(-3, 11); ax.set_aspect("equal"); ax.grid(alpha=0.25)
        ax.set_title(title, fontsize=9)
    fig.tight_layout(); fig.savefig(out / "nudgeband-tpu-rev-a-sections.png"); plt.close(fig)

    # 4) cell pod cross-section + neck tunnel
    fig, axs = plt.subplots(1, 2, figsize=(14, 4.5), dpi=140)
    pl = Plane.YZ.offset(150.0)
    for shp, col in ((closed, TPU), (strips, TPU)):
        draw(axs[0], shp, pl, 1, 2, col)
    draw(axs[0], P["cell"], pl, 1, 2, COL["cell"])
    axs[0].set_xlim(98, 117); axs[0].set_ylim(-1, 9); axs[0].set_aspect("equal"); axs[0].grid(alpha=0.25)
    axs[0].set_title("Cell pod across (x 150)", fontsize=9)
    pl = Plane.XY.offset(1.5)
    draw(axs[1], closed, pl, 0, 1, TPU)
    for k in ("cell", "carrier", "magnets"):
        draw(axs[1], P[k], pl, 0, 1, COL[k])
    draw(axs[1], P["pins"], pl, 0, 1, "goldenrod")
    axs[1].set_xlim(96, 162); axs[1].set_ylim(96, 119); axs[1].set_aspect("equal"); axs[1].grid(alpha=0.25)
    axs[1].set_title("Plan at z 1.5: wire gutter beside the carrier, tunnel through the end wall and neck", fontsize=9)
    fig.tight_layout(); fig.savefig(out / "nudgeband-tpu-rev-a-cell-and-wires.png"); plt.close(fig)


if __name__ == "__main__":
    main(Path(sys.argv[1]))
