# NudgeBand Bluetooth protocol (v1, draft)

This is the contract between the band firmware (`firmware/`) and the Android app (`android/`).
Both sides must change together. Bump `version` fields when a layout changes.

**Status:** draft, written before the first boards arrived. Nothing here has run on real hardware.
The app's simulated band (`android/protocol/.../MockBand.kt`) implements this spec so the app can be
tested now.

## Big picture

- **Smart wake runs on the band.** The band keeps time, logs movement all the time, and decides when
  to vibrate. The phone does not need to be nearby at night.
- **The app is for setup and history:** set the clock, set the alarm and wake window, test the
  vibration, read the battery and status, and download the movement log to show past nights.
- All multi-byte numbers are **little-endian**. Times are **UTC Unix seconds** (`u32`). The band works
  out local time from the UTC offset the app writes.

## Advertising

| Field | Value |
| --- | --- |
| Name (scan response) | `NudgeBand-XXXX` (last 2 bytes of the device address, hex), or the name set through the Name characteristic |
| Advertised service | NudgeBand service UUID (128-bit), in the advertising packet |
| Manufacturer data (fw 0.9+) | company `0xFFFF` (no-company test id), then `0x4E` ("N"), then u8 flags. Bit 0 = time sync wanted: clock unset, not set for 24 h, or (fw 0.12+) 12 h old in the 2 h before the night starts (fw 0.9-0.11: 6 h). Bit 1 (fw 0.10) = a finished night is saved that the phone hasn't read. In the advertising packet (27 of 31 bytes used) |
| Interval | about 1 s when not connected (tune for battery later), faster for 30 s after leaving the dock |
| Connectable | yes |

### Background time sync

The band can't connect to the phone, so it asks: while bit 0 is set, the app's background scan
(Android `BluetoothLeScanner.startScan` with a `PendingIntent`, filtered on the saved band's address
and this flag) wakes the app, which connects without opening, writes Time and disconnects. Any
Time write clears the flag. A Time write that moves the clock by less than 2 minutes in the same
time zone does not re-arm the alarm, so a sync in the night keeps the smart-wake history.

### Background night sync (fw 0.10)

When the band saves a night (1 h after the alarm time) it sets bit 1, and keeps it in flash
(settings key `nb/logrdy`) until a `LOG_READ` has sent everything it was asked for (or `LOG_CLEAR`).
The app's background scan matches bit 0 or bit 1. On bit 1 it connects with no screen open (bonded
bands only, it never pairs), which also sets the clock, reads every saved night, merges them into
the phone's store and rebuilds the sleep profile. The open app does the same on every connect and
when Status leaves state 6 (done) while connected.

## Security

- Pair with **LE Secure Connections, Just Works**, and bond on first connect.
- fw 0.9+: every NudgeBand characteristic needs an **encrypted** (bonded) link for reads, writes
  and subscribing: alarm time, sleep state and motion are personal. Only the advertising and the
  standard Battery and Device Information services are open.
- Every write is checked: wrong length = ATT `0x0D`, bad value = `0x13` (Time: UTC after
  2024-01-01, offset -720 to +840 min, reserved 0; Alarm: see below; Name: valid UTF-8, no
  control characters). Control point commands with the wrong length answer result 2.
- Update rates: Status is notified at once on a dock or charging change, and the battery is
  measured every 30 s (Status notified only when it changes). Only the Motion stream (Test tab)
  sends several notifications a second, and only while subscribed.
- The band keeps one bond. A new phone, or a phone that lost its keys, can pair again without
  clearing it first (fw 0.8: the new pairing replaces the stored bond).
- The app waits for pairing to finish before its first write (one Android prompt), uses
  Android's cached service table (the band sends Service Changed when it changes) and clears it only if the NudgeBand service is missing,
  and if the phone's bond is stale (band erased or reflashed) it removes it and pairs again once.
  It retries a connect that fails with GATT error 133 up to 3 times. It only treats the phone's
  bond as stale when the band drops the link for a key problem (0x05, 0x06, 0x3D), never because
  one operation raced the link's encryption.
