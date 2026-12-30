# NudgeBand charger firmware (rev A board)

Runs the inductive charging pad ([`../../hardware/charger/rev-a`](../../hardware/charger/rev-a)) on its RP2040.
**Not tested on hardware yet** (no board has been built). The control logic is host-tested against a simple model
of the pad and band (`tests/`); the RP2040 side is compiled in CI.

## What it does

| State | What happens | LEDs |
| --- | --- | --- |
| Ping | Every 2 s, drive the coil gently for 20 ms and compare current and coil voltage with the empty pad. | off |
| Sweep | Something is on the pad: step 380-420 kHz at low drive and keep the frequency with the most coil current (the tank's resonance with the band on it). | green blinks |
| Ramp | Raise the drive step by step and watch input power. A band's charger takes a fixed current, so power climbs steeply until the band's 5 V regulator has enough, then flattens: hold a small margin above that knee. | green blinks |
| Hold | Charging. Re-run the ramp every 30 s. Power back down near the empty pad's for 10 s means the band is full (or lifted off): back to Ping. A full band isn't re-ramped for 5 minutes. | green on |
| Fault | Drive off. Too hot (pad NTC over 40 °C, resumes below 35 °C after a minute), over 0.25 A, coil over 30 V, or **metal** (power keeps climbing with no knee, past 0.6 W). Retries after 30 s. | red: slow blink = hot, fast blink = other faults |

The band needs no firmware change: its receiver looks like the dock to its charger chip, and the pad never talks to
it. The pad sets its own drive from the knee, which keeps the band's rectified voltage near 6 V.

**Empty-pad baseline:** the first ping after the very first power-up is taken as the empty pad, and kept in the last
flash sector (updated when it drifts, at most every 10 minutes). So **power the pad up empty the first time**. If a
band was on it, it starts charging after it's lifted off once (the empty pad always draws the least, so a lower ping
replaces the baseline). Send `c` over USB serial to forget the baseline.

## Drive

GPIO2/GPIO3 (UCC27524 INA/INB) are PWM slice 1 in phase-correct mode. Leg A is high for d of the period round the
counter's bottom, leg B (inverted output) for d round its top, so the coil sees a three-level wave whose fundamental
scales with sin(πd); d = 0.5 is a full square wave. Frequency is set by the wrap value (125 MHz system clock, steps of
about 0.65 % at 400 kHz). GPIO4 enables the driver.

## USB serial

The pad shows up as "NudgeBand charger" and prints one status line a second (state, frequency, duty, current,
power, coil voltage, pad temperature, baseline). Commands: `b` restarts into the `RPI-RP2` boot drive (opening the
port at 1200 baud does too), `c` forgets the empty-pad baseline, `s` prints the settings.

## Flash it

Hold BOOTSEL (SW1) while plugging in USB-C, copy `nudgeband_charger.uf2` to the `RPI-RP2` drive. The button can't
be reached once the case is closed: flash before fitting the top plate, then use `b` over serial for later updates.

## Build and test

```sh
make -C firmware/charger/tests          # host tests (gcc), no SDK needed
export PICO_SDK_PATH=~/.pico-sdk/sdk/2.2.0
cmake -S firmware/charger -B build/charger -G Ninja && cmake --build build/charger
```

## Bring-up checks (first board)

1. Without a coil: scope GPIO2/GPIO3 and the driver outputs; check the three-level wave and that EN stays low until
   the first ping.
2. With the coil, empty pad: tune C32 so the empty pad's tank sits below 400 kHz and a band brings it up to it.
3. With a band: watch the status line. VRECT on the band's receiver should settle at about 5.5-7 V; adjust
   `knee_frac` / `hold_margin` in `src/control.c` if it doesn't.
4. A coin or a key on the pad must end in the metal fault within about 2 s.
