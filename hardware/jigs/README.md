# Spring-pin soldering jigs

Two small 3D-printed jigs that hold the Mill-Max 0906 spring (pogo) pins **straight, square to the board and at the
right height** while you solder them. Print in PETG.

| Jig | For | Pins | Size |
| --- | --- | --- | --- |
| `nudgeband-band-carrier-pin-jig.stl` | band contact carrier: the whole 6-up panel as it comes from the fab, or loose carriers (band case rev I) | 24 x 0906-3-15-20-75-14-11-0 (rev H and older used 0906-2: set `A_BAND = 5.00` and rebuild) | 54.9 x 35.8 x 8.0 mm |
| `nudgeband-dock-pin-jig.stl` | dock PCB (rev C board, used by dock rev C, D and E) | 4 x 0906-4-15-20-75-14-11-0 | 46.7 x 33.2 x 9.0 mm |

![band carrier jig](nudgeband-band-carrier-pin-jig-preview.png)
![dock jig](nudgeband-dock-pin-jig-preview.png)

## How they work

The pins stand **upside down** in the jig: plunger down in a blind bore, standing on its tip. The board goes on
**top side down**, so each tail pokes up through its plated hole and you solder from above. The board's weight (or a
finger) presses each pin down 0.09 mm onto its spring until the board sits on the jig, so every spring pushes its
flange flat against its pad: that is what keeps the pins square and flush. The holes are loose on purpose and only
set roughly where each pin stands; the tails in their plated holes do the rest.

- **Height:** each pin stands upside down on its **plunger tip**, on the floor of a blind bore. The floor is set so
  the flange's board face is 0.09 mm above the support plane, and the board laid on top presses every flange flat,
  which squares the pin. Print at 0.08 or 0.16 mm layers so the floors land where modelled.
- **Holes (both jigs, widened twice on 2026-12-08; the first prints were too tight to take the pins):** nothing is a
  close fit any more. Sizes from the hole gauge (the user's best plunger fit was the Ø1.5 hole, so every hole is
  modelled about 0.43 mm over its part): seat Ø2.40 x 0.60 deep (flange Ø1.83); body Ø2.10, one slot per pin pair
  (body Ø1.50, knurl Ø1.63); plunger Ø1.50 each (plunger Ø1.07), blind. Pins should drop in loose.
- **Band jig:** a 1 mm frame round the panel outline (0.35 mm clearance). The pins themselves locate the panel or a
  loose carrier, so the frame is only a guide; loose carriers drop onto any column of 4 seats.
- **Dock jig:** the dock PCB's top side is covered in parts, so it lies over a 2.2 mm cavity, 4.0 mm under the USB-C
  socket (open out the back) and the BOOTSEL switch. It rests on four posts in the part-free spots and on a seat strip
  under the four pins (the pin seats are cut into it). Every part's courtyard from the KiCad file was checked against the
  jig: none touch. A pad under the USB-C shell, 0.1 mm clear, stops the board if you press hard there.

## Use

1. Drop the pins in, plunger first, so each stands on its tip (flange just above the support surface).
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
| Pins dropped 0.1 mm hit the bore floor (plunger tip carries the pin) | yes | yes |
| Dock parts (55 F.CrtYd courtyards, heights: J1 3.25, SW1 3.0, U2 1.9, rest 1.6) vs jig | - | none touch |
