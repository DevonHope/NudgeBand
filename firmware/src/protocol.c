#include "protocol.h"

void nb_alarm_cfg_default(struct nb_alarm_cfg *cfg)
{
	cfg->version = NB_ALARM_VERSION;
	cfg->flags = NB_ALARM_FLAG_SMARTWAKE; /* not enabled until the app sets a time */
	cfg->days = 0;
	cfg->hour = 7;
	cfg->minute = 0;
	cfg->window_min = 30;
	cfg->intensity = 150;
	cfg->pattern = 0;
	cfg->ramp_s = 20;
	cfg->buzz_s = 30;
	cfg->repeat_min = 2;
	cfg->max_repeats = 5;
}

bool nb_alarm_cfg_valid(const struct nb_alarm_cfg *cfg)
{
	return cfg->version == NB_ALARM_VERSION &&
	       (cfg->flags & ~(NB_ALARM_FLAG_ENABLED | NB_ALARM_FLAG_SMARTWAKE)) == 0 &&
	       cfg->days < 0x80 && cfg->hour < 24 && cfg->minute < 60 && cfg->window_min <= 60 &&
	       cfg->pattern <= 2 && cfg->ramp_s <= 60 && cfg->buzz_s >= 5 && cfg->buzz_s <= 120 &&
	       cfg->max_repeats <= 10;
}

void nb_night_cfg_default(struct nb_night_cfg *cfg)
{
	cfg->version = NB_NIGHT_VERSION;
	cfg->flags = 0; /* automatic: the NB_NIGHT_AUTO_H hours before the alarm */
	cfg->hour = 22;
	cfg->minute = 0;
	cfg->undock_delay_min = 15;
	cfg->move_stop_s = 0; /* off until the user turns it on */
	cfg->reserved[0] = cfg->reserved[1] = 0;
}

bool nb_night_cfg_valid(const struct nb_night_cfg *cfg)
{
	return cfg->version == NB_NIGHT_VERSION &&
	       (cfg->flags & ~(NB_NIGHT_FLAG_AT_TIME | NB_NIGHT_FLAG_UNDOCKED)) == 0 &&
	       cfg->hour < 24 && cfg->minute < 60 && cfg->undock_delay_min <= NB_NIGHT_MAX_DELAY_MIN &&
	       (cfg->move_stop_s == 0 ||
		(cfg->move_stop_s >= NB_MOVE_STOP_MIN_S && cfg->move_stop_s <= NB_MOVE_STOP_MAX_S)) &&
	       cfg->reserved[0] == 0 && cfg->reserved[1] == 0;
}

void nb_oneoff_cfg_default(struct nb_oneoff_cfg *cfg)
{
	cfg->version = NB_ONEOFF_VERSION;
	cfg->flags = 0;
	cfg->year = NB_ONEOFF_MIN_YEAR;
	cfg->month = 1;
	cfg->day = 1;
	cfg->hour = 0;
	cfg->minute = 0;
}

static uint8_t days_in_month(uint16_t year, uint8_t month)
{
	static const uint8_t len[12] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
	bool leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;

	return (month == 2 && leap) ? 29 : len[month - 1];
}

bool nb_oneoff_cfg_valid(const struct nb_oneoff_cfg *cfg)
{
	if (cfg->version != NB_ONEOFF_VERSION) {
		return false;
	}
	if (cfg->flags == 0) {
		return true; /* cancel: the date fields don't matter */
	}
	return (cfg->flags & ~(NB_ONEOFF_FLAG_SET | NB_ONEOFF_FLAG_SMART)) == 0 &&
	       (cfg->flags & NB_ONEOFF_FLAG_SET) && cfg->year >= NB_ONEOFF_MIN_YEAR &&
	       cfg->year <= NB_ONEOFF_MAX_YEAR && cfg->month >= 1 && cfg->month <= 12 &&
	       cfg->day >= 1 && cfg->day <= days_in_month(cfg->year, cfg->month) && cfg->hour < 24 &&
	       cfg->minute < 60;
}

bool nb_time_valid(const struct nb_time *t)
{
	return t->utc >= NB_TIME_MIN_UTC && t->tz_offset_min >= -12 * 60 &&
	       t->tz_offset_min <= 14 * 60 && t->reserved == 0;
}

bool nb_name_valid(const uint8_t *buf, size_t len)
{
	if (len == 0 || len > NB_NAME_MAX) {
		return false;
	}
	for (size_t i = 0; i < len;) {
		uint8_t c = buf[i];
		size_t n;

		if (c < 0x20 || c == 0x7F) {
			return false; /* control character */
		}
		if (c < 0x80) {
			n = 1;
		} else if ((c & 0xE0) == 0xC0 && c >= 0xC2) {
			n = 2;
		} else if ((c & 0xF0) == 0xE0) {
			n = 3;
		} else if ((c & 0xF8) == 0xF0 && c <= 0xF4) {
			n = 4;
		} else {
			return false;
		}
		if (i + n > len) {
			return false;
		}
		for (size_t k = 1; k < n; k++) {
			if ((buf[i + k] & 0xC0) != 0x80) {
				return false;
			}
		}
		if (n == 2 && buf[i + 1] < 0x80) {
			return false;
		}
		/* C1 control characters U+0080-U+009F */
		if (n == 2 && c == 0xC2 && buf[i + 1] < 0xA0) {
			return false;
		}
		i += n;
	}
	return true;
}
