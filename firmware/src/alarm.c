#include "alarm.h"

uint32_t alarm_next_utc(const struct nb_alarm_cfg *cfg, uint32_t now_utc, int16_t tz_offset_min)
{
	int64_t off = (int64_t)tz_offset_min * 60;
	int64_t local_now = (int64_t)now_utc + off;
	int64_t day = local_now / 86400;
	int64_t tod = (int64_t)cfg->hour * 3600 + (int64_t)cfg->minute * 60;

	if (!(cfg->flags & NB_ALARM_FLAG_ENABLED)) {
		return 0;
	}
	for (int64_t d = day; d <= day + 7; d++) {
		int64_t local = d * 86400 + tod;

		if (local <= local_now) {
			continue;
		}
		if (cfg->days != 0 && !(cfg->days & (1u << alarm_weekday((uint32_t)d)))) {
			continue;
		}
		return (uint32_t)(local - off);
	}
	return 0; /* not reached: some day in the next week always matches */
}

uint32_t alarm_next_pending_utc(const struct nb_alarm_cfg *cfg, uint32_t now_utc,
				int16_t tz_offset_min, uint32_t done_utc)
{
	return alarm_next_utc(cfg, now_utc > done_utc ? now_utc : done_utc, tz_offset_min);
}

#define DAY_S 86400

static int64_t floor_div(int64_t a, int64_t b)
{
	return (a >= 0) ? a / b : -((-a + b - 1) / b);
}

int64_t alarm_local_day(uint32_t utc, int16_t tz_offset_min)
{
	return floor_div((int64_t)utc + (int64_t)tz_offset_min * 60, DAY_S);
}

int64_t alarm_days_from_civil(int32_t year, uint32_t month, uint32_t day)
{
	/* H. Hinnant's days_from_civil */
	int64_t y = (int64_t)year - (month <= 2);
	int64_t era = floor_div(y, 400);
	int64_t yoe = y - era * 400;
	int64_t mp = (month + 9) % 12; /* March = 0 */
	int64_t doy = (153 * mp + 2) / 5 + (int64_t)day - 1;
	int64_t doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;

	return era * 146097 + doe - 719468;
}

static int64_t oneoff_day(const struct nb_oneoff_cfg *o)
{
	return alarm_days_from_civil(o->year, o->month, o->day);
}

uint32_t alarm_oneoff_utc(const struct nb_oneoff_cfg *o, int16_t tz_offset_min)
{
	if (!(o->flags & NB_ONEOFF_FLAG_SET)) {
		return 0;
	}
	int64_t local = oneoff_day(o) * DAY_S + (int64_t)o->hour * 3600 + (int64_t)o->minute * 60;
	int64_t utc = local - (int64_t)tz_offset_min * 60;

	return utc > 0 && utc <= (int64_t)UINT32_MAX ? (uint32_t)utc : 0;
}

bool alarm_oneoff_expired(const struct nb_oneoff_cfg *o, uint32_t now_utc, int16_t tz_offset_min)
{
	return (o->flags & NB_ONEOFF_FLAG_SET) && alarm_local_day(now_utc, tz_offset_min) > oneoff_day(o);
}

struct alarm_plan alarm_plan_next(const struct nb_alarm_cfg *cfg, const struct nb_oneoff_cfg *oneoff,
				  uint32_t now_utc, int16_t tz_offset_min, uint32_t done_utc)
{
	struct alarm_plan plan = {0, false};
	int64_t off = (int64_t)tz_offset_min * 60;
	uint32_t from = now_utc > done_utc ? now_utc : done_utc;
	int64_t local_from = (int64_t)from + off;
	int64_t tod = (int64_t)cfg->hour * 3600 + (int64_t)cfg->minute * 60;
	bool have_oneoff = oneoff && (oneoff->flags & NB_ONEOFF_FLAG_SET);
	int64_t skip_oneoff = have_oneoff ? oneoff_day(oneoff) : INT64_MIN;
	int64_t skip_done = done_utc ? alarm_local_day(done_utc, tz_offset_min) : INT64_MIN;

	if (cfg->flags & NB_ALARM_FLAG_ENABLED) {
		int64_t first = floor_div(local_from, DAY_S);

		/* 7 days cover every weekday; 2 more for the two skipped days. */
		for (int64_t d = first; d <= first + 9; d++) {
			int64_t local = d * DAY_S + tod;

			if (local <= local_from || d == skip_oneoff || d == skip_done) {
				continue;
			}
			if (cfg->days != 0 && !(cfg->days & (1u << alarm_weekday((uint32_t)d)))) {
				continue;
			}
			plan.utc = (uint32_t)(local - off);
			break;
		}
	}
	if (have_oneoff && !(oneoff->flags & NB_ONEOFF_FLAG_DONE)) {
		uint32_t t = alarm_oneoff_utc(oneoff, tz_offset_min);

		if (t > now_utc && t > done_utc && (plan.utc == 0 || t <= plan.utc)) {
			plan.utc = t;
			plan.oneoff = true;
		}
	}
	return plan;
}
