/* One-off alarm (fw 0.11): validation, dates, and how it combines with the regular alarm. */
#include <string.h>

#include "alarm.h"
#include "night.h"
#include "protocol.h"
#include "test.h"

#define DAY 86400u
#define H   3600u
#define M   60u

/* 2026-12-11 (a Friday) 00:00 UTC */
#define FRI (1796947200u)

static struct nb_oneoff_cfg oneoff(uint16_t y, uint8_t mo, uint8_t d, uint8_t h, uint8_t mi,
				   uint8_t flags)
{
	struct nb_oneoff_cfg o;

	nb_oneoff_cfg_default(&o);
	o.year = y;
	o.month = mo;
	o.day = d;
	o.hour = h;
	o.minute = mi;
	o.flags = flags;
	return o;
}

static struct nb_alarm_cfg weekdays_0745(void)
{
	struct nb_alarm_cfg a;

	nb_alarm_cfg_default(&a);
	a.flags = NB_ALARM_FLAG_ENABLED | NB_ALARM_FLAG_SMARTWAKE;
	a.days = 0x1F; /* Mon-Fri */
	a.hour = 7;
	a.minute = 45;
	return a;
}

static void test_oneoff_valid(void)
{
	struct nb_oneoff_cfg o;

	nb_oneoff_cfg_default(&o);
	CHECK(nb_oneoff_cfg_valid(&o)); /* none set */
	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET | NB_ONEOFF_FLAG_SMART);
	CHECK(nb_oneoff_cfg_valid(&o));
	o.flags |= NB_ONEOFF_FLAG_DONE;
	CHECK(!nb_oneoff_cfg_valid(&o)); /* only the band sets DONE */
	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SMART);
	CHECK(!nb_oneoff_cfg_valid(&o)); /* smart without set */
	o = oneoff(2026, 2, 29, 5, 15, NB_ONEOFF_FLAG_SET);
	CHECK(!nb_oneoff_cfg_valid(&o));
	o = oneoff(2028, 2, 29, 5, 15, NB_ONEOFF_FLAG_SET);
	CHECK(nb_oneoff_cfg_valid(&o)); /* leap year */
	o = oneoff(2026, 4, 31, 5, 15, NB_ONEOFF_FLAG_SET);
	CHECK(!nb_oneoff_cfg_valid(&o));
	o = oneoff(2026, 13, 1, 5, 15, NB_ONEOFF_FLAG_SET);
	CHECK(!nb_oneoff_cfg_valid(&o));
	o = oneoff(2026, 12, 11, 24, 0, NB_ONEOFF_FLAG_SET);
	CHECK(!nb_oneoff_cfg_valid(&o));
	o = oneoff(2023, 12, 11, 5, 0, NB_ONEOFF_FLAG_SET);
	CHECK(!nb_oneoff_cfg_valid(&o));
	o = oneoff(0, 0, 0, 0, 0, 0);
	CHECK(nb_oneoff_cfg_valid(&o)); /* cancel: date ignored */
	o.version = 2;
	CHECK(!nb_oneoff_cfg_valid(&o));
}

static void test_oneoff_dates(void)
{
	struct nb_oneoff_cfg o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET);

	CHECK(alarm_days_from_civil(1970, 1, 1) == 0);
	CHECK(alarm_days_from_civil(2026, 12, 11) == FRI / DAY);
	CHECK(alarm_days_from_civil(2000, 3, 1) == 11017);
	CHECK(alarm_weekday((uint32_t)(FRI / DAY)) == 4); /* Friday */
	CHECK(alarm_oneoff_utc(&o, 0) == FRI + 5u * H + 15u * M);
	/* EST (-300): 05:15 local is 10:15 UTC */
	CHECK(alarm_oneoff_utc(&o, -300) == FRI + 10u * H + 15u * M);
	o.flags = 0;
	CHECK(alarm_oneoff_utc(&o, 0) == 0);
	/* Local day of 03:00 UTC in EST is the day before. */
	CHECK(alarm_local_day(FRI + 3u * H, -300) == FRI / DAY - 1);

	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET);
	CHECK(!alarm_oneoff_expired(&o, FRI + 23u * H, 0));
	CHECK(alarm_oneoff_expired(&o, FRI + DAY, 0));
	CHECK(!alarm_oneoff_expired(&o, FRI + DAY + 3u * H, -300)); /* still the 11th locally */
}

/*
 * 2026-12-11: regular 07:45 weekdays, one-off 05:15 that day. The 05:15 wake was dismissed, the
 * app re-sent 07:45, and the band rang at 07:45 too. Now: 05:15 replaces that day's 07:45.
 */
