# NudgeBand band case rev J (planned, not modelled yet)

Rev J's board adds an inductive charging receiver (see [`../pcb`](../pcb)). This folder holds only the fit check so
far: `nudgeband-rev-j-coil-fit.png` from `coil_fit_sketch.py` (2D plan and section, rev I numbers). The printable
case will be rev I's with these changes once the schematic is approved:

- **Coil under the cell.** A Ø15.3 mm recess in the cover floor for the Würth 760308101219 coil (Ø15 x 0.6 mm),
  centred under the cell at x 115.4, y 107.5. The coil just fits the 15.3 mm inner width; add 0.2 mm relief into
  each side wall there in case the coil is at its +0.5 mm tolerance.
- **Ferrite between coil and cell.** 0.2 mm Würth 354005 sheet, cut to about 16 x 15.3 mm, stuck on the coil. It
  shields the cell from the field and raises the coupling.
- **Floor 0.6 mm** under the coil (rev I: magnets in Ø4.3 pockets with a 0.2 mm skin). Coil + ferrite + tape is
  0.85 mm (up to 1.1 mm at the coil's tolerance), inside the 1.7 mm that the magnets use now, so **the cell stays at
  z 1.7 and the case stays 10.7 mm tall**.
- **The two under-cell magnets go.** Metal inside the coil heats up and detunes it. The rev I end magnets at x 137
  stay and hold the band on the dock and on the charger pad (both get matching magnets at that end).
- **Dock contacts stay.** The contact carrier, spring pins and their windows are unchanged, so the dock still
  flashes, rescues and charges the band.

- **Receiver add-on board** (2026-12-28, dev's choice: [`../receiver`](../receiver)). A 5.5 x 8.5 mm pocket for the
  5.4 x 8.4 x 0.8 mm board (about 1.6 mm tall with parts) at the antenna end of the cell, band x 100.7-106.1,
  y 100.7-109.1, clear of the antenna keep-out. The cell's end stop there is thinned to make room.
- **Wire route.** A 0.6 mm channel along the cover wall from the add-on board, over the cell, to the band board's
  TP801/TP802 pads above the motor.

Things to watch: the coil edge is 3.7 mm from the chip antenna's keep-out (re-tune the antenna with the coil
fitted), and the motor sits about 2 mm past the coil edge.
