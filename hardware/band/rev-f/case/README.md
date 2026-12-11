# NudgeBand case rev F (for the rigid rev C board)

> **Rev F = rev E with a much stronger hook lip and an M2.5 socket cap screw.** On the printed rev E the hook lip
> (the bar at the antenna end of the wrist cover that tucks under the shell before the screw goes in) snapped off
> at its root. Everything else is rev E's: cell space, magnets, pin windows, LED windows, strap loops, outside
> size (44.8 x 19.3 x 10.2 mm). Rev E is kept unchanged in [`../../rev-e/case`](../../rev-e/case). The board is
> rev C's ([`../pcb`](../pcb) is a copy). Not printed yet.

![lip section, rev E and rev F](nudgeband-case-rev-f-lip-section.png)

## Why it broke

The cover prints wrist face down, so the lip stands upright with its layers stacked across it. Between the cover
rim (z 6.5) and the board's underside (z 7.2) it was only **0.95 mm** thick (plus a 0.6 mm gusset at the very
bottom), which is exactly where the bending load from the hook is highest. It splits along a layer line there.

## What changed from rev E

| | Rev E | Rev F | Why |
| --- | --- | --- | --- |
| Lip thickness | 0.95 mm below the board, 1.25 above | **1.60 mm** all the way down to the rim | no thin neck at the root |
| Under the board edge | open | **solid buttress** 1.75 mm in from the pocket edge, up to 0.1 mm under the board, 45 degree underside (no support needed) | the root section is now 3.35 mm thick; the weakest section moves up to the board face (1.60 mm, shorter lever to the hook): about **4x** the bending strength of rev E's root in the same print. The board's B side is clear there (antenna end; nearest B part TP502 at x 125.5). |
| Lip wrap round the corners | 52 degrees | **34 degrees** | keeps at least 0.8 mm of shell side wall outside the thicker lip's slot |
| Shell end wall outside the slot | 1.6 mm | 1.25 mm | |
| Screw | M2 x 6 countersunk, M2 x 3 insert | **M2.5 x 5 hex socket cap (ISO 4762 / DIN 912)**, **M2.5 x 4 heat-set insert** | all case screws move to M2.5 hex (2026-11-30) |
| Screw boss | Ø5.6, from z 3.5 | **Ø6.2** (1.3 mm round the Ø3.6 insert hole), from z 4.0 | room for the insert, 1.25 mm of cover under the head |
| Screw head | Ø4.4 countersink | **Ø5.0 counterbore, 2.6 deep** (head Ø4.5 x 2.5 sits 0.1 mm below flush) | |
| Past the insert | | Ø2.2 relief to z 8.8 (1.4 mm of roof over it) | an M2.5 x 6 also fits |

Hook height, overhang, clearances, swing, and release angle are rev E's. The shell's slot is generated from the
lip, so it follows the new lip automatically. **The dock (rev D) needs no change**: the cover's outline, wrist
face, magnets, and pin windows are rev E's.

## Checks (2026-11-30, `case_rev_f.py`)

| Check | Result |
| --- | --- |
| Shell, cover, dev shell | one valid solid each |
| Cell / board / buttress vs cover | 0 overlap (buttress 0.1 mm under the board) |
| Shell vs cover, dev shell vs cover (closed) | 0 overlap |
| Swing, 1 to 60 degrees (cover + board rocking on the antenna-end joint), shell and dev shell | 0 overlap at every step |
| Hook holds (tongue pulled 0.3 mm toward the wrist) | 1.11 mm3 > 0 (rev E 0.97) |
| Hook engages / releases | at 35 degrees tilt or more |
| Board vs shell, motor envelope vs cover | 1.09 / 0.99 mm3, the same intended contacts as rev E |
| Counterbore | solid cover all round it (more than 1.1 mm of wall) |

## Printing

PETG, no supports. **Shell and dev shell top face down**, **cover wrist face down**, as before.

The cover can't be printed on its side: its wrist face would be vertical, and the 0.2 mm skins under the magnets
would then be thinner than one extrusion line and drop out. The thicker lip and buttress fix the weak spot in the
normal orientation. For even stronger layer bonding in the lip:
- nozzle 245 to 250 °C (10 °C hotter than usual for PETG), part-cooling fan 30 % or less;
- 4 walls (or a modifier giving 100 % infill round the antenna end);
- don't print it faster than your usual outer-wall speed.

Glue the Ø4 x 1.5 mm magnets into their open pockets afterwards with a dot of CA, polarity checked against the
dock. Press one **M2.5 x 4 heat-set insert** (Ø3.6 hole, e.g. CNC Kitchen or Ruthex M2.5 x 4) into the shell
boss; close with one **M2.5 x 5 hex socket cap screw** (ISO 4762 / DIN 912, 2 mm hex key) from the wrist face.

If the hook is tight, set `CLR` to 0.2 in `../../rev-d/case/case_rev_d.py` and rebuild.

## Files

| File | What |
| --- | --- |
| `case_rev_f.py` | builds all three parts and runs the checks (`python case_rev_f.py OUT_DIR`, needs build123d); reuses rev E/D/C/A's scripts |
| `nudgeband-case-rev-f-shell.step` / `.stl` | outer shell |
| `nudgeband-case-rev-f-cover.step` / `.stl` | wrist cover |
| `nudgeband-case-rev-f-dev-shell.step` / `.stl` | open dev shell for probing on the dock |
| `nudgeband-case-rev-f-lip-section.png` | the lip, rev E and rev F, cut through the middle of the antenna end |

The assembly guide ([`docs/assembly`](../../../../docs/assembly)) still shows rev E; the steps are the same apart
from the screw and insert size.
