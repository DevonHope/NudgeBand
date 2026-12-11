# NudgeBand dock rev G

**Why:** resting on the dock by its own weight, the band's VIN/GND contacts didn't touch (pressing that end charged at
once). All the magnets sat on one side of the spring pins (magnets x 112.5 / 120.5, pins x 131.5), so the four pins
(about 45 g each) levered the pin end of the band up until there was almost no contact force left, and whichever
pair sat a hair higher lost contact.

**Changes from rev E:**
- **Second magnet pair** at x 137.0, y 101.5 and 113.5 (just past the pins, one beside each pin pair), same Ø4 x 1.5
  mm magnets and pockets, glued in from below. Matches the new pair in band case rev I. The pins now sit between
  the magnet pairs, so the band is pulled flat onto them.
- **Band seat one 0.08 mm layer lower** (user's request): the band sits 0.08 mm deeper, so the dock pins press 0.48 mm
  instead of 0.40. All four magnet pockets end 0.08 mm lower too, so their skin stays 0.24 mm (3 layers).
- Everything else (PCB, pins, screws, inserts, tray) is rev E's. The tray is unchanged; it's exported again here so
  the folder is complete.

Magnet polarity: fit the new pair the same way as the first pair (snap each dock magnet onto the band's matching
magnet through the cover, mark the top face, glue it in that way up).

Files: `nudgeband-dock-rev-g-{top,tray}.{stl,step}`, magnets / pins / screws STEP, `nudgeband-dock-rev-g-end-magnets-section.png`.
Build: `python dock_rev_g.py .`