- While the app is on screen it reconnects to the saved band by itself (on open, on return, and
  after a drop) until the user taps Disconnect. It joins a link the phone already has to the band
  (the band doesn't advertise while linked), connects straight to a paired band (no scan first),
  and scans first only for a band it hasn't paired with. When the band isn't advertising it keeps
  one scan running and connects on its next advertisement; other failures retry every 3 s
  doubling up to 30 s.

## Services

| Service | UUID | Use |
| --- | --- | --- |
| Battery (standard) | `0x180F` | Battery Level `0x2A19` (read, notify) |
| Device Information (standard) | `0x180A` | Firmware Revision `0x2A26`, Hardware Revision `0x2A27`, Model Number `0x2A24` |
| NudgeBand | `a56e0001-a414-4c37-89d9-4dcc3036748e` | Everything below |
| MCUmgr SMP (later) | `8d53dc1d-1db7-4cd3-868b-8a527460aa84` | Firmware updates over the air |

NudgeBand UUIDs share the base `a56eXXXX-a414-4c37-89d9-4dcc3036748e`:

| Characteristic | Short | Properties | Size |
| --- | --- | --- | --- |
| Time | `0x0002` | read, write | 8 |
| Alarm config | `0x0003` | read, write | 12 |
| Status | `0x0004` | read, notify | 18 |
| Control point | `0x0005` | write, indicate | 1 to 20 |
| Sleep log | `0x0006` | notify | up to MTU - 3 |
| Name | `0x0007` | read, write (encrypted) | 1 to 20 (fw 0.7+) |
| Motion (debug) | `0x0008` | notify | 7, 13 or 19 (fw 0.9+) |
| Night settings | `0x0009` | read, write (encrypted) | 8 (fw 0.10+) |
| One-off alarm | `0x000A` | read, write (encrypted) | 8 (fw 0.11+) |

The app asks for an ATT MTU of 247. Everything must still work at the default MTU of 23.

### Time (`0x0002`)

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u32 | UTC Unix seconds |
| 4 | i16 | UTC offset in minutes (e.g. -300 for EST) |
| 6 | u16 | reserved, 0 |

The app writes this on every connection. The band sets `time_set` in Status once it has a time.

### Alarm config (`0x0003`)

| Offset | Type | Field | Notes |
| --- | --- | --- | --- |
| 0 | u8 | version | 1 |
| 1 | u8 | flags | bit 0 enabled, bit 1 smart wake (0 = buzz exactly at the alarm time) |
| 2 | u8 | days | bit 0 Monday ... bit 6 Sunday. 0 = one-off, next occurrence only |
| 3 | u8 | hour | local time, 0 to 23 |
| 4 | u8 | minute | 0 to 59 |
| 5 | u8 | window minutes | 0 to 60, default 30. The window ends at the alarm time |
| 6 | u8 | intensity | motor drive, 0 to 255, default 150 |
| 7 | u8 | pattern | 0 soft ramp, 1 slow pulses, 2 heartbeat; default 0 |
| 8 | u8 | ramp seconds | soft start, 0 to 60, default 20 |
| 9 | u8 | buzz seconds | how long one wake attempt lasts, 5 to 120, default 30 |
| 10 | u8 | repeat minutes | pause before buzzing again if not dismissed, 0 = never, default 2 |
| 11 | u8 | max repeats | 0 to 10, default 5 |

The band rejects a write with out-of-range values (ATT error `0x13`, value not allowed).

The band keeps the alarm in flash (fw 0.7+), and the app keeps its own copy. On every connect the
app syncs them: **the band's alarm wins**. When Status bit 5 is clear (the band has only its
default, e.g. after an erase) the app writes its copy. When the user saved a different alarm in the
app that hasn't reached the band yet (saved while disconnected, or the write failed), the app
**asks** which one to keep instead of overwriting the band (app 0.11; before, it sent its copy, and
on 2026-12-11 a stale 07:45 replaced the band's alarm and rang after the wearer was up).

**No second alarm the same day (fw 0.11+).** Once an alarm has woken the wearer (or was dismissed
in its window), the regular alarm doesn't ring again that local day, whatever is written to the
band, and the band keeps that in flash (settings key `nb/done`) so a reset doesn't undo it. To be
woken again later the same day, set a one-off alarm. When the user moves the regular alarm to later
today in the app after a wake, the app asks whether it should also ring today and, if so, sets
that one-off (dated today, so nothing is left for tomorrow). It tells a wake today from state 6 or
from Status next alarm UTC being later than the new time today.

Dismiss: the `DISMISS` command from the app always works. While the alarm is in its window or
ringing (Status state 2, 3 or 4, or by the saved alarm's schedule before the band has connected),
the app shows a "Stop alarm" popup on every tab; it connects if needed and repeats `DISMISS` until
Status leaves those states (up to 3 minutes). Dismissing in the window skips that morning's alarm;
the band then waits in state 6 and re-arms 1 h after the alarm time (fw 0.10+).
Any dismiss of a ringing alarm or open window ends with two short buzzes (about 0.5 s) so the
wearer feels that it is off (fw 0.10+). Dismissing on the band itself is TBD
(tap in the pauses between buzzes, or sustained movement): double-tap detection needs a 400 Hz+
sample rate, the band samples at 12.5 Hz, and the motor's shaking looks like taps.

### One-off alarm (`0x000A`, fw 0.11+)

One alarm on a set local date, e.g. 05:15 for an early train. It **replaces the regular alarm on
that date**: the regular alarm doesn't ring that day, before or after it, and the regular schedule
carries on the next day. It rings even if the regular alarm is off. Window length, vibration, ramp,
buzz and repeats come from the regular Alarm config.

| Offset | Type | Field | Notes |
| --- | --- | --- | --- |
| 0 | u8 | version | 1 |
| 1 | u8 | flags | bit 0 set, bit 1 smart wake (0 = exact time), bit 2 done (set by the band only) |
| 2 | u16 | year | local date, 2024 to 2099 |
| 4 | u8 | month | 1 to 12 |
| 5 | u8 | day | 1 to 31, valid for the month |
| 6 | u8 | hour | local time, 0 to 23 |
| 7 | u8 | minute | 0 to 59 |

- Write flags 0 to cancel (the date fields are then ignored). A write with bit 2, unknown bits,
  or a bad date is refused (ATT `0x13`). Every write clears "done": it is a new alarm.
- The band sets **done** when the one-off wakes the wearer or is dismissed in its window. It keeps
  the one-off (with done) until its date is over, so the regular alarm stays skipped that day, then
  forgets it. Kept in flash (settings key `nb/oneoff`).
- A one-off whose time has already passed (band was off) never rings, but still skips that day's
  regular alarm.
- Status "next alarm UTC" shows whichever comes first. The night before a one-off is tracked like
  any other night (Night settings apply, counted back from the one-off time).
- One-off set while the band is done for today (state 6) and for later the same day: the band
  saves the morning's night at once and arms it, instead of waiting for the 1 h reset.
- On connect the band's one-off wins, except one the user set or cancelled in the app since the
  last sync: a cancel is sent, and a new one-off is sent only while its time is still ahead.

### Night settings (`0x0009`, fw 0.10+)

When the band starts tracking the night. The band measures movement all the time, but only the
night goes into the sleep log and into smart wake's threshold (the median of the night so far).

| Offset | Type | Field | Notes |
| --- | --- | --- | --- |
| 0 | u8 | version | 1 |
| 1 | u8 | flags | bit 0 start at a set time, bit 1 start when taken off the dock |
| 2 | u8 | hour | local time, 0 to 23 (bit 0) |
| 3 | u8 | minute | 0 to 59 |
| 4 | u8 | undock delay minutes | 0 to 120 (bit 1): start this long after leaving the dock |
| 5 | u8 | move to stop seconds | 0 = off (default), else 30 to 180: while the alarm rings, moving this long without a break stops it like a dismiss (event 4, argument 1). Only batches with the motor off count; two still batches (about 4 s) restart the count |
| 6 | 2 x u8 | reserved | 0 |

- With both flags set, the night starts at **whichever comes first**.
- With neither set (the default), the night is the **9 hours before the alarm**.
- Always: never more than 12 h before the alarm, and never later than the start of the wake
  window (so smart wake has a night even if the band stays on the dock).
- The set time is the last one before the alarm: 22:30 for a 07:45 alarm is the evening before,
  00:30 is after midnight.
- Epochs while the band is on the dock, or while the motor ran (test buzz or alarm), are logged as
  `0xFFFF` (no data) and left out of smart wake. The motor shakes the sensor like a moving arm.
- After a night is saved, the next one never starts within **2 hours** (fw 0.11+; 2026-12-11 a
  night started right after the morning save), unless the wake window opens sooner.
- The night ends **1 hour after the alarm time**: then the band saves it and arms the next alarm.
  Dismissing (while buzzing, or early inside the wake window, which skips that alarm) only stops
  the alarm: Status goes to state 6 "alarm done" and the log keeps running until that reset.

Kept in flash like the alarm; Status bit 6 says the app set it. On connect the app syncs it with
the same rule as the alarm (the band wins, unless the user changed it in the app since the last
sync or the band has only its default).

### Status (`0x0004`)

| Offset | Type | Field | Notes |
| --- | --- | --- | --- |
| 0 | u8 | version | 1 |
| 1 | u8 | state | 0 idle, 1 tracking, 2 in wake window, 3 waking (buzzing), 4 waiting to repeat, 5 waiting for the night to start (fw 0.10+), 6 alarm done for today (fw 0.10+) |
| 2 | u8 | battery percent | 0 to 100, estimated from the BQ25125 VBMON battery-voltage reading (no fuel gauge); 0xFF = not read yet (the app shows "not measured yet"). Measured every 30 s, on the dock too. One VBMON step is about 84 mV (10-18 % of charge), so the band shows a smoothed estimate: while charging it adds charge put in (30 mA into 60 mAh, tapering near full), and each reading nudges it at most 1 %; it never drops while charging or rises on battery. 100 only when the charger says done |
| 3 | u8 | flags | bit 0 docked, bit 1 charging, bit 2 time set, bit 3 alarm armed, bit 4 log has data, bit 5 alarm saved (set by the app and kept in flash, not the default; fw 0.7+), bit 6 night settings saved (fw 0.10+), bit 7 tonight's tracking has started (fw 0.10+) |
| 4 | u32 | next alarm UTC | 0 if none; the end of the next wake window |
| 8 | u8 | firmware major | |
| 9 | u8 | firmware minor | |
| 10 | u8 | last wake reason | 0 none, 1 light sleep, 2 window ended (deadline), 3 test buzz, 4 exact alarm |
| 11 | u8 | motor check | did the motion sensor feel the last buzz: 0 unknown (no buzz yet, too short, or the wrist moved too much to tell), 1 felt, 2 not felt (motor or driver problem). Older firmware sends 0 |
| 12 | u32 | last wake UTC | 0 if none |
| 16 | u16 | stored log epochs | number of 30 s epochs in flash (all stored nights) |

The band notifies Status when it changes (state, flags, battery change of 5 % or more).

### Control point (`0x0005`)

Write with response. The band answers each command with an **indication**:
`0x80, request opcode, result` and optional data.

| Opcode | Command | Parameters |
| --- | --- | --- |
| `0x01` | TEST_BUZZ | u8 intensity (motor drive 0 to 255, same scale as the alarm), u8 seconds (1 to 10) |
| `0x02` | STOP_BUZZ | none |
| `0x03` | LOG_READ | u32 from UTC (0 = everything stored), then optional u8 flags (fw 0.10+): bit 0 = also send the latest night's tuning detail (TUNE packets) |
| `0x04` | LOG_CLEAR | none |
| `0x05` | DISMISS | none (stops today's alarm) |
| `0x06` | IDENTIFY | none (blink the LED twice) |
| `0x07` | TEST_ALARM | u8 delay seconds (0 to 255). After the delay, runs the full wake-up with the saved alarm settings (ramp, buzz, repeats); last wake reason 3. DISMISS stops it, also during the delay. Busy (3) while already waking. fw 0.9+ |

| Result | Meaning |
| --- | --- |
| 0 | OK |
| 1 | opcode not supported |
| 2 | invalid parameter |
| 3 | busy (e.g. log transfer already running) |
| 4 | not ready (e.g. time not set) |

`LOG_READ` answers OK first, then streams Sleep log notifications, ending with an END packet.
The app must turn on Sleep log notifications first (else 4, not ready); a second `LOG_READ` while
one is running answers 3 (busy). The band sends every stored night that has epochs or events at or
after "from", whole (the app drops what it already has by epoch time), oldest night first.
`LOG_CLEAR` deletes the stored nights; a night in progress carries on, empty from that moment.
Firmware before 0.10 answers 1 (not supported) to both.

The band keeps the last **7 nights** in flash (fw 0.10+), each up to 12 h, written every 2 h, at
the end of the night, and when the app reads the log.

### Name (`0x0007`)

The band's name, UTF-8, 1 to 20 bytes, no control characters (ATT `0x13` otherwise, `0x0D` if
longer). The band keeps it in flash and advertises it as the complete local name in the scan
response, from the next advertising start (after the current connection ends). Default:
`NudgeBand-XXXX` from the last two bytes of the address. The app finds bands by the NudgeBand
service UUID, not by name, so a renamed band still shows up.

### Sleep log (`0x0006`)

Each notification starts with a type byte and a `u16` sequence number (starting at 0 for each transfer).

**DATA (`0x01`)**

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | type = 1 |
| 1 | u16 | sequence |
| 3 | u32 | UTC of the first epoch in this packet |
| 7 | u8 | epoch length in seconds (30) |
| 8 | u8 | count N |
| 9 | N x u16 | activity per epoch |

Each DATA packet holds consecutive epochs of one night; nights are not joined. Activity is the raw movement for that 30 s epoch: the accelerometer is sampled at 12.5 Hz, and for
each sample the band adds `|dx| + |dy| + |dz|` (change from the previous sample, in mg) when it is above
a 20 mg deadband. The sum is in mg and saturates at 65534. `0xFFFF` means no data (band off the wrist,
on the dock, or not running). About 960 epochs (1.9 KB) per 8-hour night.

N fits the MTU: N = (MTU - 3 - 9) / 2, so 5 at the default MTU of 23 and 117 at MTU 247.

**EVENT (`0x02`)**

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | type = 2 |
| 1 | u16 | sequence |
| 3 | u32 | UTC |
| 7 | u8 | event: 1 window started, 2 woke in light sleep, 3 woke at window end, 4 dismissed, 5 docked, 6 undocked, 7 exact alarm, 8 night started (fw 0.10+; argument 1 at the set time, 2 after undocking, 3 automatic), 9 alarm changed (fw 0.11+; argument 1 regular alarm changed, 2 one-off set or changed, 3 one-off cancelled; logged only while a night is being tracked), 10 battery (fw 0.12+; argument battery %, 255 unknown; at night start and every 4 h), 11 restarted (fw 0.12+; the band restarted since the last night; argument 0 power-on or brown-out, 1 reset pin, 2 software, 3 watchdog, 4 CPU lockup, 5 debugger, 6 other) |
| 8 | u8 | argument (event specific, 0 if unused) |

**END (`0x03`)**

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | type = 3 |
| 1 | u16 | sequence |
| 3 | u16 | number of packets sent before this one |

**TUNE_CFG (`0x04`, fw 0.10, only with LOG_READ flags bit 0)**: how the latest night was measured.
Sent after the nights, before END.

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | type = 4 |
| 1 | u16 | sequence |
| 3 | u32 | UTC of the night's first epoch |
| 7 | u16 | accelerometer rate, Hz x 10 (125) |
| 9 | u8 | range, g (2) |
| 10 | u8 | mode (1 = low-power mode 1, 12-bit) |
| 11 | u8 | deadband, mg (20) |
| 12 | u8 | epochs between temperature readings (10 = 5 min) |

**TUNE_DATA (`0x05`)**: per-epoch detail of the latest night (kept in RAM, lost on a reset).

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | type = 5 |
| 1 | u16 | sequence |
| 3 | u32 | UTC of the first epoch in this packet |
| 7 | u8 | count n |
| 8 + 3i | u8 | sample steps above the deadband (0-255) |
| 9 + 3i | u8 | largest step / 16 mg (0-255) |
| 10 + 3i | u8 | sensor temperature, (C - 10) x 4; `0xFF` = not read this epoch |

The app checks that sequence numbers have no gaps and that the END count matches; if not, it asks
again. It keeps each night's tuning detail as a CSV in its files (`tuning/night-<utc>.csv`).

### Motor check and buzz masking

The motor (about 235 Hz) shows up at 12.5 Hz as extra jitter between motion samples. During every
buzz (alarm, repeat, test) the band counts sample-to-sample changes of 200 mg or more (full
drive measured 1180-2189 mg against 12-19 mg at rest; a ramp below ~70 % doesn't show): 3 or
more = felt, unless the wrist was already moving a lot. As a fallback, a mean change of at least
30 mg and 3x the quiet baseline also counts as felt. The result goes in Status
byte 11 and the band log. Samples taken while the motor runs are left out of the movement
measure, so a buzz never counts as the sleeper moving.

### Motion (`0x0008`, debug)

Live accelerometer readings for the app's Test tab. Off unless the app turns on notifications;
the band turns it off when the link drops, and the app turns it off after every connect (a
bonded phone's subscription is otherwise restored). While on, the band reads its FIFO in batches
of 3 samples (about 4 notifications a second at 12.5 Hz) instead of one batch per 2 s, which
costs battery. Sleep tracking keeps running unchanged.

| Offset | Type | Field |
| --- | --- | --- |
| 0 | u8 | count n (1 to 3) |
| 1 + 6i | i16 | x in mg |
| 3 + 6i | i16 | y in mg |
| 5 + 6i | i16 | z in mg |

## Smart-wake rule

This is the firmware's rule (`firmware/src/smartwake.c`). The app mirrors it to draw past nights and
to drive the simulated band, so change both together.

1. Each 30 s epoch, take the activity value (epochs with no data are skipped).
2. **Threshold** = max(300, 3 x the median activity of the night so far). While the night has fewer
   than 20 epochs, the threshold is just 300.
3. **Light sleep** = at least 4 of the last 6 epochs (3 min) are at or above the threshold. For
   waking, those epochs must be inside the wake window. (fw 0.10; was 2 of 3. In the first real night,
   worn and still read about 460, so the threshold was about 1400, and turning over gave a 2-of-3
   burst about every 12 min, which woke within minutes of the window opening. 4 of 6 fired about
   once an hour.)
4. Wake at the first light-sleep epoch in the window; otherwise wake at the alarm time.
5. Smart wake off, or a window of 0, means an exact alarm at the set time.

The app also shows **awake** when the last 3 epochs average 3000 mg or more. That is for the
sleep chart only; the band does not use it.

All numbers are first guesses and will be tuned from real nights.

## Change log

- v1 draft (2026-11-10): first version, agreed between the app and firmware threads: 30 s epochs,
  u16 activity in mg, intensity 0-255 plus pattern id, firmware version and last wake in Status.
  Smart-wake rule replaced with the firmware's median-threshold rule; band-side dismiss is TBD.
- fw 0.9 (2026-12-09): Motion characteristic `0x0008` (debug stream, notify) and control opcode
  `0x07` TEST_ALARM (full wake-up after a delay).
- fw 0.9: advertising manufacturer data with a "time sync wanted" flag; the app syncs the clock in
  the background when it is set. Small Time corrections no longer re-arm the alarm.
- Motor check (after fw 0.9): Status byte 11 (was reserved) reports whether the motion sensor
  felt the last buzz; buzz samples are masked out of the activity measure.
- fw 0.10 (2026-12-09): Night settings characteristic `0x0009` (night start at a set time and/or
  after undocking). Status state 5 "waiting for night", flag bits 6 and 7. `LOG_READ` and
  `LOG_CLEAR` implemented (7 nights in flash), event 8 "night started". Docked epochs are 0xFFFF
  and skipped by smart wake. The night no longer restarts on every alarm or clock write.
- fw 0.11 (2026-12-11): One-off alarm characteristic `0x000A` (a dated alarm that replaces that
  day's regular alarm). After a completed wake the regular alarm doesn't ring again that day (kept
  in flash). Log event 9 "alarm changed". No new night within 2 h of saving one. App asks before
  replacing the band's alarm with one saved while disconnected.
