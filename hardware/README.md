# WakeBand hardware

Everything is grouped by **what it is** (band or dock), then **revision**, then **PCB or printed case**:
every revision folder carries its own `pcb/` and its own `case/` (the models to print).
Build the rev C boards (rev B plus the 2026-11-08 review fixes; every part assembled by JLCPCB) with **band case
rev I** and **dock rev G**: both close with a hook latch and M2.5 socket cap screws (no printed alignment pins). Rev A to rev C are kept unchanged
for reference: a new revision always gets its own folder.

```
hardware/
├── band/                    the wristband
│   ├── rev-a/
│   │   ├── pcb/             rigid band board, ISP2454 module (rigid-rev-a.kicad_pro)
│   │   ├── case/            shell + wrist cover (print)
│   │   └── contact-carrier/ small PCB holding the 4 spring pins in the cover, + BUY-LIST.md
│   ├── rev-b/               superseded by rev C (as reviewed on 2026-11-08)
│   │   ├── pcb/             rigid band board, nRF54L10 bare chip (rigid-rev-b.kicad_pro)
│   │   ├── case/            rev B shell + wrist cover
│   │   └── contact-carrier/ same carrier as rev A
│   ├── rev-c/               rev B + 2026-11-08 review fixes
│   │   ├── pcb/             rigid band board (rigid-rev-c.kicad_pro)
│   │   ├── case/            shell + wrist cover, same geometry as rev B
│   │   └── contact-carrier/ same carrier as rev A and rev B
│   ├── rev-d/               rev C board, case with a hook latch instead of press-fit pins
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover rev D
│   │   └── contact-carrier/ same carrier as rev A to C
│   ├── rev-e/               rev D case for the 17.25 x 10 x 5.05 cell, Ø4 magnets (printed: hook lip snapped)
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover rev E, plus an open dev shell for probing on the dock
│   │   └── contact-carrier/ same carrier, sits 0.2 mm higher in the rev E cover
│   ├── rev-f/               build this: rev E with a much stronger hook lip and an M2.5 socket cap screw
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover + dev shell rev F
│   │   └── contact-carrier/ same carrier as rev E (unchanged)
│   ├── rev-g/               alternative to rev F: the hook is a separate latch bar printed on its side
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover + latch bar + dev shell rev G
│   │   └── contact-carrier/ same carrier as rev E (unchanged)
│   ├── rev-h/               rev G with wider pin windows in the wrist cover (PCB and carrier unchanged)
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover + latch bar + dev shell rev H
│   │   └── contact-carrier/ same carrier as rev E (unchanged)
│   ├── rev-i/               build this: rev H 0.5 mm taller (room over the cell), lower motor pedestal, 0906-3 band pins,
│   │   │                    second magnet pair at the pin end (needs dock rev G)
│   │   ├── pcb/             copy of rev C's board (unchanged)
│   │   ├── case/            shell + wrist cover + latch bar + dev shell rev I
│   │   └── contact-carrier/ same carrier PCB, 0906-3 pins
│   ├── rev-j/               DRAFT: rev C board + inductive charging receiver (schematic only, not laid out)
│   │   ├── pcb/             schematic rigid-rev-j (the .kicad_pcb is still rev C's), link model in pcb/wireless/
│   │   └── case/            coil fit sketch; the rev J wrist cover is not modelled yet
│   └── archive/flex-rev-a/  early flex-PCB design (not built)
├── dock/                    the charging / programming dock
│   ├── rev-a/
│   │   ├── pcb/             dock PCB (dock-pcb-rev-a.kicad_pro)
│   │   └── case/            dock housing rev A (superseded)
│   ├── rev-b/               superseded by rev C (as reviewed on 2026-11-08)
│   │   ├── pcb/             dock PCB, rev A circuit, stocked pins (dock-pcb-rev-b.kicad_pro)
│   │   └── case/            dock housing rev B
│   ├── rev-c/               rev B + 2026-11-08 review fixes
│   │   ├── pcb/             dock PCB with pin ESD, decoupling, no vias under paste (dock-pcb-rev-c.kicad_pro)
│   │   └── case/            dock housing rev C (plate held by two printed pins)
│   ├── rev-d/               rev C PCB, housing with a hook lip + snap clip (printed loose)
│   │   ├── pcb/             copy of rev C's dock PCB (unchanged)
│   │   └── case/            dock housing rev D
│   ├── rev-e/               rev C PCB, plate held by two sunk M2.5 screws at opposite corners
│   │   ├── pcb/             copy of rev C's dock PCB (unchanged)
│   │   └── case/            dock housing rev E
│   └── rev-g/               build this: rev E + a second magnet pair at the pin end, band seat 0.08 mm lower
│       ├── pcb/             copy of rev C's dock PCB (unchanged)
│       └── case/            dock housing rev G (print)
├── charger/                 inductive charging pad for band rev J
│   └── rev-a/               DRAFT: schematic only (RP2040 + UCC27524 coil driver)
│       ├── pcb/
│       └── case/            notes only, not modelled yet
├── print-plates/x1c-rev-i/  one Bambu X1C plate with every printed part (band case rev I, dock rev G, both jigs)
├── print-plates/x1c-rev-h/  the same for band case rev H + dock rev E (superseded)
├── jigs/                    3D-printed soldering jigs for the spring pins (band contact carrier + dock PCB)
├── reviews/                 design reviews (latest: 2026-11-08, two advisors per board)
├── strap/                   strap sewing patterns + printable TPU strap (tpu-rev-a)
└── tools/                   printcheck.py (printability check for the printed parts)
```

