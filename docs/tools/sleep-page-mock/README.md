# Sleep page mock

HTML mock of the app's Sleep page, used to draw `docs/images/sleep-page-preview.png` from made-up nights.

    python3 make_fake_nights.py        # writes fake.json (needs the prototype analyser, see the script's path)
    python3 cycle.py fake.json         # cycle length the profile would show
    node shot.js fake.json 7 out.png 2 <cycle minutes>

Use made-up nights only: real nights are personal data and stay out of this repo.