static void test_oneoff_replaces_day(void)
{
	struct nb_alarm_cfg a = weekdays_0745();
	struct nb_oneoff_cfg o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET | NB_ONEOFF_FLAG_SMART);
	uint32_t thu_night = FRI - 2u * H; /* Thu 22:00 */
	uint32_t fri_0515 = FRI + 5u * H + 15u * M;
	uint32_t mon_0745 = FRI + 3u * DAY + 7u * H + 45u * M;
	struct alarm_plan p;

	/* The night before: the one-off is next. */
	p = alarm_plan_next(&a, &o, thu_night, 0, 0);
	CHECK(p.utc == fri_0515 && p.oneoff);

	/* Woken at 05:15 and done: Friday's 07:45 is skipped, next is Monday's (weekend off). */
	o.flags |= NB_ONEOFF_FLAG_DONE;
	p = alarm_plan_next(&a, &o, fri_0515 + 10u * M, 0, fri_0515);
	CHECK(p.utc == mon_0745 && !p.oneoff);
	/* Same after the 1 h reset at 06:15. */
	p = alarm_plan_next(&a, &o, fri_0515 + H, 0, fri_0515);
	CHECK(p.utc == mon_0745 && !p.oneoff);
	/* Even after a reboot that lost done_utc, the one-off's date still skips the regular alarm. */
	p = alarm_plan_next(&a, &o, fri_0515 + H, 0, 0);
	CHECK(p.utc == mon_0745 && !p.oneoff);

	/* A one-off after the regular time the same day (09:00): 07:45 is skipped all the same. */
	o = oneoff(2026, 12, 11, 9, 0, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, thu_night, 0, 0);
	CHECK(p.utc == FRI + 9u * H && p.oneoff);

	/* A one-off on a weekend: Saturday 06:00; Friday's regular alarm is untouched. */
	o = oneoff(2026, 12, 12, 6, 0, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, thu_night, 0, 0);
	CHECK(p.utc == FRI + 7u * H + 45u * M && !p.oneoff);
	p = alarm_plan_next(&a, &o, FRI + 9u * H, 0, FRI + 7u * H + 45u * M);
	CHECK(p.utc == FRI + DAY + 6u * H && p.oneoff);

	/* Regular alarm off: the one-off still rings. */
	a.flags = 0;
	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, thu_night, 0, 0);
	CHECK(p.utc == fri_0515 && p.oneoff);
	o.flags |= NB_ONEOFF_FLAG_DONE;
	p = alarm_plan_next(&a, &o, fri_0515 + H, 0, fri_0515);
	CHECK(p.utc == 0);

	/* A one-off in the past (band was off) doesn't ring. */
	a = weekdays_0745();
	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, FRI + 6u * H, 0, 0);
	CHECK(p.utc == mon_0745 && !p.oneoff);

	/* Time zones: EST, one-off 05:15 local = 10:15 UTC. */
	o = oneoff(2026, 12, 11, 5, 15, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, FRI + 3u * H, -300, 0); /* Thu 22:00 local */
	CHECK(p.utc == FRI + 10u * H + 15u * M && p.oneoff);
}

/* After a completed wake, the regular alarm never rings again that day (unless a one-off asks). */
static void test_no_second_alarm_same_day(void)
{
	struct nb_alarm_cfg a = weekdays_0745();
	uint32_t fri_0745 = FRI + 7u * H + 45u * M;
	uint32_t mon_0745 = FRI + 3u * DAY + 7u * H + 45u * M;
	struct nb_oneoff_cfg none;
	struct alarm_plan p;

	nb_oneoff_cfg_default(&none);
	/* Alarm moved to 08:30 after the 07:45 wake: not today any more (a stale re-send looks the
	 * same to the band). The app sets a one-off when the user really wants later today. */
	a.hour = 8;
	a.minute = 30;
	p = alarm_plan_next(&a, &none, fri_0745 + 5u * M, 0, fri_0745);
	CHECK(p.utc == mon_0745 + 45u * M && !p.oneoff);

	/* Woken early in a 05:00 window, the stale 07:45 re-sent: skipped. */
	a = weekdays_0745();
	p = alarm_plan_next(&a, &none, FRI + 5u * H + 20u * M, 0, FRI + 5u * H + 15u * M);
	CHECK(p.utc == mon_0745);

	/* A one-off for later today, set after the wake, rings. */
	struct nb_oneoff_cfg o = oneoff(2026, 12, 11, 14, 0, NB_ONEOFF_FLAG_SET);

	p = alarm_plan_next(&a, &o, fri_0745 + H, 0, fri_0745);
	CHECK(p.utc == FRI + 14u * H && p.oneoff);
	/* ...but not one that was before the wake. */
	o = oneoff(2026, 12, 11, 7, 0, NB_ONEOFF_FLAG_SET);
	p = alarm_plan_next(&a, &o, fri_0745 + 10u * M, 0, fri_0745);
	CHECK(p.utc == mon_0745 && !p.oneoff);

	/* The next day is normal: Thursday wake, Friday rings. */
	p = alarm_plan_next(&a, &none, fri_0745 - DAY + H, 0, fri_0745 - DAY);
	CHECK(p.utc == fri_0745);

	/* Every day alarm: still finds tomorrow's. */
	a.days = 0;
	p = alarm_plan_next(&a, &none, fri_0745 + 5u * M, 0, fri_0745);
	CHECK(p.utc == fri_0745 + DAY);
}

/* No new night right after the morning save (2026-12-11). */
static void test_night_gap(void)
{
	uint32_t saved = FRI + 6u * H + 15u * M;
	uint32_t alarm = FRI + DAY + 7u * H + 45u * M;

	/* Normal: tomorrow's night starts at 22:45, long after the save. */
	CHECK(night_hold_after_save(alarm - 9u * H, saved, alarm, 30u * M) == alarm - 9u * H);
	/* Would start at once: held 2 h after the save. */
	CHECK(night_hold_after_save(saved, saved, FRI + 14u * H, 30u * M) == saved + NIGHT_GAP_S);
	/* But never later than the window start (alarm soon). */
	CHECK(night_hold_after_save(saved, saved, saved + H, 30u * M) == saved + 30u * M);
	/* Unknown save time: unchanged. */
	CHECK(night_hold_after_save(saved, 0, alarm, 30u * M) == saved);
}

void test_oneoff(void)
{
	printf("one-off alarm\n");
	test_oneoff_valid();
	test_oneoff_dates();
	test_oneoff_replaces_day();
	test_no_second_alarm_same_day();
	test_night_gap();
}
