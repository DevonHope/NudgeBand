#include "night.h"

#define DAY_S 86400u

/* The last hour:minute (local) strictly before the alarm, in UTC. */
static uint32_t time_before(uint32_t alarm_utc, int16_t tz_offset_min, uint8_t hour, uint8_t minute)
{
	int64_t local = (int64_t)alarm_utc + (int64_t)tz_offset_min * 60;
	int64_t day = local - (local % DAY_S);
	int64_t t = day + (int64_t)hour * 3600 + (int64_t)minute * 60;

	if (t >= local) {
		t -= DAY_S;
	}
	return (uint32_t)(t - (int64_t)tz_offset_min * 60);
}

uint32_t night_start_utc(const struct nb_night_cfg *cfg, uint32_t alarm_utc, int16_t tz_offset_min,
			 uint32_t window_s, uint32_t undocked_since_utc, enum night_reason *reason)
{
	uint32_t start = UINT32_MAX;
	enum night_reason why = NIGHT_AUTO;
	uint32_t earliest = alarm_utc > NIGHT_MAX_S ? alarm_utc - NIGHT_MAX_S : 0;
	uint32_t latest = alarm_utc > window_s ? alarm_utc - window_s : 0;

	if (cfg->flags & NB_NIGHT_FLAG_AT_TIME) {
		start = time_before(alarm_utc, tz_offset_min, cfg->hour, cfg->minute);
		why = NIGHT_AT_TIME;
	}
	if ((cfg->flags & NB_NIGHT_FLAG_UNDOCKED) && undocked_since_utc != 0) {
		uint32_t u = undocked_since_utc + (uint32_t)cfg->undock_delay_min * 60u;

		if (u < start) {
			start = u;
			why = NIGHT_UNDOCKED;
		}
	}
	if ((cfg->flags & (NB_NIGHT_FLAG_AT_TIME | NB_NIGHT_FLAG_UNDOCKED)) == 0) {
		start = alarm_utc > NB_NIGHT_AUTO_H * 3600u ? alarm_utc - NB_NIGHT_AUTO_H * 3600u : 0;
		why = NIGHT_AUTO;
	}

	if (start < earliest) {
		start = earliest; /* e.g. undocked since yesterday: only the last 12 h */
	}
	if (start > latest) {
		start = latest; /* still on the dock, or a start time inside the window */
		why = NIGHT_AUTO;
	}
	if (reason) {
		*reason = why;
	}
	return start;
}

uint32_t night_hold_after_save(uint32_t start, uint32_t last_end_utc, uint32_t alarm_utc,
			       uint32_t window_s)
{
	uint32_t latest = alarm_utc > window_s ? alarm_utc - window_s : 0;

	if (last_end_utc && start < last_end_utc + NIGHT_GAP_S) {
		start = last_end_utc + NIGHT_GAP_S;
	}
	return start > latest ? latest : start;
}
