# NudgeBand dock rev E

> **Rev E = the rev D dock with the hook lip and the printed snap clip replaced by two M2.5 hex socket cap screws into
> brass heat-set inserts, on diagonally opposite corners, with the heads sunk in counterbored wells.** Rev D's clip
> hooked under its post by only 0.35 mm, about the size of normal FDM tolerances, so printed docks came out loose.
> Rev E uses a standard bolted joint that clamps the plate to the tray. To fit proper wells the dock is **0.8 mm taller
> and 5.5 mm wider at the front**: 58.6 x 36.6 x 10.24 mm (rev D 58.6 x 31.1 x 9.44). The band still sits on the same
> recess floor, so the spring pins, magnets and band fit are unchanged. The dock PCB is rev C's
> ([`../pcb`](../pcb) is a copy). Rev D is kept in [`../../rev-d`](../../rev-d). Works with band case rev E and rev F.

![screw sections and top view](wakeband-dock-rev-e-screw-section.png)

## The joint

- **Screws:** two **ISO 4762 M2.5 x 6 hex socket cap screws** (head Ø4.5 x 2.5 mm, 2 mm hex key), at the
  **back-left** (x 95.3, y 121.6, behind the band recess) and **front-right** (x 139.5, y 93.1, in front of it)
  corners, so the plate is clamped across its diagonal.
- **Wells:** Ø5.2 x 2.8 mm counterbores, so each head sits 0.3 mm below the top with 1.2 mm of plate under it. Clear
  of the outline by at least 1.2 mm and of the band recess by 0.74 mm at its lead-in chamfer (1.15 mm below it).
- **Inserts:** two **M2.5 x 4 mm brass heat-set inserts** (the band case uses the same insert) in Ø3.6 x 4.9 mm holes
  in solid tray, top 0.1 mm below the joint face. The screw engages the full 4 mm of thread (1.6 diameters; 1.5 is the
  usual minimum for inserts in plastic) and stops 0.15 mm above the hole bottom. At least 1.1 mm of plastic round
  each insert (about 2 mm to the outline), 1.3 mm of floor below.
- **What grew, and why:**
  - **Taller (plate top z 1.2 -> 2.0):** a socket cap head is 2.5 mm tall; with a 0.3 mm sink and 1.2 mm under it the
    plate needs 4 mm at the screws, and rev D's plate was 3.25. The plate's underside, the tray and the band recess
    floor (z 0) don't move, so the band sits 2.0 mm deep in its recess instead of 1.2.
  - **Wider at the front (y 94.5 -> 89.0):** rev D had only 2.65 mm between the front outline and the band recess,
    too little for any screw. The tray is now solid in front of the PCB (y < 96.0) to carry the front-right insert. The
    back (USB-C) face doesn't move, so the USB-C plug reaches the socket exactly as before. The strap channels stay
    centred on the band.
  - The tray's right end block also grows 1.4 mm inward (x 140.2, 0.2 mm clear of the PCB edge, like the existing PCB
    corner stop).
- **Magnet skin 0.24 mm** (rev C/D 0.20): the plastic between each magnet pocket and the band's recess floor. Printed
  underside down, the pocket's roof is a bridge, and a single 0.2 mm skin layer over it failed to print. 0.24 mm is
  exactly 3 layers at 0.08 mm layer height (both of its boundaries sit at the same fraction of a layer above the bed).
  The magnets now sit at z -0.26 to -1.76 (0.04 mm deeper than rev D), pocket still Ø4.3 and open below.
  ![magnet skin](wakeband-dock-rev-e-magnet-skin.png)
- **Plate holes:** Ø2.8 mm clearance (FDM holes print about 0.1 mm small, so this ends close to ISO 273's 2.7 fine fit).

## Assembly (replaces rev D's steps 3 and 4)

1. **First, set the two inserts** into the tray with a soldering iron and an insert tip at about 230 to 245 C for
   PETG. Press straight down until the insert's top is just below the tray's top face. Let it cool, then check the top
   face is flat (shave any raised ring with a blade).
2. Solder the spring pins, flash the dock and lay the PCB in the tray (as rev C).
3. Glue the magnets into the plate (as rev D).
4. Lay the plate on the tray, guiding the spring-pin plungers into their bores, and fit the two screws with a 2 mm
   hex key. **Tighten only until the plate is seated** (about 0.15 to 0.2 N m, firm with a small key held by its short
   end). Overtightening crushes the PETG under the head.
5. Stick on the rubber feet inside their rings (the front pair moved 5.5 mm forward with the outline).

To re-flash: take out the two screws and lift the plate off. Brass inserts survive many re-assemblies.

## Hardware (per dock)

| What | Spec | Per dock | Notes |
| --- | --- | --- | --- |
| Screw | ISO 4762 (DIN 912) M2.5 x 6 hex socket cap, A2 stainless or black steel | 2 | 2 mm hex key |
| Heat-set insert | M2.5 x 4 mm brass, for a Ø3.6 mm hole | 2 | same insert as band case rev F |

## Checks (2026-11-30, `dock_rev_e.py`)

| Check | Result |
| --- | --- |
| Top plate, tray | one valid solid each |
| Top vs tray, closed | 0 overlap |
| Clash, closed: PCB, spring pins, magnets, screws, inserts, against plate, tray and the band's wrist cover | 0 overlaps |
| Band rev E shell and cover STEPs against the new plate | 0 overlap |
| Screw | tip z -6.80, insert z -6.15 to -2.15: full 4.0 mm engaged; 0.15 mm clear of the hole bottom |
| Walls (back-left / front-right) | well to outline 1.22 / 1.50, well to recess 0.74 / 1.54; insert to outline 2.02 / 2.30, to cavity 1.30 / 1.10; insert floor 1.29 |
| Print check (`../../../tools/printcheck.py`) | one solid each; no overhangs, no knife edges; tray: no bridges or thin spots; plate: only rev C's USB-C pocket bridge and the 0.2 mm magnet / 0.4 mm LED skins |

## Files

| File | What |
| --- | --- |
| `wakeband-dock-rev-e-top.step` / `.stl` | top plate (print this, underside down) |
| `wakeband-dock-rev-e-tray.step` / `.stl` | tray (print this, floor down) |
| `wakeband-dock-rev-e-magnets.step`, `-spring-pins.step`, `-screws-inserts.step`, `-strap-standin.step` | fit-check models |
| `wakeband-dock-rev-e-screw-section.png` | sections through the screws and a top view |
| `dock_rev_e.py`, `preview_rev_e.py` | build the parts and run the checks; draw the sections |
| `sc/wakeband-dock-rev-e.sc` | SolidCraft design: top plate, tray, magnets, screws and inserts, spring pins and strap stand-in as components |
| `sc/wakeband-dock-rev-e-top.sc`, `sc/wakeband-dock-rev-e-tray.sc` | SolidCraft designs of the two printed parts on their own |
| `sc/wakeband-dock-rev-e-sc-preview.png` | SolidCraft render of the full design |

The `.sc` files are the STEP exports imported into SolidCraft 0.52 (exact solids, no sketch/parameter history): edit
them directly in SolidCraft. They don't feed back into `dock_rev_e.py`, so a change made there has to be carried into
the script (or the script retired) before the next regeneration.

    python dock_rev_e.py OUT_DIR
    python preview_rev_e.py OUT_DIR

Print both parts in PETG as before (0.4 mm nozzle, 0.2 mm layers or finer). Four walls round the holes help the
inserts grip.
