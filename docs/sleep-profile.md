# Sleep profile (design draft)

The per-night analysis and the measures the app shows are in [sleep-analysis.md](sleep-analysis.md).

Status: step 1 (section 2) is **built in fw 0.10**, with a night-start setting the user asked for
(Alarm tab: start at a set time and/or when taken off the dock). Step 2 is **built** in part: the
app downloads each night by itself (background night sync, `docs/ble-protocol.md`) and rebuilds
the profile after every download (`SleepProfile.kt`: onset, wake, sleep length, bedtime spread,
quiet level, suggested floor, cycle length; "Your sleep" card on the Sleep tab, from 3 nights).
Night replay, the factor search and sections 4-5 (sending it to the band) are still to do.
Buzzes (test or alarm) no longer count as movement in the log (motor-on batches are skipped).

Goal: learn how *this* wearer sleeps from the nights the band has logged, and use that to tune the
smart wake. The band must still decide on its own overnight, with the phone off or out of range, so
the phone does the learning and the band only receives a handful of numbers.

## 1. When tracking starts today (fw 0.8)

- The accelerometer starts at boot and never stops. Every 30 s epoch gets an activity value, day and
  night, on or off the wrist, docked or not (`main()` in `firmware/src/main.c`).
- What counts as "the night" for smart wake is everything since the alarm was last **armed**
  (`rearm_locked()`), which happens when:
  - the phone connects (the app writes the Time characteristic on every connect, `BleBandConnection.setUp()`
    calls `band_set_time()`),
  - the alarm settings are written,
  - the previous alarm finishes (dismissed, or out of repeats).
- `smartwake_arm()` empties the night's log, and the log stops growing after 1440 epochs (12 h).
- The threshold is 3 x the median of that log (never below 300).

So the "night" is not tied to bedtime at all. Two problems follow:

1. If the phone does not connect in the evening, the log starts when yesterday's alarm ended and
   fills up with 12 h of **daytime** movement (or flat zeros while sitting on the dock). The night
   itself is never added, so the threshold comes from the day, not from sleep. A busy day gives a
   high bar (smart wake rarely fires, you get the deadline alarm), a day on the dock gives the
   300 floor.
2. If the phone connects in the middle of the night (auto-reconnect when the app opens), the log
   is wiped and the next 10 minutes run on the 300 floor.

Also: the log lives only in RAM (TODO 3.4) and `LOG_READ` is not implemented (TODO 4.4), so the app
has no real nights yet to learn from.

## 2. Fixes needed first (firmware) — done in fw 0.10

Built as: Night settings characteristic `0x0009` (set time and/or undock + delay, else 9 h before
the alarm), docked epochs as no data, 7 nights in flash, `LOG_READ` / `LOG_CLEAR`. The original
plan was:

- **Always-on ring log.** Keep the last 12 h of epochs in a ring buffer that arming never clears.
  Time set and alarm writes stop resetting it.
- **Night = a lookback before the alarm.** The median uses only the epochs from
  `alarm - lookback` onward (default 8 h, set by the profile later), and only once at least
  20 of those exist. Before that, the floor.
- **Skip "no data".** Epochs on the dock (and later off-wrist) are logged as `0xFFFF` and left out
  of the median and of the light-sleep test (TODO 3.1).
- **Store nights in flash and send them** (TODO 3.4 + 4.4): last 7 nights, about 2 KB each, with the
  wake/dock events; `LOG_READ` / `LOG_CLEAR` as already written in `docs/ble-protocol.md`.

## 3. The profile (app side)

The app already keeps every downloaded epoch and event (`SleepStore`). After each download it
rebuilds the profile from the last 14 nights (at least 3 before it is used).

Per night it finds:

| What | How |
| --- | --- |
| In bed / out of bed | undocked and docked events, else first and last long run of activity |
| Sleep onset | first point after which 20 min stay below the night's threshold |
| Final wake | the wake event (light sleep, deadline, or dismiss) |
| Quiet level | median and 90th percentile of epochs between onset and wake |
| Restless bursts | epochs >= threshold, grouped into bursts (2 of 3 rule) |
| Cycle length | spacing of restless bursts after onset (autocorrelation of the smoothed activity, 60-120 min lags); default 90 min |

Across nights (median of nights, so one bad night doesn't swing it):

- **Quiet baseline**: typical sleeping median. Gives the band a starting threshold from minute one
  instead of 300 for the first 10 min.
- **Floor**: set so that about 5 % of quiet-sleep epochs are above it (never below 150, never above
  1000).
- **Factor**: the smallest multiple of the night median that still separates the wearer's restless
  bursts from quiet sleep on most nights (search 2.0x to 5.0x by replaying past nights).
- **Typical onset and cycle length**, with a confidence (how regular the nights are).
- **Predicted light-sleep times** for the coming night: onset + n x cycle, for the cycles that land
  in the wake window.

The app can also replay every stored night with the old and new numbers and show "would have woken
you at 6:58 instead of 7:15", so a change is visible before it reaches the band.

Optional later: a one-tap "how did you feel?" after waking (groggy / OK / fresh). Groggy after a
deadline wake suggests the bar is too high; groggy after an early light-sleep wake suggests too low.

## 4. What the band receives

A new characteristic **Wake tuning** (`0x0009`, read/write, encrypted, kept in flash like the alarm):

| Offset | Type | Field | Default (no profile) |
| --- | --- | --- | --- |
| 0 | u8 | version = 1 | 1 |
| 1 | u8 | flags: bit 0 use profile, bit 1 use predicted light-sleep times | 0 |
| 2 | u16 | floor (mg) | 300 |
| 4 | u8 | factor x10 | 30 |
| 5 | u8 | confirm epochs / span (high / low nibble) | 2 / 3 |
| 6 | u16 | quiet baseline (mg), seeds the median before 20 epochs | 0 = none |
| 8 | u8 | lookback (h) | 8 |
| 9 | u8 | prior strength (0-3) | 0 |
| 10 | u16 | predicted light-sleep offset 1 (min before alarm, 0 = none) | 0 |
| 12 | u16 | predicted light-sleep offset 2 | 0 |

How the band uses it overnight, with no phone:

- Threshold = max(floor, factor x median of the lookback), with the quiet baseline standing in
  until there are 20 real epochs.
- **Prior** (bit 1): within +/- 10 min of a predicted light-sleep time, the rule relaxes to
  1 of 3 epochs above the threshold (prior strength 1-3 shrinks the threshold by 10/20/30 % there).
  It never wakes on the prediction alone; it only makes real movement easier to accept at the time
  this wearer usually surfaces.
- Bad or missing tuning falls back to today's defaults, so a band without the app still works.

Predicted times are stored as minutes before the alarm, so they stay right when the alarm time
changes; the app refreshes them on each connect.

## 5. Order of work

1. **Firmware fixes** (section 2) + flash log + `LOG_READ`. Then wear it for a week with smart wake on
   (TODO 5.1). This lands after the fw 0.9 Debug & Test work, to avoid clashing PRs.
2. **App: profile + "Your sleep" card** on the Sleep tab (onset, cycle, quiet level, what the band
   would do), and night replay. No band change.
3. **Wake tuning characteristic**: firmware + app + protocol module + this spec, host tests with
   real nights as fixtures (TODO 5.2).
4. **Light-sleep prior** and the "how did you feel?" feedback, once a few weeks of data say it helps.

Privacy: nights and the profile stay on the phone and the band. Nothing is uploaded, and real
nights used as test fixtures are trimmed to activity values and relative times only.
