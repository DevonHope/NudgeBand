# NudgeBand charger rev A case

Dock rev G's case ([`../../../dock/rev-g/case`](../../../dock/rev-g/case)) turned into a charging pad. The charger
board has the dock board's outline, mounting, USB-C and LED positions, so the **tray is dock rev G's, unchanged**, and
the top plate changes only inside. 58.6 x 36.6 x 10.24 mm, like the dock.

![plan and section](nudgeband-charger-rev-a-case-preview.png)

| | dock rev G | charger rev A |
| --- | --- | --- |
| Spring pins | 4 bores + barrel slots | **filled** (no pins) |
| Magnets | 4 x Ø4 x 1.5 (x 112.5, 120.5, 137 x 2) | **2**: the end pair at x 137.0, y 101.5 / 113.5, matching band case rev I/J |
| Under the band seat | solid | **coil pocket Ø19.4**, open from below; 0.6 mm of plastic between the coil and the band |
| Plate underside | | **2 x 0.8 mm lead channel** from the coil's edge to the coil pads TP5/TP6 (x 137.6) |

## Assembly

1. Stick a Würth 354005 ferrite sheet (0.2 mm), cut to a Ø19.3 mm disc, to the back of the Würth 760308101214 coil
   (Ø19 x 0.8 mm, 26 µH).
2. Tape the coil into its pocket from below, winding side up (towards the band), ferrite down. Lay its two leads in
   the channel; after the plate goes on they drop to TP5 and TP6 on the board. Solder them before closing.
3. Glue the two end magnets in from below, same polarity rule as the dock (snap each onto the band's matching magnet
   through the cover, mark the top face).
4. Flash the charger over USB-C (hold BOOTSEL) before closing, as with the dock: the button can't be reached once the
   plate is on.
5. Plate on with 2 x M2.5 x 6 socket cap screws into M2.5 x 4 heat-set inserts (dock rev G's).

## Checks (`python charger_case_rev_a.py OUT_DIR`)

Top and tray single valid solids, 0 overlap with each other. Coil, ferrite, magnets, screws and inserts: 0 overlap
with the top, tray and board. Band case rev J seated in the recess: 0 overlap with the top. Coil centres are
**1.8 mm** apart (pad coil z -1.48..-0.68, band coil 0.43..1.03 above the seat), a little closer than the link
model's 1.9-2.3 mm, so the coupling is a bit higher; the pad sets its drive by itself.
Room for parts between the board and the plate: 2.69 mm (tallest new part, the UCC27524 SOIC-8, is 1.75 mm).

Note: the pad NTC TH1 sits on the board 6 mm past the coil's edge (x 130.6), so it reads the board next to the coil,
not the coil itself. Good enough to catch a hot pad; a later board can move it under the coil.

Files: `nudgeband-charger-rev-a-{top,tray}.{stl,step}`, `-{magnets,coil-ferrite,screws-inserts}.step`,
`nudgeband-charger-rev-a-case-preview.png`. Build: `python charger_case_rev_a.py .`, then
`python preview_charger_case.py . ../../../band/rev-j/case` (needs build123d, trimesh, shapely, matplotlib).
