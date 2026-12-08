# Final plate: Bambu Lab X1C, PETG (band case rev H + dock rev E + pin jigs)

Every printed part of the current build on one 256 x 256 mm plate, each already turned to its print orientation.

| File | What |
| --- | --- |
| `plate-rev-h-band-dock-jigs-petg.3mf` | the plate (geometry only, 9 objects) |
| `preview-plate-rev-h.png` | the plate from above |
| `make_plate.py` | rebuilds the 3MF and the preview from the STLs in `../../band/rev-h/case`, `../../dock/rev-e/case` and `../../jigs` |

![plate](preview-plate-rev-h.png)

| Part | Orientation | Height |
| --- | --- | --- |
| Band shell (rev H) | top face down | 6.2 mm |
| Band wrist cover (rev H) | wrist face down | 7.2 mm |
| Latch bar x 3 (rev H; 1 needed, 2 spares) | standing on its end, 10 mm apart so each layer cools | 12.7 mm |
| Dock tray (rev E) | floor down | 6.2 mm |
| Dock top plate (rev E) | flat underside down | 4.0 mm |
| Band carrier pin jig | flat bottom down, seats up | 8.0 mm |
| Dock pin jig | flat bottom down, seats up | 9.0 mm |

## Bambu Studio settings (X1C, 0.4 mm nozzle)

Open the 3MF in Bambu Studio and answer **Yes** if it asks to load geometry only.

- **Filament:** PETG (Bambu PETG HF or Generic PETG). **Plate:** Textured PEI (glue stick on smooth PEI).
- **Process:** **0.08 mm Extra Fine @BBL X1C** for the whole plate. Three thin features need it: the dock top's
  0.24 mm magnet skins (3 layers), the band cover's 0.2 mm magnet skins, and the jigs' 0.32 mm pin seats (4 layers).
  It is a long print; if you'd rather not, print the jigs and the dock top at 0.08 mm and the rest at 0.12 to 0.16 mm
  on a second plate.
- Wall loops **4** (band parts and around the dock's insert holes), supports **off**, brim **off** except on the latch
  bars.
- **Latch bars:** select the three bars, Object settings, **brim 5 mm** and **infill 100 %**.
- No pause: the band and dock magnets are glued in after printing.

## After printing

Follow the assembly guide (`docs/assembly/nudgeband-assembly-guide-rev-h.pdf`): inserts (1 in the band shell,
2 in the dock tray), pins soldered in the jigs, magnets glued in, the latch bar slid into the cover.
