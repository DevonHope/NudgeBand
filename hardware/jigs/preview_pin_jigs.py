"""Preview images of the spring-pin soldering jigs: a 3D view of each jig with its pins and board, and a section
through one pin pair. usage: python preview_pin_jigs.py OUT_DIR  (needs build123d, matplotlib)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.collections import PolyCollection  # noqa: E402
from mpl_toolkits.mplot3d.art3d import Poly3DCollection  # noqa: E402
import numpy as np  # noqa: E402
from build123d import Plane, section  # noqa: E402

import pin_jigs as J  # noqa: E402


def tris(shape, tol=0.02):
    v, t = shape.tessellate(tol, 0.2)
    v = np.array([(p.X, p.Y, p.Z) for p in v])
    return v[np.array(t)]


def shade(tr, base):
    n = np.cross(tr[:, 1] - tr[:, 0], tr[:, 2] - tr[:, 0])
    n /= np.linalg.norm(n, axis=1, keepdims=True) + 1e-12
    light = np.array([0.35, -0.55, 0.75]); light /= np.linalg.norm(light)
    k = 0.45 + 0.55 * np.clip(n @ light, 0, 1)
    return np.clip(np.array(base)[None, :] * k[:, None], 0, 1)


def view3d(ax, parts, center, span, elev=38, azim=-62):
    for shape, col, alpha in parts:
        tr = tris(shape)
        pc = Poly3DCollection(tr, facecolors=shade(tr, col), edgecolors="none", alpha=alpha)
        ax.add_collection3d(pc)
    cx, cy, cz = center
    ax.set_xlim(cx - span / 2, cx + span / 2); ax.set_ylim(cy - span / 2, cy + span / 2); ax.set_zlim(cz - span / 4, cz + span / 4)
    ax.set_box_aspect((1, 1, 0.5)); ax.view_init(elev, azim); ax.set_axis_off()


def plan(ax, shape, title, extra=()):
    """top view, upward faces coloured by height"""
    tr = tris(shape, 0.01)
    n = np.cross(tr[:, 1] - tr[:, 0], tr[:, 2] - tr[:, 0])
    up = n[:, 2] / (np.linalg.norm(n, axis=1) + 1e-12) > 0.5
    tr = tr[up]
    zc = tr[:, :, 2].mean(axis=1)
    order = np.argsort(zc)
    cmap = matplotlib.colormaps["viridis"]
    lo, hi = zc.min(), zc.max()
    cols = cmap((zc[order] - lo) / (hi - lo + 1e-9))
    ax.add_collection(PolyCollection(tr[order][:, :, :2], facecolors=cols, edgecolors=cols, linewidths=0.1))
    for poly, col in extra:
        ax.plot(*np.array(poly).T, color=col, lw=0.8)
    bb = shape.bounding_box()
    ax.set_xlim(bb.min.X - 1, bb.max.X + 1); ax.set_ylim(bb.max.Y + 1, bb.min.Y - 1)   # KiCad view: y down
    ax.set_aspect("equal"); ax.set_title(title, fontsize=8)
    sm = matplotlib.cm.ScalarMappable(cmap=cmap, norm=matplotlib.colors.Normalize(lo, hi))
    plt.colorbar(sm, ax=ax, fraction=0.03, pad=0.02, label="z (mm), 0 = board face")


def sec(ax, parts, plane, h_axis, xlim, zlim):
    for shape, col in parts:
        s = section(shape, section_by=plane)
        for f in s.faces():
            tr = tris(f, 0.005)
            pts = tr[:, :, h_axis], tr[:, :, 2]
            ax.add_collection(PolyCollection(np.stack(pts, axis=-1), facecolors=col, edgecolors=col, linewidths=0.2))
    ax.set_xlim(*xlim); ax.set_ylim(*zlim); ax.set_aspect("equal"); ax.grid(alpha=0.25)


JIG_C, PIN_C, PCB_C = (0.35, 0.6, 0.9), (0.85, 0.7, 0.3), (0.15, 0.5, 0.25)


def main(out):
    out.mkdir(parents=True, exist_ok=True)
    band, dock = J.make_band_jig(), J.make_dock_jig()
    bp = dp = None
    for x in J.BAND_COLS:
        for y in J.BAND_PIN_Y:
            p = J.pin_model(x, y, J.A_BAND); bp = p if bp is None else bp + p
    for y in J.DOCK_PIN_Y:
        p = J.pin_model(J.DOCK_PIN_X, y, J.A_DOCK); dp = p if dp is None else dp + p
    carrier = J.box(*J.BAND_CARRIERS[2], J.GROW, J.GROW + 1.6)
    for y in J.BAND_PIN_Y:
        carrier -= J.cyl(J.BAND_COLS[2], y, 0.6, 0, 3)
    dboard = J.dock_parts_board()
    parts_blocks = None
    for ref, a, b, c, d in J.courtyards(J.DOCK_KICAD):
        h = 3.25 if ref == "J1" else 1.2
        blk = J.box(a + 0.25, b - 0.25, c + 0.25, d - 0.25, J.GROW - h, J.GROW)
        parts_blocks = blk if parts_blocks is None else parts_blocks + blk

    # ---- band
    fig = plt.figure(figsize=(14, 6.4), dpi=150)
    ax = fig.add_subplot(1, 2, 1)
    plan(ax, band, "Band carrier jig, top view (KiCad orientation): 24 pin seats on the panel grid, panel frame round them",
         [([(a, c), (b, c), (b, d), (a, d), (a, c)], "r") for a, b, c, d in J.BAND_CARRIERS])
    ax = fig.add_subplot(2, 2, 2)
    x = J.BAND_COLS[2]
    sec(ax, [(band, JIG_C), (bp, PIN_C), (carrier, PCB_C)], Plane.YZ.offset(x), 1, (98.5, 116.5), (-7.5, 2.5))
    ax.set_title(f"Section through one carrier (x {x}): carrier face down on the flanges, tails up for the iron", fontsize=8)
    ax = fig.add_subplot(2, 2, 4)
    sec(ax, [(band, JIG_C), (bp, PIN_C), (carrier, PCB_C)], Plane.XZ.offset(-J.BAND_PIN_Y[1]), 0, (x - 4, x + 4), (-7.5, 2.5))
    f = J.BAND_FIT
    ax.set_title(f"Across one pin (y {J.BAND_PIN_Y[1]}): seat Ø{f['seat']} x {f['seat_depth']}, body Ø{f['body']}, "
                 f"plunger Ø{f['plunger']} blind: the plunger tip stands on the floor", fontsize=8)
    fig.tight_layout(); fig.savefig(out / "nudgeband-band-carrier-pin-jig-preview.png"); plt.close(fig)

    # ---- dock
    fig = plt.figure(figsize=(14, 6.4), dpi=150)
    ax = fig.add_subplot(1, 2, 1)
    cy = [([(a, c), (b, c), (b, d), (a, d), (a, c)], "r") for _, a, b, c, d in J.courtyards(J.DOCK_KICAD)]
    plan(ax, dock, "Dock jig in the KiCad view of the board (the printed jig seen from above is this mirrored). Courtyards red; "
         "green posts + seat strip carry the board", cy)
    ax = fig.add_subplot(2, 2, 2)
    sec(ax, [(dock, (0.9, 0.55, 0.25)), (dp, PIN_C), (dboard, PCB_C), (parts_blocks, (0.4, 0.4, 0.4))],
        Plane.YZ.offset(J.DOCK_PIN_X), 1, (94.5, 127.5), (-8.5, 2.5))
    ax.set_title("Section along the pins (x 131.5): board face down, flanges on the seat strip", fontsize=8)
    ax = fig.add_subplot(2, 2, 4)
    sec(ax, [(dock, (0.9, 0.55, 0.25)), (dp, PIN_C), (dboard, PCB_C), (parts_blocks, (0.4, 0.4, 0.4))],
        Plane.XZ.offset(-J.DOCK_PIN_Y[2]), 0, (96.5, 143.5), (-8.5, 2.5))
    ax.set_title("Across the board at P3 (y 111.7), parts in grey (courtyards), board green", fontsize=8)
    fig.tight_layout(); fig.savefig(out / "nudgeband-dock-pin-jig-preview.png"); plt.close(fig)


if __name__ == "__main__":
    main(Path(sys.argv[1]))
