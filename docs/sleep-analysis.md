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

The rules were tuned on 9 real nights from one wearer and checked on 6 more (the band-not-on-yet rule was loosened after that check), with no sleep-lab reference. Typical values
on those nights: worn and still 450-550 mg per epoch, off the wrist 250-360, a turn-over
5,000-65,000. More wearers and a "how did you sleep?" answer would make the tuning better.

## Stages (per 30 s epoch)

| Stage | Rule |
| --- | --- |
| No data | `0xFFFF` from the band (on the dock, or a buzz) |
| Off wrist | the 10 min median is under 60 % of the night median (only if that median is 300+), or the night begins with a stretch under 90 % of the baseline before the first sustained movement, within the first 3 h (night start fired at a set time, band not on yet) |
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

## Sleep page (app)

![Sleep page with made-up nights](images/sleep-page-preview.png)

*Made-up nights, drawn by the HTML mock in `docs/tools/sleep-page-mock/`.*

From top to bottom (`android/app/.../ui/SleepScreen.kt`, chart maths in `SleepView.kt`):

- **Last 2 weeks**: one bar per evening, from falling asleep to the final wake, on a 9 PM to 11 AM
  clock axis. Dashed lines are the profile's usual times. Faded bar = incomplete night. Tap a bar
  to open that night.
- **Night header** with ‹ › to step through nights (replaces the list of nights).
- **Headline**: time asleep, compared with the usual (within 10 min = "about your usual"), the
  sleep period, and how the night ended (smart wake and minutes into the window, end of window,
  stopped, exact alarm, or no wake-up recorded).
- **Through the night**: one row each for Awake, Restless and Settled, so the stage reads from its
  row as well as its colour; off-wrist stretches greyed; a log-scale movement strip with epochs that
  count as a move picked out; the wake window shaded and the wake-up as a line.
- A split bar of settled / restless / awake minutes, then six tiles: fell asleep, efficiency,
  awake in the night, longest settled stretch, restless spells, turning over (with the usual value
  where it helps).
- **Your usual**: the profile medians, with the bedtime and wake spread.
- One line saying it is movement only, not deep, light or REM sleep.
