# NudgeBand case rev G: separate latch bar, printed on its side (alternative to rev F)

> **Rev G = rev F with the hook lip made as its own small part, the latch bar, which prints standing on its end so
> every layer is the whole hook profile.** The bending load that snapped rev E's lip now runs along the layers
> instead of across them, and nothing on any part needs support. Shell, screw (M2.5), magnets, pin windows, LED
> windows, strap loops and outside size are rev F's; the dock is unchanged. The board is rev C's
> ([`../pcb`](../pcb) is a copy). Rev F (one-piece cover, thicker lip) stays in [`../../rev-f`](../../rev-f): print
> whichever you like; their shells are **not** interchangeable (the slot differs). Not printed yet.

![fitting the latch bar](nudgeband-case-rev-g-latch-section.png)

## Why not print the whole case on its side

The cover has to print wrist face down: on its side, the 0.2 mm skins under the magnets would stand vertical, thinner
than one extrusion line, and the open cavity would need support everywhere. So only the part that needs it, the
hook, is printed on its side.

## The parts

| Part | Print | Notes |
| --- | --- | --- |
| Latch bar (`-latch-bar-PRINT-standing.stl`) | **standing on its end**, 3.1 x 4.8 mm footprint, 12.7 mm tall, no support. Use a 5 mm brim (or print 3 to 4 bars spaced 10 mm apart so each layer has time to cool). PETG, 100 % infill. | rev F's lip profile (1.6 mm thick, same hook) on a stem with a foot |
| Wrist cover | wrist face down, no support | rev F's cover without the lip; a pocket in the antenna end takes the bar. The rim over the foot has a 45 degree underside |
| Shell / dev shell | top face down, no support | rev F's, with the slot cut for the straight bar |

`-latch-bar.stl` / `.step` is the bar in its place in the assembly (for CAD); print the `PRINT-standing` one.

## Fitting

1. Drop the bar straight down into the pocket at the antenna end, hook facing outward, sitting 0.95 mm inward of its
   final place (left picture).
2. Slide it outward until it stops: its foot tucks under the cover's rim (right picture). A dot of CA on the stem is
   optional.
3. Fit the board as usual. Its edge sits against the inner face of the bar's lip, so the bar can't slide back.
4. Close as before: tip the cover in at the antenna end so the hook tucks under the shell, swing the motor end down,
   M2.5 x 5 socket cap screw (into the M2.5 x 4 insert).

## Checks (2026-11-30, `case_rev_g.py`)

| Check | Result |
| --- | --- |
| Shell, cover, dev shell, latch bar | one valid solid each |
| Bar vs cover / shell / board / cell (in place) | 0 overlap (0.12 mm fit in the pocket, 0.1 mm under the board) |
| Bar dropping in at its drop-in place | 0 overlap with the cover |
| Bar lifted 0.3 mm in place | hits the rim over the foot (1.29 mm3): the foot holds it |
| Bar slid 0.4 mm back inward | hits the board (2.54 mm3): the board locks it |
| Hook holds (bar pulled 0.3 mm toward the wrist) | 0.85 mm3 > 0 (rev F 1.11: straight bar, no corner wraps) |
| Swing 1 to 60 degrees (cover + bar + board), shell and dev shell | 0 overlap at every step |
| Hook engages / releases | at 15 degrees tilt or more (rev F 35): with the screw in, the cover can't tilt |
| Cover wall beside the foot / rim over the foot | 0.98 mm / 1.08 mm at its thinnest, joined to the full end wall at both ends of the pocket |

## Files

| File | What |
| --- | --- |
| `case_rev_g.py` | builds everything and runs the checks (`python case_rev_g.py OUT_DIR`, needs build123d); builds on rev F's script |
| `nudgeband-case-rev-g-shell.step` / `.stl` | outer shell |
| `nudgeband-case-rev-g-cover.step` / `.stl` | wrist cover |
| `nudgeband-case-rev-g-dev-shell.step` / `.stl` | open dev shell for probing on the dock |
| `nudgeband-case-rev-g-latch-bar.step` / `.stl` | latch bar in its place (assembly frame) |
| `nudgeband-case-rev-g-latch-bar-PRINT-standing.stl` | latch bar standing on its end, ready to slice |
| `nudgeband-case-rev-g-latch-section.png` | fitting the bar, cut through the middle of the antenna end |
