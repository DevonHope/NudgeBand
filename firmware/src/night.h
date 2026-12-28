/*
 * When does tonight's tracking start? (pure C, no Zephyr; unit-tested on the host)
 *
 * The band measures movement all the time, but only the night counts for smart wake: its median
 * sets the light-sleep threshold, and it is what the sleep log keeps. The night starts at the
 * first of the triggers the user turned on in the app (docs/ble-protocol.md, Night settings):
 * - a set local time before the alarm (e.g. 22:30),
 * - some minutes after the band was taken off the dock.
 * With neither on, it starts NB_NIGHT_AUTO_H hours before the alarm.
 *
 * Whatever the triggers say, it never starts more than NIGHT_MAX_S before the alarm (the size of
 * the log), and never later than the start of the wake window, so smart wake always has a night.
 */
#ifndef NUDGEBAND_NIGHT_H
#define NUDGEBAND_NIGHT_H

#include <stdint.h>

#include "protocol.h"

#define NIGHT_MAX_S (12u * 3600u)

enum night_reason {
	NIGHT_AT_TIME = 1,  /* the set start time */
	NIGHT_UNDOCKED = 2, /* taken off the dock (+ delay) */
	NIGHT_AUTO = 3,     /* automatic, or the latest possible start */
};

/*
 * Start time (UTC) of the night that ends with the alarm at alarm_utc.
 * undocked_since_utc: when the band left the dock, 0 if it is on the dock (or the time is unknown).
 * window_s: smart-wake window length (0 for an exact alarm).
 * reason (may be NULL) says which trigger won.
 */
uint32_t night_start_utc(const struct nb_night_cfg *cfg, uint32_t alarm_utc, int16_t tz_offset_min,
			 uint32_t window_s, uint32_t undocked_since_utc, enum night_reason *reason);

/*
 * Never start a new night within NIGHT_GAP_S after the last one was saved (2026-12-11: a night
 * started right after the morning save). It still starts by the wake window (smart wake needs a
 * night), so an alarm set for later today gets a short night.
 * last_end_utc: when the last night was saved, 0 = unknown.
 */
#define NIGHT_GAP_S (2u * 3600u)

uint32_t night_hold_after_save(uint32_t start, uint32_t last_end_utc, uint32_t alarm_utc,
			       uint32_t window_s);

#endif
