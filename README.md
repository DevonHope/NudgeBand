# NudgeBand

**A small, open-source wristband that wakes you up gently.**

Set a wake-up time in the app. NudgeBand tracks how you move while you sleep, and in the 30 minutes
before your alarm it waits for a moment of light sleep, then wakes you with a soft vibration on your
wrist. There's no sound, so nobody else gets woken up. If you never reach light sleep, it still wakes
you at the time you set.

Everything is open: the circuit boards, the 3D-printed case, the charging dock, the strap, the band
firmware and the Android app. You can build one yourself.

<p align="center">
  <img src="docs/images/nudgeband-band-rev-i.png" width="30%" alt="Band case rev I (render)">
  <img src="docs/images/nudgeband-band-on-dock-rev-g.png" width="31%" alt="Band on dock rev G (render)">
  <img src="docs/images/nudgeband-dock-rev-g.png" width="32%" alt="Empty dock rev G with its four spring pins (render)">
</p>
<p align="center"><sub>Renders of the current design: band case rev I, the band on dock rev G, and the empty dock with its spring pins.</sub></p>

> **Status (11 December 2026): working prototype, worn overnight.** The band runs its own firmware,
> pairs with the Android app, logs whole nights and wakes the wearer with a smart alarm. Firmware 0.10,
> with automatic night download and a sleep profile in the app, is now on `main`. Next up is a real
> night's wear test of the new wake rule.
> [Full status below](#current-status).

---

## Contents

- [How it works](#how-it-works)
- [What's inside](#whats-inside)
- [Current status](#current-status)
- [What's been tested on real hardware](#whats-been-tested-on-real-hardware)
- [Known issues](#known-issues)
- [Get the app and firmware](#get-the-app-and-firmware)
- [Build one](#build-one)
- [Repository layout](#repository-layout)
- [License](#license)

## How it works

1. **Wear it to bed.** A low-power motion sensor measures how much you move every 30 seconds.
2. **It follows your night.** Long still stretches usually mean deeper sleep, and short bursts of
   movement usually mean light sleep.
3. **It picks the moment.** In the 30-minute window before your alarm, it waits for a few minutes of
   steady light-sleep movement, because waking from light sleep feels easier.
4. **It nudges you awake.** The motor ramps up gently instead of buzzing all at once. Stop it from the
   phone, and it confirms with two short buzzes. If you don't stop it, it repeats a few times.
5. **Your phone collects the night.** About an hour after the alarm, the band saves the night and the
   app downloads it in the background, so you can see how you slept.
6. **Put it on the dock.** The dock charges the band and also loads new firmware onto it.

The band has no screen and no USB port. It's sealed except for four small gold contacts on the
underside, which touch spring pins in the dock.

## What's inside

| Part | What it does |
| --- | --- |
| Nordic nRF54L10 | Main chip, with Bluetooth Low Energy built in |
| LIS2DW12 motion sensor | Tracks movement through the night |
| DRV2605L + 8 mm coin motor | Gentle, ramped vibration |
| TI BQ25125 | Charges the battery |
| 60 mAh LiPo cell | Battery life still being measured |
| RGB LED | Shows status through a thin window in the case, with no hole |

| | |
| --- | --- |
| **Band board** | 33 x 15 mm, 4 layers, fully assembled by JLCPCB |
| **Band case** | About 45 x 19 x 10 mm, printed in PETG. The cover hooks in at one end and is held by one screw at the other |
| **Dock** | USB-C, magnets to hold the band in place, and a built-in programmer (RP2040 running Raspberry Pi's [debugprobe](https://github.com/raspberrypi/debugprobe)) |
| **Strap** | 16 mm wide. Print one in TPU (no sewing), or sew one from the free patterns |
| **App** | Android, no Google services needed, talks to the band over Bluetooth |

## Current status

*Last updated: 11 December 2026*

| Area | Status | Notes |
| --- | --- | --- |
| Band board (rev C) | ✅ Working | Built and running. The chip, motion sensor, motor driver, charger and LED all respond |
| Dock board (rev C) | ✅ Working | Passes all 6 checks of the [LED self-test](firmware/dock-selftest/README.md) and runs debugprobe. Flashes the band and shows its logs |
| Band firmware | 🧪 Beta, worn nightly | **v0.10** on `main` and on the test band: night start setting, 7 nights saved on the band, automatic night download, stricter wake rule, motor self-check, smoother battery %. Latest release is still v0.9 |
| Android app | 🧪 Beta | **v0.9.0-beta.1** released and in daily use, and it updates itself from this repo's releases. `main` adds background night sync and a "Your sleep" profile |
| Smart wake | 🧪 Tuning | Wakes in the window on real nights. The first real night showed the rule was too eager, so v0.10 needs about 3 minutes of steady movement. Not yet tried on a full night |
| Sleep history | 🧪 In test | Nights are saved on the band and downloaded to the phone after the alarm. The profile builds up from past nights (design in [`docs/sleep-profile.md`](docs/sleep-profile.md)) |
| Charging on the dock | ⚠️ Works, needs a press | Charges when the band is pressed onto the dock. Case rev I and dock rev G add a second magnet pair to fix this, not yet printed |
| Band case | ✅ Rev I designed | 0.5 mm taller for room over the cell, separate latch bar, M2.5 screw, wider pin windows, extra magnets. In [`hardware/band/rev-i/case/`](hardware/band/rev-i/case/) |
| Dock housing | ✅ Rev G designed | Screwed lid and a second magnet pair. In [`hardware/dock/rev-g/case/`](hardware/dock/rev-g/case/). A slanted watch-stand dock is also being designed |
| Soldering jigs | ✅ Ready | Printed jigs that hold the spring pins straight while you solder them, for the band and the dock, plus a hole gauge. In [`hardware/jigs/`](hardware/jigs/) |
| Straps | ✅ Usable | The TPU rev D strap with taller grip teeth works best so far. A sewn stretch wrap with a pocket for the band ([`sewn-wrap-rev-a`](hardware/strap/sewn-wrap-rev-a/)) is not yet tried |
| Assembly guide | ✅ Ready | [Colour guide, rev H](docs/assembly/nudgeband-assembly-guide-rev-h.pdf) |
| Print plate | ✅ Ready | One Bambu X1C plate with every printed part (band case rev I, dock rev G, both jigs) in [`hardware/print-plates/x1c-rev-i/`](hardware/print-plates/x1c-rev-i/) |
| Security | ✅ On every PR | Checks for leaked secrets, personal details, unsafe workflows, vulnerable dependencies, and CodeQL. See [`SECURITY.md`](SECURITY.md) |

## What's been tested on real hardware

All tests are on one hand-built band and dock, worn overnight by the maintainer.

**Passed**

- Flashing the band through the dock and reading its live logs
- Pairing with the phone, and reconnecting by itself after the app or band restarts
- Pairing, the alarm, the night settings and the band's name all survive a restart and a firmware update
- The alarm fires on time, and the in-app **Stop alarm** popup ends it (from any tab, with the band on the wrist or on the dock)
- Stopping the alarm inside the smart-wake window, with a two-buzz confirmation
- Motor self-check: the band uses its own motion sensor to tell whether the buzz was felt
- Battery percentage while charging, in smooth steps instead of big jumps
- Whole real nights logged on the band and downloaded to the phone

**Pending: next night's wear test (v0.10)**

- Automatic night download in the background, with no app open
- The stricter wake rule on a full real night
- Test buzzes logged as "no data" instead of movement
- The extra per-epoch detail with temperature

**Still to test**

- **Move to stop** (stop the alarm by getting up and moving around)
- Printed band case rev I and dock rev G, and whether the extra magnets fix the dock contact
- Battery life over a full charge

## Known issues

- **Dock contact is marginal.** The band often needs a light press to make good contact on the dock.
  At rest, the power and ground pins don't touch. Case rev I and dock rev G add a second magnet pair
  to fix this. They haven't been printed and tried yet.
- **Move to stop didn't trigger in its first test.** It has been reworked in v0.10 and needs another test.
- **Firmware crash after re-docking.** One test hit a Bluetooth stack overflow when the alarm was
  stopped after the band was put back on the dock. v0.10 moves the flash writes out of the Bluetooth
  thread and raises the stack sizes. A later docked test passed, and it is still being watched.
- **The app's sleep summary is still rough.** The restless share in "Your sleep" can disagree with the
  night view, and time off the wrist can show as awake.
- **Not certified.** The radio and antenna have no FCC, IC or CE approval. Treat NudgeBand as a
  personal project, not a product.

## Get the app and firmware

Prebuilt files are on the [Releases page](../../releases). Each release has:

- `nudgeband-app-<version>.apk`: the Android app. After the first install, it offers newer
  versions itself.
- `nudgeband-firmware-<version>.hex`: the band firmware, flashed through the dock.

Releases are built by GitHub Actions from a tag. See [`docs/releases.md`](docs/releases.md).

## Build one

Follow the [assembly guide](docs/assembly/nudgeband-assembly-guide-rev-h.pdf). In short:

1. **Order the boards.** Fab files for JLCPCB (with assembly) are in `hardware/band/rev-c/pcb/fab/`
   and `hardware/dock/rev-c/pcb/fab/`, plus the small contact-carrier board.
2. **Buy the extras.** Spring pins, magnets, battery and motor are listed in
   [`BUY-LIST.md`](hardware/band/rev-a/contact-carrier/BUY-LIST.md).
3. **Print the case, dock and jigs** in PETG from [`hardware/band/rev-i/case/`](hardware/band/rev-i/case/),
   [`hardware/dock/rev-g/case/`](hardware/dock/rev-g/case/) and [`hardware/jigs/`](hardware/jigs/), or use the
   ready-made [print plate](hardware/print-plates/x1c-rev-i/). Print notes are in each folder's README.
4. **Make a strap.** Print one in TPU from [`hardware/strap/`](hardware/strap/), or sew one from the patterns there.
5. **Solder the spring pins** using the jigs, so they stand straight.
6. **Set up the dock.** Flash the [self-test](firmware/dock-selftest/README.md), check the LEDs, then load debugprobe.
7. **Flash the band** through the dock (see [`firmware/README.md`](firmware/README.md)), then install the app.

Design tools: KiCad for the boards, Python scripts for the case models, Zephyr for the firmware,
Kotlin and Jetpack Compose for the app.

## Repository layout

```
hardware/
├── band/      the wristband: PCB, case and contact carrier for each revision
├── dock/      the charging and programming dock: PCB and housing for each revision
├── strap/     printable TPU straps and sewing patterns
├── jigs/      printed jigs for soldering the spring pins
├── print-plates/  ready-to-print plates with every part
├── reviews/   design reviews of the boards
└── tools/     helper scripts (printability check)
firmware/      band firmware (Zephyr) with host unit tests; dock-selftest/ for the dock
android/       the Android app, plus a simulated band for testing without hardware
docs/          assembly guide, Bluetooth protocol, releases, roadmap and design notes
```

Every revision keeps its own folder, so older designs stay available for reference.
[`hardware/README.md`](hardware/README.md) lists what to order and what to print.
The Bluetooth contract between the band and the app is in [`docs/ble-protocol.md`](docs/ble-protocol.md).

## License

[MIT](LICENSE). Use it, change it and share it.
