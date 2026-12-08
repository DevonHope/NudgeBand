# NudgeBand case rev H: wider pin windows (rev G otherwise)

> **Rev H = rev G with wider pin windows in the wrist cover.** The windows are the openings in the wrist face where
> the dock's four spring-pin plungers reach up to the band's pin tails. Only the cover changes. The band PCB and the
> contact carrier, including their pin holes, are rev G's, unchanged ([`../pcb`](../pcb),
> [`../contact-carrier`](../contact-carrier) are copies). Shell, latch bar, dev shell, M2.5 screw, magnets, LED
> windows and outline are rev G's: see [`../../rev-g/case/README.md`](../../rev-g/case/README.md) for printing and
> fitting. Works with the unchanged dock (rev D / rev E). Not printed yet.

![rev G vs rev H pin windows](nudgeband-case-rev-h-pin-windows.png)

## The change

| | rev E to G | rev H |
| --- | --- | --- |
| Window shape | one cone per pin (the two pins of a pair merge only near the face) | one tapered slot per pin pair, running the length of the pair (2.2 mm pitch) |
| Width at the wrist face | Ø2.6 | 3.4 mm |
| Width at the carrier (z 1.0) | Ø1.6 | 2.0 mm |
| Room round the Ø1.07 dock plunger at the tail (z 0.85) | 0.34 mm each side | 0.57 mm each side |
| Wall angle | 27 degrees off vertical | 35 degrees off vertical (prints wrist face down with no support) |

With the band up to 0.15 mm off-centre in the dock's recess, the plunger has room to spare on its way to the tail,
and there is no thin web left between the two windows of a pair. The carrier still rests on the floor step all round
each slot (17.8 mm2 of its 33.2 mm2 underside, rev G 24.9): glue it in as before.

## Checks (`case_rev_h.py`)

| Check | Result |
| --- | --- |
| Shell, cover, dev shell, latch bar | one valid solid each |
| Cover vs cell / board / latch bar | 0 overlap (as rev G) |
| Cover vs LRA | 0.99 mm3, same as rev G (the motor's adhesive face on its pedestal) |
| Dock plungers vs cover, band centred and 0.15 / 0.3 mm off-centre | 0 overlap |
| Wall from the slot to the screw head counterbore, at the wrist face | 0.90 mm |
| Cover material removed vs rev G | 9.7 mm3 |

## Files

| File | What |
| --- | --- |
| `case_rev_h.py` | builds everything and runs the checks (`python case_rev_h.py OUT_DIR`, needs build123d); builds on rev G's script |
| `preview_rev_h.py` | draws `nudgeband-case-rev-h-pin-windows.png` (rev G vs rev H) |
| `nudgeband-case-rev-h-cover.step` / `.stl` | wrist cover (the only changed part) |
| `nudgeband-case-rev-h-shell.step` / `.stl`, `-dev-shell`, `-latch-bar`, `-latch-bar-PRINT-standing.stl` | rev G's parts, re-exported under rev H names so the folder is complete |
