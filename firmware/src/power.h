/*
 * Power plan (fw 0.12): what may stay on at any moment, worked out from the band's state.
 * Pure C, host-tested (tests/host/test_power.c). main.c applies the answers.
 *
 * - Motion sensor: on only while it is needed (the night being logged, a little before it starts,
 *   a buzz, the alarm ringing, the debug motion stream). The rest of the day it is powered down,
 *   so the band no longer wakes every 2 s to empty its FIFO.
 * - Advertising: fast (about 1 s) only when the phone is likely to want the band soon (the smart-
 *   wake window until the alarm is reset, just after boot or leaving the dock, a fresh "please sync"
 *   flag); slow (about 3 s) the rest of the time. The app can still connect at any time.
 * - Battery reading: every epoch (30 s) while the app is connected or the band is docked,
 *   otherwise every few minutes.
 */
#ifndef NUDGEBAND_POWER_H
#define NUDGEBAND_POWER_H

#include <stdbool.h>
#include <stdint.h>

/* Start the sensor this long before the night starts, so the first logged epoch is a full one. */
#define POWER_SENSOR_LEAD_S      120u
/* Fast advertising after boot and after leaving the dock (TODO.md 4.1). */
#define POWER_FAST_AFTER_EVENT_S 120u
/* Fast advertising for this long after a "please sync" flag goes up (then slow, flag stays). */
#define POWER_FAST_FLAG_S        600u
/* Battery reading every this many 30 s epochs when nobody is looking (5 min). */
#define POWER_BATTERY_IDLE_EPOCHS 10u

struct power_in {
	uint32_t now_utc;          /* 0 if the clock isn't set */
	uint32_t night_start_utc;  /* when tonight's tracking will start; 0 if no night is coming */
	bool night_open;           /* tonight's tracking is running */
	bool around_alarm;         /* in the window, ringing, or done and waiting for the reset */
	bool ringing;              /* buzzing or waiting to repeat */
	bool buzzing;              /* the motor runs (any buzz: alarm, test, confirm) */
	bool streaming;            /* the app asked for live motion */
	bool connected;            /* a phone is connected */
	bool docked;
	bool clock_unknown;        /* an alarm is on but the clock is unset: the phone must find us */
	uint32_t uptime_s;
	uint32_t since_undock_s;   /* seconds since the band left the dock; UINT32_MAX if never/docked */
	uint32_t since_flag_s;     /* seconds since a sync flag went up; UINT32_MAX if none is up */
};

struct power_plan {
	bool sensor_on;
	bool adv_fast;
	uint8_t battery_every_epochs;
};

void power_plan(const struct power_in *in, struct power_plan *out);

#endif
