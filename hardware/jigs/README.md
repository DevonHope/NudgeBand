# Spring-pin soldering jigs

Two small 3D-printed jigs that hold the Mill-Max 0906 spring (pogo) pins **straight, square to the board and at the
right height** while you solder them. Print in PETG.

| Jig | For | Pins | Size |
| --- | --- | --- | --- |
| `nudgeband-band-carrier-pin-jig.stl` | band contact carrier: the whole 6-up panel as it comes from the fab, or loose carriers (any band rev) | 24 x 0906-2-15-20-75-14-11-0 | 54.9 x 35.8 x 8.0 mm |
| `nudgeband-dock-pin-jig.stl` | dock PCB (rev C board, used by dock rev C, D and E) | 4 x 0906-4-15-20-75-14-11-0 | 46.7 x 33.2 x 9.0 mm |

![band carrier jig](nudgeband-band-carrier-pin-jig-preview.png)
![dock jig](nudgeband-dock-pin-jig-preview.png)

## How they work

The pins stand **upside down** in the jig: plunger down in a bore, flange up on a flat seat. The board goes on
**top side down**, so each tail pokes up through its plated hole and you solder from above. The board's weight (or a
finger) presses each flange flat against its pad, and a flange clamped flat between pad and seat can't tilt: that is
what keeps the pins square. The bores only set where each pin stands, and the plunger hangs free in its bore (never
compressed, so the spring can't lift the pin).

- **Seat:** 0.32 mm below the support plane, so a 0.41 mm flange stands 0.09 mm proud and the board rests on the
  flanges. 0.32 is a whole number of 0.08 and 0.16 mm layers: **print the jig at 0.08 or 0.16 mm layers** (at 0.2 mm
  the seat may come out 0.4 deep and the flanges would no longer touch). Ironing the top helps.
- **Bores:** body Ø1.70 (pin Ø1.50), merged into one slot per pin pair; plunger Ø1.35 (pin Ø1.07), separate holes,
  through to the bottom. FDM holes print about 0.1 to 0.15 mm small. If a pin won't drop in, run a **1.6 mm drill**
  through by hand; if pins rattle, scale the bore numbers in `pin_jigs.py` down.
- **Band jig:** a 1 mm frame round the panel outline (0.35 mm clearance). The pins themselves locate the panel or a
  loose carrier, so the frame is only a guide; loose carriers drop onto any column of 4 seats.
- **Dock jig:** the dock PCB's top side is covered in parts, so it lies over a 2.2 mm cavity, 4.0 mm under the USB-C
  socket (open out the back) and the BOOTSEL switch. It rests on four posts in the part-free spots and on a seat strip
  under the four pins (its top is the flange seat). Every part's courtyard from the KiCad file was checked against the
  jig: none touch. A pad under the USB-C shell, 0.1 mm clear, stops the board if you press hard there.

## Use

1. Drop the pins in, plunger first, so each flange sits on its seat.
2. **Band carrier:** put a little solder paste on each top pad (the side the flanges go on). **Dock:** nothing.
3. Lay the panel / carrier / dock PCB on top, **top side down**, guiding the tails through the holes. It sits on the
   flanges.
4. Solder each tail from above with a fine iron, holding the board down lightly.
   - **Band carrier:** the tails are what the dock's pins touch, so keep solder off them: heat the bottom pad and
     tail for a couple of seconds and let the paste under the flange reflow; add only a touch of wire if the pad
     doesn't wet. (This replaces the hotplate: the jig is PETG and can't go on a hotplate.)
   - **Dock:** solder normally; a small fillet on the tail is fine. The GND pin (P3) has a thermal relief.
5. Keep each joint short (2 to 3 s): the pin conducts heat into its seat, and PETG softens around 80 C. Let it cool,
   lift the board straight up. Check each pin stands square; a worn seat or bore means it's time to print a new jig.
6. Carrier panel: cut the tabs afterwards as in the carrier README.

## Files

| File | What |
| --- | --- |
| `pin_jigs.py` | builds both jigs and runs the checks (`python pin_jigs.py OUT_DIR`, needs build123d) |
| `preview_pin_jigs.py` | draws the two preview images |
| `nudgeband-*-pin-jig.step` / `.stl` | the jigs |
| `nudgeband-*-pin-jig-pins.step` | the pins standing in each jig (fit check) |

## Checks (`pin_jigs.py`)

| Check | Band jig | Dock jig |
| --- | --- | --- |
| One valid solid | yes | yes |
| Pins vs jig, board vs jig, pins vs board | 0 / 0 / 0 | 0 / 0 / 0 |
| Pins dropped 0.1 mm hit the seat (flange carries the pin) | yes | yes |
| Dock parts (55 F.CrtYd courtyards, heights: J1 3.25, SW1 3.0, U2 1.9, rest 1.6) vs jig | - | none touch |
