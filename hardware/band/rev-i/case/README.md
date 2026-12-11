# NudgeBand band case rev I

**Why:** on the printed rev H the cell was still too thick, so the board stood on the cell and didn't sit down on the
cover's ledges round its edge.

**What changed:** the case is 0.5 mm taller. The board, and the split between shell and cover, move up 0.5 mm. The
cell keeps sitting on the Ø4 x 1.5 band magnets (you chose to keep them), and now has **0.95 mm** of room under the
board (rev H 0.45). A cell up to 5.85 mm thick still clears the board.

| | rev H | rev I |
| --- | --- | --- |
| Cell (sits on the magnets) | z 1.70 to 6.75 | same |
| Board B face = split, on the cover ledges | 7.20 | **7.70** |
| Room over the cell | 0.45 | **0.95** |
| Case height | 10.2 | **10.7** |
| Band spring pins | 0906-2 (A 5.00) | **0906-3-15-20-75-14-11-0 (A 5.51)** |
| Band pin compression | 0.40 | 0.41 |
| Carrier underside / pin tails | 1.0 / 0.85 | same |
| Dock | rev E | **rev G** (end magnets, seat 0.08 lower) |
| Motor pedestal / lip top | 3.50 / 4.85 | **3.00 / 4.35** |
| Motor (3.32 mm) top / room under the board | 6.82 / 0.38 | 6.32 / **1.38** |

The longer band pins keep the dock's pin heights as they were: they bridge the extra 0.5 mm, so the contact carrier
and the pin tails stay where they were and the dock's pins still meet the tails at the same height. Pin windows,
latch bar profile, magnets, screw (M2.5 x 5 socket cap) and M2.5 x 4 insert are rev H's; the shell, its screw boss
and the latch bar are 0.5 mm taller.

The motor pedestal and the locating lip round the motor are 0.5 mm lower, so a motor that is thicker than
expected, or sits on a thick blob of glue, still fits.

**End magnets (2026-12-09):** a second pair of Ø4 x 1.5 magnets at x 137.0, y 101.5 / 113.5, just past the spring
pins, so the dock's pins can't lever the band's pin end up (on rev H the VIN/GND contacts didn't touch at rest).
They drop into Ø4.3 shafts in the solid end block of the cover (0.2 mm skin at the wrist face, open at the top under
the shell); a drop of CA glue holds them. Needs **dock rev G** (matching magnets, band seat 0.08 mm lower). Plan
sections: `nudgeband-case-rev-i-end-magnets-plan.png`.

Note: until the shell is screwed on, the four band pins push the board up (0.41 mm of spring). Press the board down
onto the ledges (or fit the shell) when checking the fit.

Files: `nudgeband-case-rev-i-{shell,cover,dev-shell,latch-bar}.{stl,step}`,
`nudgeband-case-rev-i-latch-bar-PRINT-standing.stl`, `nudgeband-case-rev-i-vs-h-section.png`.
Build: `python case_rev_i.py .` then `python preview_rev_i.py .` (needs build123d, trimesh, matplotlib).
