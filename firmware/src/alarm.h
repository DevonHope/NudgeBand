/*
 * When is the next alarm? (pure C, unit-tested on the host)
 *
 * The band keeps UTC and the UTC offset the phone last wrote. Daylight-saving changes are picked up
 * the next time the phone connects (TODO.md, 3.2).
 */
#ifndef NUDGEBAND_ALARM_H
#define NUDGEBAND_ALARM_H

#include <stdbool.h>
#include <stdint.h>

#include "protocol.h"

/*
 * Next alarm time (UTC seconds) strictly after now_utc, or 0 if the alarm is disabled.
 * The smart-wake window ends at this time and starts window_min before it.
 */
uint32_t alarm_next_utc(const struct nb_alarm_cfg *cfg, uint32_t now_utc, int16_t tz_offset_min);

/*
 * Next alarm after now_utc that is not done yet. done_utc is the last alarm already used up (it
 * woke the wearer, or was dismissed in its window); 0 = none. Waking early in the window, or
 * dismissing there, must not re-arm the same morning's alarm (it would buzz again at the deadline).
 */
uint32_t alarm_next_pending_utc(const struct nb_alarm_cfg *cfg, uint32_t now_utc,
				int16_t tz_offset_min, uint32_t done_utc);

/* Local day number (days since 1970-01-01, local time) of a UTC time. */
int64_t alarm_local_day(uint32_t utc, int16_t tz_offset_min);

/* Days since 1970-01-01 of a calendar date (proleptic Gregorian). */
int64_t alarm_days_from_civil(int32_t year, uint32_t month, uint32_t day);

/* UTC of a one-off alarm, or 0 if none is set. Ignores the DONE flag. */
uint32_t alarm_oneoff_utc(const struct nb_oneoff_cfg *o, int16_t tz_offset_min);

/* True if a one-off is set and its local date is over (it can be forgotten). */
bool alarm_oneoff_expired(const struct nb_oneoff_cfg *o, uint32_t now_utc, int16_t tz_offset_min);

struct alarm_plan {
	uint32_t utc; /* 0 = no alarm */
	bool oneoff;  /* it is the one-off alarm (else the regular one) */
};

/*
 * The next alarm to arm (fw 0.11+). Earliest of:
 * - the regular alarm's next time after max(now, done_utc), skipping
 *   - every time on the one-off's local date, while a one-off is set (rung or not): the one-off
 *     replaces that day's regular alarm, and the regular schedule resumes the day after;
 *   - every time on the local date of done_utc: after a completed wake the regular alarm never
 *     rings again the same day (2026-12-11: a stale 07:45 re-rang after a 05:15 wake).
 * - the one-off alarm, if set, not DONE, and after now and done_utc. A one-off set for later
 *   today after a wake still rings: that is the user asking for it explicitly.
 * done_utc: last alarm used up (woke, or dismissed in its window), 0 = none.
 */
struct alarm_plan alarm_plan_next(const struct nb_alarm_cfg *cfg, const struct nb_oneoff_cfg *oneoff,
				  uint32_t now_utc, int16_t tz_offset_min, uint32_t done_utc);

/*
 * After an alarm is done (dismissed, out of repeats, or dismissed early in its window), the band
 * keeps logging and re-arms for the next alarm only this long after the alarm time (user rule
 * 2026-12-09). Until then Status shows "alarm done" and a dismiss changes nothing.
 */
#define ALARM_RESET_AFTER_S 3600u

static inline bool alarm_reset_due(uint32_t done_alarm_utc, uint32_t now_utc)
{
	return now_utc >= done_alarm_utc + ALARM_RESET_AFTER_S;
}

/* Day of week of a local-time day number (days since 1970-01-01), 0 = Monday. */
static inline uint8_t alarm_weekday(uint32_t local_day)
{
	return (uint8_t)((local_day + 3u) % 7u); /* 1970-01-01 was a Thursday */
}

#endif
