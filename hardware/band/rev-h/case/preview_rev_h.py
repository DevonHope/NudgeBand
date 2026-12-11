"""Rev G vs rev H pin windows: wrist-face view and a section along the pins. usage: python preview_rev_h.py OUT_DIR
(needs build123d, matplotlib)"""
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.collections import PolyCollection  # noqa: E402
import numpy as np  # noqa: E402
from build123d import Plane, section  # noqa: E402

import case_rev_h as H  # noqa: E402

A, G = H.A, H.G


def faces2d(shape, plane, h, v, tol=0.005):
    out = []
    for f in section(shape, section_by=plane).faces():
        verts, tri = f.tessellate(tol, 0.2)
        P = np.array([(p.X, p.Y, p.Z) for p in verts])[np.array(tri)]
        out.append(np.stack([P[:, :, h], P[:, :, v]], axis=-1))
    return np.concatenate(out) if out else np.zeros((0, 3, 2))


def draw(ax, shape, plane, h, v, col, sign=1):
    t = faces2d(shape, plane, h, v)
    t[:, :, 1] *= sign
    ax.add_collection(PolyCollection(t, facecolors=col, edgecolors=col, linewidths=0.2))


def main(out):
    out.mkdir(parents=True, exist_ok=True)
    cov_g, cov_h = G.make_cover(), H.make_cover()
    carrier = A.carrier_box() if hasattr(A, "carrier_box") else None
    tail = A.CARRIER_Z + A.CARRIER_T - A.SP_TAIL
    pins = None
    for y in A.SP_Y:                                   # band pins: tail, flange, body (enough for the picture)
        zf = A.CARRIER_Z + A.CARRIER_T
        p = A.cyl(A.SP_X, y, A.SP_TAIL_D / 2, tail, zf) + A.cyl(A.SP_X, y, A.SP_FLANGE_D / 2, zf, zf + A.SP_FLANGE_T) \
            + A.cyl(A.SP_X, y, A.SP_BODY_D / 2, zf, zf + A.SP_BODY_L)
        pins = p if pins is None else pins + p
    plungers = None                                    # dock plungers reaching the tails, band 0.15 mm off-centre
    for y in A.SP_Y:
        p = A.cyl(A.SP_X + 0.15, y + 0.15, 1.07 / 2, -1.2, tail)
        plungers = p if plungers is None else plungers + p
    cx0, cx1, cy0, cy1 = A.CARRIER
    carrier = A.box(cx0, cx1, cy0, cy1, A.CARRIER_Z, A.CARRIER_Z + A.CARRIER_T)
    for y in A.SP_Y:
        carrier -= A.cyl(A.SP_X, y, 0.3, 0, 5)
    fig, axs = plt.subplots(2, 2, figsize=(13, 7.5), dpi=150)
    for col, (name, cov) in enumerate((("rev G (now)", cov_g), ("rev H (wider windows)", cov_h))):
        ax = axs[0, col]                               # wrist face, z just above 0
        t = faces2d(cov, Plane.XY.offset(0.05), 0, 1)
        ax.add_collection(PolyCollection(t, facecolors="0.75", edgecolors="0.75", linewidths=0.2))
        t = faces2d(cov, Plane.XY.offset(A.CARRIER_Z - 0.05), 0, 1)
        ax.add_collection(PolyCollection(t, facecolors="none", edgecolors="0.35", linewidths=0.15, alpha=0.5))
        for y in A.SP_Y:
            ax.add_patch(plt.Circle((A.SP_X, y), A.SP_TAIL_D / 2, color="goldenrod"))
            ax.add_patch(plt.Circle((A.SP_X + 0.15, y + 0.15), 1.07 / 2, fill=False, color="tab:red", lw=0.8))
        ax.set_xlim(124, 141); ax.set_ylim(97, 118); ax.set_aspect("equal")
        ax.set_title(f"{name}: wrist face (grey) round the pin tails (gold); dock plunger, band 0.15 off, red", fontsize=8)
        ax = axs[1, col]
        pl = Plane.YZ.offset(A.SP_X)
        draw(ax, cov, pl, 1, 2, "0.7")
        draw(ax, carrier, pl, 1, 2, (0.15, 0.5, 0.25))
        draw(ax, pins, pl, 1, 2, "goldenrod")
        draw(ax, plungers, Plane.YZ.offset(A.SP_X + 0.15), 1, 2, (0.85, 0.3, 0.3))
        w0, w1 = (2.6, 1.6) if col == 0 else (H.SLOT_W0, H.SLOT_W1)
        ax.set_xlim(98.5, 116.5); ax.set_ylim(-1.3, 5.0); ax.set_aspect("equal"); ax.grid(alpha=0.25)
        ax.set_title(f"{name}: section along the pins (x {A.SP_X}); window {w0} wide at the face, {w1} at the carrier",
                     fontsize=8)
    fig.tight_layout(); fig.savefig(out / "nudgeband-case-rev-h-pin-windows.png"); plt.close(fig)


if __name__ == "__main__":
    main(Path(sys.argv[1]))
