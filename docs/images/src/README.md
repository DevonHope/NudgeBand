# README renders

`render.html` draws the case STLs with three.js and `shot.js` screenshots it with Playwright.
To rebuild: copy the band rev I and dock rev G case STLs into `stl/` next to these files, run
`npm i three@0.160`, serve the folder on port 8765 (`python3 -m http.server 8765`), make an `out/`
folder and run `node shot.js`. The README images are the PNGs cropped to their content.