## What to order and print (band case rev I, dock rev G)

| What | Where | How |
| --- | --- | --- |
| Band PCB, assembled | [`band/rev-c/pcb/fab/jlcpcb/`](band/rev-c/pcb/fab/jlcpcb) | JLCPCB Standard PCBA (rev D uses the rev C boards), 2 panels of 2 x 2 (see its README, "Ordering") |
| Contact carrier PCB | [`band/rev-c/contact-carrier/fab/`](band/rev-c/contact-carrier/fab) | bare PCB, panel of 6, 1.6 mm |
| Dock PCB, assembled | [`dock/rev-c/pcb/fab/dock-pcb-rev-c-fab.zip`](dock/rev-c/pcb/fab) | JLCPCB, top side (BOM + CPL inside the zip) |
| Spring pins, magnets, feet, glue | [`band/rev-a/contact-carrier/BUY-LIST.md`](band/rev-a/contact-carrier/BUY-LIST.md) | Mouser, Indigo |
| Band shell, wrist cover, latch bar | [`band/rev-i/case/`](band/rev-i/case) | build this: rev H 0.5 mm taller, with a second magnet pair at the pin end; band pins Mill-Max **0906-3**-15-20-75-14-11-0. PETG; shell top face down, cover wrist face down (glue the four Ø4 x 1.5 mm magnets in after printing), latch bar standing on its end; M2.5 x 5 socket cap screw into an M2.5 x 4 heat-set insert |
| Band case, one-piece cover | [`band/rev-f/case/`](band/rev-f/case) | alternative: the hook lip is part of the cover (rev E pin windows) |
| Dev shell (bring-up) | [`band/rev-i/case/nudgeband-case-rev-i-dev-shell.stl`](band/rev-i/case) | PETG in a bright colour, top face down: open roof for probing on the dock |
| Dock top plate and tray | [`dock/rev-g/case/`](dock/rev-g/case) (`-top.stl`, `-tray.stl`) | PETG, flat faces down, no supports, 0.08 mm layers; 4 x Ø4 x 1.5 magnets; 2 x M2.5 x 6 hex socket cap screws + 2 x M2.5 x 4 heat-set inserts |
| Everything on one plate | [`print-plates/x1c-rev-i/`](print-plates/x1c-rev-i) | Bambu X1C, PETG, 0.08 mm layers: band case rev I + 3 latch bars, dock rev G, both jigs |
| Hole gauge | [`jigs/hole-gauge/`](jigs/hole-gauge) | 1.2 mm test plate of labelled holes, to size the jig holes for your printer |
| Pin soldering jigs | [`jigs/`](jigs) | PETG, seat face up, 0.08 or 0.16 mm layers; one for the carrier panel, one for the dock PCB |
| Strap | [`strap/`](strap) | sewing pattern PDFs; TPU printed strap STLs in `strap/tpu-rev-a` |

Each folder's README has the details: firmware notes and antenna tuning (band PCB), assembly (case),
flashing the dock and programming the band (dock PCB).
