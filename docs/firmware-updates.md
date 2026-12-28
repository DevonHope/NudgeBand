# Band firmware updates over Bluetooth

From firmware 0.13 the band can be updated from the phone app (Band tab > Band firmware). The
band runs [MCUboot](https://docs.mcuboot.com/) as a bootloader and
[MCUmgr](https://docs.zephyrproject.org/latest/services/device_mgmt/mcumgr.html) over Bluetooth;
the app uses Nordic's
[nRF Connect Device Manager](https://github.com/NordicSemiconductor/Android-nRF-Connect-Device-Manager)
library (Apache 2.0). No hardware change: band rev C works as it is. The dock stays the recovery
path.

## How an update runs

1. The app finds newer firmware in the project's GitHub releases (`nudgeband-band-update-fw*.bin`)
   and checks the download against GitHub's SHA-256. A signed `.bin` can also be picked from a file.
2. The app checks the update rules below, then sends the image into the band's second slot
   (about a minute at the larger Bluetooth packets of fw 0.13).
3. The app marks it for a **trial** start and asks the band to restart. MCUboot checks the
   signature (only images signed with the project key boot), swaps the two slots and starts it.
4. The app reconnects (which also sets the clock), checks the band reports the new version, its
   clock and its alarm, and only then **confirms** the new firmware.
5. If the new firmware crashes, can't reconnect, or comes back without its clock or alarm, it is
   never confirmed and the next restart puts the old firmware back (MCUboot "swap with revert").
   A crash restarts the band (fw 0.13), so a broken trial image rolls itself back.

## Rules that protect the alarm

The band enforces these itself (`firmware/src/dfu_guard.c`, host-tested); the app checks the same
rules first so it can explain them (`android/protocol/.../update/BandFirmware.kt`).

| Refused when | Why |
|---|---|
| alarm ringing, in its window, tracking the night, or done for today | a restart there loses tonight's log, or the "already woke" memory (it could ring twice) |
| the alarm window starts within 2 hours | an update and restart must be over well before |
| battery under 30 %, or not measured yet, off the dock | a flat battery mid-update means no alarm; on the dock it charges |
| the image is older than the running one, off the dock | going back needs the band in hand |

The check runs on the first chunk, on every later chunk (an upload stops if the alarm needs the
band meanwhile), and again before the restart. The clock is saved over the restart (settings key
`nbdfu/clk` plus the GRTC counter), so the alarm still rings even if the phone doesn't reconnect.

The band answers a refusal with SMP rc `256 + reason` (1 alarm busy, 2 near alarm, 3 low battery,
4 downgrade).

## Security

- Only images signed with the project's ECDSA P-256 key boot. This is the real protection.
- MCUmgr is reachable only over an encrypted link (a paired phone), and only the image group
  (upload, list, test, confirm) and the OS group (reset). No file system, shell or settings access.
- The band uses Just Works pairing and lets a new phone replace the old bond (fw 0.8), so anyone
  nearby who pairs could send an image. They still can't make it boot without the key; at most
  they could send an older official image, which the band refuses unless it is on the dock.
  A pairing window (pair only while docked) would close this further; not done yet.
- The build refuses MCUboot's example keys (their private half is public). CI builds for pull
  requests use a throwaway key made in the run, so a pull request can never produce an image a
  user's band accepts. Only release tags and manual runs of the Firmware workflow use the project
  key.

## Setting up the signing key (once, on the Mac)

The private key must never be committed (`.gitignore` blocks `*.pem`) or shared.

```sh
python3 -m pip install --user imgtool
mkdir -p ~/NudgeBand-keys && chmod 700 ~/NudgeBand-keys
imgtool keygen -k ~/NudgeBand-keys/nudgeband-fw-signing.pem -t ecdsa-p256
gh secret set MCUBOOT_SIGNING_KEY --repo DevonHope/NudgeBand < ~/NudgeBand-keys/nudgeband-fw-signing.pem
```

Then keep a second copy somewhere offline (password manager or a USB stick). If the key is lost,
bands can't take Bluetooth updates any more until each is reflashed through the dock with a
bootloader built for a new key. If it leaks, make a new key and reflash every band through the dock.

After this, release tags fail if the secret is missing (on purpose, so a release never carries
firmware that bands refuse). To build a signed test image from a branch: GitHub > Actions >
Firmware > Run workflow, pick the branch; the `nudgeband-firmware` artifact has
`nudgeband-app.signed.bin` (for the app's "Update from a file") and `nudgeband-merged.hex` (for
the dock). `SIGNING.txt` in the artifact says which key signed it.

## Moving a band to the bootloader (once, through the dock)

Firmware 0.12 and older have no bootloader, so the first 0.13 goes on through the dock. It must be
a build made with the project key (a release, or a manual workflow run), because the bootloader
written now decides which key the band accepts from then on.

Flash layout (nRF54L10, from `nordic/nrf54l10_partition.dtsi`, unchanged by this move):

| Area | Before (no bootloader) | From 0.13 |
|---|---|---|
| `0x00000` 64 KiB | start of the app | MCUboot |
| `0x10000` 456 KiB | rest of the app | slot 0: running app |
| `0x82000` 456 KiB | empty | slot 1: incoming update |
| `0xF4000` 36 KiB | **settings** | **settings** (same place) |

Settings hold the pairing, alarm, night settings, band name, the 7 saved nights and the "new night
to sync" flag, so all of them **survive** a normal flash. Only the clock (kept in RAM) is lost; the
app sets it when it reconnects.

Steps (the "Test band connection on the MacBook" thread does these with you):

1. During the day (not tracking, not near the alarm), open the app and Sync so the phone has every
   night. Note the alarm in the app (the app keeps its own copy too).
2. Back up the settings area: `probe-rs read --chip nRF54L10 b32 0xF4000 9216 > ~/NudgeBand-keys/band-settings-backup.txt`
   (personal data: keep it out of the repo).
3. Flash bootloader + app, **without** erasing the chip:
   `probe-rs download --chip nRF54L10 --binary-format hex nudgeband-firmware-<tag>-full.hex`, then
   `probe-rs reset --chip nRF54L10`.
4. Open the app: it reconnects and sets the clock. Check the Band tab shows firmware 0.13 and the
   alarm is right.

If the settings were lost anyway (for example the chip had to be erased to clear a lock): the app
puts its alarm and night settings back by itself when the band only has defaults; rename the band
in the app; if it won't reconnect, forget NudgeBand in Android's Bluetooth settings and connect
again; the nights are already on the phone from step 1.

## Merging with other firmware work

- `FW_MINOR` in `band.h`, `firmware/VERSION` and `CONFIG_BT_DIS_FW_REV_STR` must match (the
  build checks the first two). Bump all three for every firmware release; the app compares
  major.minor to offer updates.
- Fw 0.12 (PR 45) keeps the clock through resets in `__noinit` RAM. MCUboot runs between the
  restart and the app and may reuse that RAM, so after an update restart that copy may be gone;
  `nbdfu/clk` covers this case.

## Not done yet

- A watchdog: a trial image that hangs without crashing keeps running until something restarts the
  band (taking it on and off the dock doesn't). The dock can always reflash.
- Pairing window (pair only on the dock), see Security.
- nRF Connect SDK builds: only the upstream Zephyr build (`firmware/west.yml`, what CI uses) is set
  up for the bootloader.
