> **Rev I: same board, LONGER PINS.** The carrier PCB and its holes are rev H's, unchanged, and it sits at the same
> height (underside z 1.0). Rev I's board is 0.5 mm higher (B.Cu z 7.70) to give the cell more room, so the pins are
> **Mill-Max 0906-3-15-20-75-14-11-0** (A = 5.51 mm, one size up from the 0906-2's 5.00; same flange, body, plunger and
> tail). Free tip 2.60 + 5.51 = 8.11, compression 8.11 - 7.70 = **0.41 mm** of 1.40. Tails stay at z 0.85, so the dock
> (rev E, 0906-4 pins) is unchanged. The 0906-2 tables below are the rev A to H history.

> **Rev H: unchanged board.** The same as rev G. Rev H changes only the wrist cover's pin windows (see [`../case`](../case)); the pin holes in this board are not changed.

> **Rev G and rev F: unchanged board.** The same carrier, at the same height as in rev E (floor step z 1.0).

> **Rev E: unchanged board.** The same carrier; in the rev E cover it sits 0.2 mm higher (floor step z 0.9).

> **Rev D: unchanged.** The same carrier as rev A to C (a glued PCB, no printed pins), copied here so the
> revision folder is complete.

# WakeBand contact carrier (for band rev C)

> **Unchanged:** the same carrier as rev B and rev A (rev C's dock landings are where they were).

> **Identical to the rev A carrier** ([`../../rev-a/contact-carrier`](../../rev-a/contact-carrier)): same
> board, same files (they keep the `contact-carrier-rev-a` names). Rev B's dock landings are where rev A's
> were, so one carrier design fits both. The buy list is in the rev A folder
> ([`BUY-LIST.md`](../../rev-a/contact-carrier/BUY-LIST.md)).

A small bare PCB that holds the band's four dock contacts. It is glued into
a pocket in the wrist cover (`../../rev-a/case`) and doubles as the soldering
jig: the pins drop into its plated holes, which hold them square while you
solder the flanges with the cover lying wrist side down on the bench.

| Item | Value |
| --- | --- |
| Board | 2.2 x 15.1 mm, 1.6 mm FR4, 2 layers, ENIG, corner radius 0.5 mm |
| Holes | 4 x 0.6 mm plated, Ø1.4 mm pads both sides, at x 131.5, y 101.1 / 103.3 / 111.7 / 113.9 (band board coordinates) |
| Pins | 4 x Mill-Max 0906-2-15-20-75-14-11-0 (tail Ø0.43 mm in the 0.6 mm hole, flange Ø1.83 mm on the top pad) |
| Copper | pads only; each pin is its own contact (no traces) |
| Files | `contact-carrier-rev-a.kicad_pcb` (one board), `contact-carrier-rev-a-panel.kicad_pcb` (6-up panel, 48.2 x 29.1 mm), `fab/contact-carrier-rev-a-fab.zip`, `fab/contact-carrier-rev-a-panel-fab.zip` |
| DRC | 0 violations, 0 unconnected (board and panel) |

The coordinates match the main board's B-side landing pads (J601) directly,
so the KiCad file can be overlaid on the band board.

## Why 0906-2 and 1.6 mm

The pin has to reach from the wrist face to B.Cu (6.7 mm) with its tail as
the outer contact and its plunger at about mid-stroke on the board:

| | z (mm) |
| --- | --- |
| B.Cu landing pad | 6.70 |
| 0906-2 free tip: flange underside + A (5.00) | 7.30 |
| flange underside = carrier top | 2.30 |
| carrier underside, on a 0.7 mm floor step | 0.70 |
| tail end (2.30 - 1.75) | 0.55 |
| wrist face | 0 |

Compression when closed: 7.30 - 6.70 = **0.60 mm** of a 1.40 mm stroke
(mid-stroke 0.70). No cutting: every length is the catalogue length. A
thinner carrier would push the tails further out of their windows; a
longer 0906 (-3, -4) would run the spring close to full stroke.

## Ordering

- JLCPCB (or any fab): upload **`fab/contact-carrier-rev-a-panel-fab.zip`**,
  1.6 mm, ENIG, 2 layers. The single board is only 2.2 mm wide, below most
  fabs' minimum, so the panel holds six carriers, each joined to the frame
  by a 1.2 mm tab at both ends (routed slots round the rest). Snap or cut
  the tabs and file the stubs flush.
- Pins: Mill-Max 0906-2-15-20-75-14-11-0 (bulk) from Mill-Max, Digi-Key or
  Mouser; buy a few spares.

Assembly is in the case README ("Home build"). Since the 2026-11-08 review the pins are
soldered into the carrier with paste on a hotplate **before** it goes into the cover, so no solder
can reach the tails (the tails are what the dock's pins touch). Cut the panel tabs rather than
snapping them, and sand the ends so the carrier drops into its pocket.
