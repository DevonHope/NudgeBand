# WakeBand strap patterns

**3D-printed TPU test straps (no sewing), sizes S/M/L/XL (wrist 140 to 220 mm):**

- [`tpu-rev-d/`](tpu-rev-d/): **one piece with a thread-through cinch clasp** (test build, size L only). The tail goes up through a window in the other end, pulls tight, folds back and locks on itself: either an arrow tongue in slits (3.5 mm steps) or meshing grip teeth with keepers.
- [`tpu-rev-c/`](tpu-rev-c/): **one piece**. It goes through both case loops and over the top of the case, and closes with the rev B slit lock. Printed as a single part, across the bed diagonal.
- [`tpu-rev-b/`](tpu-rev-b/): slit lock. Flat split-arrow tongues weave through two slits at both ends, with nothing standing up off the bed, so there's no layer-line weak point. Two pieces.
- [`tpu-rev-a/`](tpu-rev-a/): double stud and tuck. The stud necks load across layer lines.

## Sewn straps

- [`sewn-wrap-rev-a/`](sewn-wrap-rev-a/): **long thin stretch wrap with a pocket that encloses the pod on all sides** (envelope opening, ring + hook-and-loop closure, sizes XS to XL plus ankle and upper arm). The pod comes out of the pocket to dock.

The two older sewn straps below

Both fit the case rev A strap loops (16.6 x 2.2 mm slots, about 50 mm between the loop bars). Print the PDFs at 100% and check the 50 x 20 mm box.

| File | Strap |
| --- | --- |
| wakeband-strap-pattern-rev-a.pdf | Hook-and-loop strap: soft backing wrapped round 16 mm loop tape, hook tab at the tip. Fixed at one case loop, folds back through the other. Sizes S/M/L. |
| wakeband-strap-pattern-rev-b-elastic-buckle.pdf | Two-piece knit tube strap with 3 mm elastic channels along both edges and a 5/8 in side-release buckle under the wrist (magnetic clasp alternative noted). Sizes S/M/L. |
| make_strap_pattern.py, make_strap_pattern_rev_b.py | Generators (reportlab). Edit sizes or lengths and re-run: `python3 make_strap_pattern_rev_b.py out.pdf`. |

Neither strap passes under the case, so the wrist-side charging contacts stay clear and the motor sits on the skin.
