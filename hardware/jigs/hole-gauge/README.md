# Pin hole gauge

A 60 x 18.5 x 1.2 mm test plate for finding the hole sizes your printer needs for the Mill-Max 0906 pins before
printing a full jig. Print it with the **same printer, filament and layer height** as the jigs (PETG, 0.08 mm), flat,
engraved numbers up. Only about 1.3 g of filament.

- Number above each column = hole Ø x 10 (`11` = 1.1 mm ... `24` = 2.4 mm), as modelled.
- **Row A:** single holes. **Row B:** pairs at the real 2.2 mm pin pitch, to check that the web between them prints.
- Pin parts: plunger Ø1.07, body Ø1.50, knurl Ø1.63, flange Ø1.83.

Push a pin in from the top in each column. Note the smallest number where:
1. the **plunger** drops in loose,
2. the **body and knurl** drop in loose,
3. the **flange** drops in loose (for the seat).

Then set `PIN_FIT` in `../pin_jigs.py` (plunger, body, seat) and re-run it. Rebuild with `python3 make_hole_gauge.py`.
