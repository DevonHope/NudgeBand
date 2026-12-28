# Night analysis (app)

What the app works out from each night the band logs, and how. Code:
`android/protocol/.../SleepAnalyzer.kt` (one night) and `SleepProfile.kt` (across nights).
The band's own smart-wake rule is separate and unchanged (`firmware/src/smartwake.c`, mirrored by
`SleepScorer.isLight`).

## What it can and can't tell

The band logs one number per 30 s: how much the wrist moved (sum of sample-to-sample changes
above a 20 mg deadband, 12.5 Hz). From movement alone the app can tell:

- when you fell asleep and finally woke, and how long you were awake in between,
- quiet stretches (**Settled**) versus spells of repeated moving (**Restless**),
- how often you turn over, and how regular your nights are.

It can't tell real sleep stages (light, deep, REM): those need brain signals or at least heart
rate. Restless spells often line up with the lighter part of a sleep cycle, but lying still and
awake looks like settled sleep, and the cycle rhythm in wrist movement is weak (see below). All of
it is an estimate, not a medical measurement.

The rules were tuned on 9 real nights from one wearer, with no sleep-lab reference. Typical values
on those nights: worn and still 450-550 mg per epoch, off the wrist 250-360, a turn-over
5,000-65,000. More wearers and a "how did you sleep?" answer would make the tuning better.

## Stages (per 30 s epoch)

| Stage | Rule |
| --- | --- |
| No data | `0xFFFF` from the band (on the dock, or a buzz) |
| Off wrist | the 10 min median is under 60 % of the night median (only if that median is 300+), or the night begins with a stretch under 80 % of the baseline before the first restless spell (night start fired at a set time, band not on yet) |
| Awake | at least half of the worn epochs in the 5 min around it are moving; after 4 min or more awake, the next minute too |
| Restless | asleep, with 4 or more moving epochs in the 10 min around it |
| Settled | asleep otherwise |

- **Baseline** = median of the night's worn epochs. **Moving** = at least max(300, 3 x baseline),
  the same bar as the band's smart wake, so the two agree on what a move is.
- A single turn-over is not "awake": it takes about 2.5 min of moving out of 5.
- With 3 moves per 10 min instead of 4, half of every night came out restless; 4 gives about a
  third, and restless epochs under 5 min apart count as one spell (about 1-2 spells per hour).

## Per night

| Measure | How |
| --- | --- |
| Band on | first worn epoch (night start, or when the band was put on) |
| Fell asleep (onset) | start of the first 20 min block of sleep |
| Settling time | band on to onset (includes time before bed if night start is a set time) |
| Final wake | the band's wake event (woke in light sleep, alarm time, dismiss); without one, the end of the last 20 min block and the night is marked **incomplete** |
| Sleep period | onset to final wake |
| Time asleep | settled + restless minutes in the sleep period |
| Awake in the night | awake minutes in the sleep period; **awakenings** = separate awake runs, **long** = 5 min or more |
| Efficiency | time asleep / worn time in the sleep period |
| Moves per hour | separate moving runs while asleep, per hour of sleep period |
| Longest settled stretch | longest run of Settled (no-data epochs don't break it) |
| Restless spells | count and start times |

## Across nights (profile)

Median of the last 14 nights (one odd night doesn't swing it), from 3 nights on: usual onset and
wake time, how much each varies (standard deviation), sleep period, time asleep, time awake,
awakenings, efficiency, moves per hour, quiet level, restless share. Incomplete nights count for
movement but not for times. **Cycle length** (60-120 min autocorrelation of the restless signal) is
shown only when the rhythm is clear (r >= 0.2); on the tuning nights it was clear on 4 of 7 nights
(80-106 min), so treat it as a rough hint.

The profile file is plain `key=value` lines, version 2 (version 1 files still load).

## Smart wake replay (tuning nights)

Replaying the band's rule over the logged nights gives the band's own wake times to within 30 s,
so replay is a fair way to compare rules. Over 7 mornings with a 30 min window:

| Rule (threshold 3 x night median, floor 300) | Fired in the window | Typical minutes after the window opened |
| --- | --- | --- |
| 4 of the last 6 epochs (fw 0.10, current) | 5 of 7 | 3-17 |
| 3 of 10 | 7 of 7 | 2-7 |
| 2 of 3 / 2 of 10 | 7 of 7 | 1-7 |

In the morning the wearer turns over often, so the looser rules fire almost as soon as the window
opens: the window start becomes the alarm. The current 4 of 6 waits for a run of movement, which
is the closest thing to "surfacing" this signal has. Recommendation: keep 4 of 6. Revisit with a
"how did you feel?" answer after each wake, which is the only way to tell which rule wakes you
feeling better.

## What would help most next

1. **Arm angle per epoch** (1 byte, from samples already read): a band lying on a table keeps
   the exact same angle for an hour, a sleeping wrist doesn't. That would make off-wrist detection
   reliable (today it is a level guess) and is the base of published wrist-sleep methods.
2. **Morning feedback** (groggy / OK / fresh) to tune the smart-wake rule per wearer.
3. More nights, and more wearers.
