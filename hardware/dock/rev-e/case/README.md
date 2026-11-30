# NudgeBand dock rev E

> **Rev E = the rev D dock with the hook lip and the printed snap clip replaced by two M2.5 screws into brass
> heat-set inserts.** Rev D's clip hooked under its post by only 0.35 mm, which is about the size of normal FDM
> tolerances, so printed docks came out loose. Rev E uses a standard bolted joint that clamps the plate to the tray.
> Everything else (outline, band recess, magnets, spring-pin bores, LED skins and sight holes, strap channels, rubber
> feet) is rev D's. The dock PCB is rev C's ([`../pcb`](../pcb) is a copy). Rev D is kept in
> [`../../rev-d`](../../rev-d). Works with band case rev E and rev F (same wrist face).

![screw sections and top view](wakeband-dock-rev-e-screw-section.png)

## The joint

- **Screws:** two **M2.5 x 8 hex socket countersunk (flat head, 90 degree) screws**, ISO 10642 style, head about
  Ø4.7 mm, 1.5 mm hex key. They go down through the plate's two back corners (the solid strip behind the band recess,
  either side of the USB-C notch) and sit flush in Ø5.0 mm 90 degree countersinks. The countersinks also centre the
  plate on the screws, so the spring-pin plungers line up with their bores.
- **Inserts:** two **M2.5 x 4 mm brass heat-set inserts** (the band case uses the same insert) in Ø3.6 x 4.9 mm holes in
  the tray's solid end blocks, top 0.1 mm below the joint face. The screw engages the full 4 mm of thread (about 1.6
  diameters, the usual minimum for brass inserts in plastic is 1.5) and stops 0.15 mm above the hole bottom.
- **Walls round the inserts:** at least 1.0 mm everywhere (about 2 mm to the outline, 2.95 mm to the strap
  channel, 1.3 mm of floor below, 0.9 mm where a rubber-foot ring groove passes under the right one). The tray's right end block grows 1.4 mm inward behind the strap channel (x 140.2,
  0.2 mm clear of the PCB edge, like the existing PCB corner stop) so the right insert has 1.0 mm to the cavity.
- **Plate holes:** Ø2.8 mm clearance (FDM holes print about 0.1 mm small, so this ends close to ISO 273's 2.7 fine
  fit). The countersinks keep at least 1.27 mm to the outline and 0.34 mm to the band recess's lead-in chamfer at
  the top face (1.15 mm just below it).
- **Why not screws from underneath, as rev D first tried:** the plate is only 3.25 mm thick (2.05 mm under the band
  recess), too thin to hold an M2.5 insert (4 mm long) or a captive nut with plastic left under it. A nut pressed into
  the plate's underside is pulled out of its pocket by the screw, so it only clamps the tray. The tray's end blocks
  are 6.2 mm deep, so the thread goes there and the screws go in from the top.
- **Front edge:** rests on the tray, as rev C and D. The two screws are 48.5 mm apart and the 3.25 mm plate is stiff,
  so the front stays down. If a print is warped and the front edge gaps, say so: a third screw doesn't fit at the
  front (that strip is only 4.15 mm deep), but the plate can be made thicker there.

## Assembly (replaces rev D's steps 3 and 4)

1. **Before anything else, set the two inserts** into the tray with a soldering iron and an insert tip at about
   230 to 245 C for PETG. Press straight down until the insert's top is just below the tray's top face. Let it cool,
   then check the top face is flat (shave any raised ring with a blade).
2. Solder the spring pins, flash the dock and lay the PCB in the tray (as rev C).
3. Glue the magnets into the plate (as rev D).
4. Lay the plate on the tray, guiding the spring-pin plungers into their bores, and fit the two screws. **Tighten them
   only until the plate is seated and the heads are flush** (about 0.1 to 0.15 N m, finger-tight on a small hex key).
   Overtightening crushes the PETG countersink.
5. Stick on the rubber feet inside their rings.

To re-flash: take out the two screws and lift the plate off. Brass inserts survive many re-assemblies, unlike
threads cut into the plastic.

## Hardware (for 1 dock, plus spares)

| What | Spec | Per dock | Notes |
| --- | --- | --- | --- |
| Screw | M2.5 x 8 hex socket countersunk, 90 deg (ISO 10642 style), A2 stainless or black steel | 2 | 1.5 mm hex key |
| Heat-set insert | M2.5 x 4 mm brass, for a Ø3.6 mm hole | 2 | same insert as band case rev F |

## Checks (2026-11-30, `dock_rev_e.py`)

| Check | Result |
| --- | --- |
| Top plate, tray | one valid solid each |
| Top vs tray, closed | 0 overlap |
| Clash, closed: PCB, spring pins, magnets, screws, inserts, against plate, tray and the band's wrist cover | 0 overlaps |
| Screw | tip z -6.80, insert z -6.15 to -2.15: full 4.0 mm engaged; 0.15 mm clear of the hole bottom |
| Walls round the inserts | left 2.09 outline / 2.10 cavity / 2.95 channel; right 1.97 / 1.00 / 2.95; floor 1.29 |
| Countersink to outline / band recess (top face) | left 1.39, right 1.27 / 0.34 both |
| Print check (`../../../tools/printcheck.py`) | one solid each; no overhangs, no knife edges; tray: no bridges or thin spots; plate: only rev C's USB-C pocket bridge and the 0.2 mm magnet / 0.4 mm LED skins |

## Files

| File | What |
| --- | --- |
| `wakeband-dock-rev-e-top.step` / `.stl` | top plate (print this, underside down) |
| `wakeband-dock-rev-e-tray.step` / `.stl` | tray (print this, floor down) |
| `wakeband-dock-rev-e-magnets.step`, `-spring-pins.step`, `-screws-inserts.step`, `-strap-standin.step` | fit-check models |
| `wakeband-dock-rev-e-screw-section.png` | sections through the screws and a top view |
| `dock_rev_e.py`, `preview_rev_e.py` | build the parts and run the checks; draw the sections |

    python dock_rev_e.py OUT_DIR
    python preview_rev_e.py OUT_DIR

Print both parts in PETG as before: 0.4 mm nozzle, 0.2 mm layers or finer, 4 walls round the holes help the
inserts grip.
