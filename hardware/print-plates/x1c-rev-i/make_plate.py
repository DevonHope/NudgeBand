"""Bambu Lab X1C plate (256 x 256 mm, PETG) with every printed part of the current build: band case rev H (shell,
wrist cover, 3 latch bars standing on end), dock rev E (top plate + tray) and the two spring-pin soldering jigs, each
turned to its print orientation from its README.
    python make_plate.py      (reads the STLs from ../../band/rev-i/case, ../../dock/rev-g/case and ../../jigs)"""
import os
import sys

import numpy as np
import trimesh

HERE = os.path.dirname(os.path.abspath(__file__))
HW = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(HW, "strap", "tpu-rev-a", "print-plates"))
from make_plates import write_3mf  # noqa: E402

P, MARGIN, GAP = 256.0, 10.0, 12.0
BAR_GAP = 10.0                     # latch bars 10 mm apart so each layer cools (rev G README)
ROWS = [  # rows from the front of the plate; each part: name, stl, flip upside down?
    [("dock-tray", "dock/rev-g/case/nudgeband-dock-rev-g-tray.stl", False),               # floor down
     ("dock-top", "dock/rev-g/case/nudgeband-dock-rev-g-top.stl", False)],                # flat underside down
    [("band-carrier-pin-jig", "jigs/nudgeband-band-carrier-pin-jig.stl", False),          # seats up
     ("dock-pin-jig", "jigs/nudgeband-dock-pin-jig.stl", False)],
    [("band-shell", "band/rev-i/case/nudgeband-case-rev-i-shell.stl", True),              # top face down
     ("band-cover", "band/rev-i/case/nudgeband-case-rev-i-cover.stl", False),             # wrist face down
     ("latch-bar-1", "band/rev-i/case/nudgeband-case-rev-i-latch-bar-PRINT-standing.stl", False),   # on its end
     ("latch-bar-2", "band/rev-i/case/nudgeband-case-rev-i-latch-bar-PRINT-standing.stl", False),
     ("latch-bar-3", "band/rev-i/case/nudgeband-case-rev-i-latch-bar-PRINT-standing.stl", False)],
]
COLS = {"dock": "#d8843b", "jig": "#7fb3d5", "band": "#3b7dd8", "latch": "#1d3f8f"}


def load(path, flip):
    m = trimesh.load(os.path.join(HW, path))
    m.merge_vertices()
    if flip:
        m.apply_transform(trimesh.transformations.rotation_matrix(np.pi, [1, 0, 0]))
    m.apply_translation(-m.bounds[0])
    return m


def layout():
    rows, H = [], 0.0
    for row in ROWS:
        ms, x = [], 0.0
        for n, p, f in row:
            m = load(p, f)
            if ms:
                x += BAR_GAP if n.startswith("latch") and ms[-1][0].startswith("latch") else GAP
            m.apply_translation([x, 0, 0]); x += m.extents[0]
            ms.append((n, m))
        h = max(m.extents[1] for _, m in ms)
        for _, m in ms:
            m.apply_translation([0, (h - m.extents[1]) / 2, 0])
        rows.append((ms, x, h)); H += h
    H += GAP * (len(rows) - 1)
    y, objs = (P - H) / 2, []
    for ms, w, h in rows:
        for n, m in ms:
            m.apply_translation([(P - w) / 2, y, 0]); objs.append((n, m))
        y += h + GAP
    for n, m in objs:
        lo, hi = m.bounds
        assert lo[0] >= MARGIN and lo[1] >= MARGIN and hi[0] <= P - MARGIN and hi[1] <= P - MARGIN, (n, lo, hi)
        assert abs(lo[2]) < 1e-6 and m.is_watertight, n
    for i, (a, ma) in enumerate(objs):           # footprints don't touch
        for b, mb in objs[i + 1:]:
            (a0, a1), (b0, b1) = ma.bounds[:, :2], mb.bounds[:, :2]
            assert (a1 < b0).any() or (b1 < a0).any(), (a, b)
    return objs


def preview(objs, path):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from matplotlib.collections import PolyCollection
    fig, ax = plt.subplots(figsize=(7, 7), dpi=150)
    ax.add_patch(plt.Rectangle((0, 0), P, P, fc="#eee", ec="#888"))
    for n, m in objs:
        col = COLS[next(k for k in COLS if k in n)]
        up = m.face_normals[:, 2] > 0.1
        tri = m.vertices[m.faces[up]]
        order = np.argsort(tri[:, :, 2].mean(axis=1))
        shade = 0.55 + 0.45 * (tri[order][:, :, 2].mean(axis=1) / max(m.extents[2], 1e-6))
        rgb = np.array(matplotlib.colors.to_rgb(col))
        ax.add_collection(PolyCollection(tri[order][:, :, :2], fc=np.clip(rgb[None] * shade[:, None], 0, 1), ec="none"))
        c = m.bounds.mean(axis=0)
        if not n.startswith("latch-bar-") or n.endswith("2"):
            label = "latch bars x3" if n.startswith("latch") else n
            ax.text(c[0], m.bounds[1][1] + 2.5, f"{label}  ({m.extents[2]:.1f} mm)", ha="center", fontsize=6.5)
    ax.set_xlim(-5, P + 5); ax.set_ylim(-5, P + 5); ax.set_aspect("equal"); ax.axis("off")
    ax.set_title("NudgeBand final plate: band case rev H, dock rev E, pin jigs. X1C 256 x 256 mm, PETG", fontsize=8)
    fig.savefig(path, bbox_inches="tight"); plt.close(fig)


if __name__ == "__main__":
    objs = layout()
    write_3mf(os.path.join(HERE, "plate-rev-i-band-dock-jigs-petg.3mf"), objs)
    preview(objs, os.path.join(HERE, "preview-plate-rev-i.png"))
    for n, m in objs:
        lo, hi = m.bounds
        print(f"{n:22s} x {lo[0]:6.1f}-{hi[0]:6.1f}  y {lo[1]:6.1f}-{hi[1]:6.1f}  h {hi[2]:5.2f}")
