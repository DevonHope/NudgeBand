# NudgeBand band case rev J

Rev I's case with room for the inductive charging receiver ([`../receiver`](../receiver), [`../pcb`](../pcb)).
Only the wrist cover changes; the shell, latch bar and dev shell are rev I's, exported again under rev J names.
**The case stays 10.7 mm tall** and the cell stays at rev I's height.

![plan and section](nudgeband-case-rev-j-preview.png)

| | rev I | rev J |
| --- | --- | --- |
| Under-cell magnets (x 112.5 / 120.5) | 2 x Ø4 x 1.5 | **none**, pockets filled (metal inside the coil heats up and detunes it) |
| Under the cell | magnets in Ø4.3 pockets, 0.2 mm skin | **coil recess Ø15.5**, 0.5 mm floor, top at the cell's underside (z 1.70) |
| Cell rests on | the two magnets (z 1.70) | **two 0.7 x 8 mm ribs** at the cell's ends (z 1.70) |
| Antenna end | cell end stop x 105-106.5 | **receiver pocket** 5.6 x 8.6 x 0.4 mm in the floor, end stop cut back to x 106.15 beside it |
| End magnets (x 137) | 2 x Ø4 x 1.5 | same: they hold the band on the dock and on the charger pad |

## What goes in

- **Coil:** Würth 760308101219 (Ø15 x 0.6 mm), leads up, taped into the recess (thin double-sided tape, 0.05 mm).
- **Ferrite:** Würth 354005 sheet (0.2 mm) cut to a **Ø15.3 mm disc**, stuck on the coil. It sits between the coil
  and the cell, shields the cell from the field and raises the coupling.
- Stack: 0.5 floor + 0.05 tape + 0.6 coil + 0.05 tape + 0.2 ferrite = top at z 1.36, 0.34 mm under the cell. A coil
  at the top of its tolerance (0.85 mm) still leaves 0.09 mm.
- **Receiver board:** parts up in the pocket at the antenna end (band x 100.7-106.1, y 100.7-109.1), clear of the
  antenna keep-out (y > 109.1). A dot of CA glue holds it. Coil leads to TP1/TP2.
- **Wires:** two thin wires (0.1 mm enamelled or 36 AWG PTFE) from the receiver's TP3 (VOUT) and TP4 (GND) up past the
  cell's end, along the top of the cell (0.95 mm room under the board) to TP801 / TP802 on the board's B side.

## Checks (`python case_rev_j.py OUT_DIR`)

Every part a single valid solid. Cell, board and latch bar: 0 overlap with the cover. Coil stack (nominal and
thickest) and receiver board: 0 overlap with the cover, cell and board. The motor-lip and board-in-shell overlaps
printed by the script (0.99 / 1.09 mm³) are rev I's, unchanged.

Things to watch: re-tune the chip antenna with the coil and receiver fitted; check the motor (2 mm past the coil's
edge) doesn't detune the coil. The charger pad needs the matching end magnets (charger case rev A has them).

Files: `nudgeband-case-rev-j-{shell,cover,dev-shell,latch-bar}.{stl,step}`, `nudgeband-case-rev-j-latch-bar-PRINT-standing.stl`,
`fit-{receiver-coil,ferrite-disc,receiver-board}.step`, `nudgeband-case-rev-j-preview.png`.
Build: `python case_rev_j.py .` then `python preview_rev_j.py .` (needs build123d, trimesh, shapely, matplotlib).
Superseded sketch from the schematic stage: `coil_fit_sketch.py` / `nudgeband-rev-j-coil-fit.png`.
