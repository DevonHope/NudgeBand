/* Night start (src/night.c), docked epochs in smart wake, and the sleep log packets (src/sleeplog.c). */
#include <string.h>

#include "activity.h"
#include "alarm.h"
#include "movestop.h"
#include "night.h"
#include "sleeplog.h"
#include "tunelog.h"
#include "smartwake.h"
#include "test.h"

#define DAY   86400u
#define BASE  (20000u * DAY)              /* a UTC midnight */
#define ALARM (BASE + DAY + 7u * 3600u + 45u * 60u) /* 07:45 UTC the next day */
#define WIN   (30u * 60u)

static struct nb_night_cfg cfg(uint8_t flags, uint8_t h, uint8_t m, uint8_t delay)
{
	struct nb_night_cfg c;

	nb_night_cfg_default(&c);
	c.flags = flags;
	c.hour = h;
	c.minute = m;
	c.undock_delay_min = delay;
	return c;
}

static void test_night_start(void)
{
	enum night_reason why;
	struct nb_night_cfg c;

	/* Defaults are valid and automatic. */
	nb_night_cfg_default(&c);
	CHECK(nb_night_cfg_valid(&c));
	CHECK(c.flags == 0);
	c.undock_delay_min = 121;
	CHECK(!nb_night_cfg_valid(&c));
	c = cfg(0x04, 22, 0, 0);
	CHECK(!nb_night_cfg_valid(&c));
	c = cfg(0, 24, 0, 0);
	CHECK(!nb_night_cfg_valid(&c));

	/* Automatic: 9 h before the alarm. */
	c = cfg(0, 0, 0, 0);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == ALARM - 9u * 3600u);
	CHECK(why == NIGHT_AUTO);

	/* Set time 22:30 the evening before. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME, 22, 30, 0);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == BASE + 22u * 3600u + 30u * 60u);
	CHECK(why == NIGHT_AT_TIME);
	/* After midnight (00:30) is the same night. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME, 0, 30, 0);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == BASE + DAY + 30u * 60u);
	/* Local time: UTC-5 (-300 min). Alarm 07:45 local = 12:45 UTC; start 22:00 local = 03:00 UTC. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME, 22, 0, 0);
	CHECK(night_start_utc(&c, BASE + DAY + 12u * 3600u + 45u * 60u, -300, WIN, 0, &why) ==
	      BASE + DAY + 3u * 3600u);
	/* A start time more than 12 h before the alarm (18:00 for 07:45) is capped at 12 h. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME, 18, 0, 0);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == ALARM - NIGHT_MAX_S);
	/* A start time inside the window (07:30) moves to the window start. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME, 7, 30, 0);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == ALARM - WIN);

	/* Undocked at 23:10, 15 min delay. */
	uint32_t undock = BASE + 23u * 3600u + 10u * 60u;

	c = cfg(NB_NIGHT_FLAG_UNDOCKED, 0, 0, 15);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, undock, &why) == undock + 15u * 60u);
	CHECK(why == NIGHT_UNDOCKED);
	/* Still on the dock: latest start, the window. */
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == ALARM - WIN);
	CHECK(why == NIGHT_AUTO);
	/* Exact alarm (no window), still docked: the alarm time itself. */
	CHECK(night_start_utc(&c, ALARM, 0, 0, 0, &why) == ALARM);
	/* Off the dock since yesterday morning: only the last 12 h. */
	CHECK(night_start_utc(&c, ALARM, 0, WIN, BASE + 8u * 3600u, &why) == ALARM - NIGHT_MAX_S);

	/* Both: whichever comes first. */
	c = cfg(NB_NIGHT_FLAG_AT_TIME | NB_NIGHT_FLAG_UNDOCKED, 23, 0, 15);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, undock, &why) == BASE + 23u * 3600u);
	CHECK(why == NIGHT_AT_TIME);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, BASE + 22u * 3600u, &why) ==
	      BASE + 22u * 3600u + 15u * 60u);
	CHECK(why == NIGHT_UNDOCKED);
	CHECK(night_start_utc(&c, ALARM, 0, WIN, 0, &why) == BASE + 23u * 3600u);
}

static struct smartwake sw;

static void test_docked_epochs(void)
{
	struct smartwake_cfg c;
	uint32_t t;

	/* Docked epochs don't enter the night's median and never count as light sleep. */
	smartwake_default_cfg(&c);
	smartwake_arm(&sw, &c, 10000);
	for (t = 30; t <= 30 * 40; t += 30) {
		CHECK(smartwake_feed(&sw, t, ACTIVITY_NONE) == SMARTWAKE_NONE);
	}
	CHECK(sw.n == 0);
	/* In the window, docked: no light sleep, but the alarm still rings. */
	CHECK(smartwake_feed(&sw, 10000 - 60, ACTIVITY_NONE) == SMARTWAKE_NONE);
	CHECK(smartwake_feed(&sw, 10000, ACTIVITY_NONE) == SMARTWAKE_DEADLINE);

	/* Retarget keeps the night so far. */
	smartwake_arm(&sw, &c, 10000);
	for (t = 30; t <= 30 * 30; t += 30) {
		(void)smartwake_feed(&sw, t, 50);
	}
	smartwake_retarget(&sw, 20000, 600);
	CHECK(sw.n == 30);
	CHECK(sw.alarm_s == 20000 && sw.cfg.window_s == 600);
	CHECK(smartwake_feed(&sw, 10000, 50) == SMARTWAKE_NONE); /* old alarm time: nothing */
}

static struct sleeplog_night night;

static uint16_t get16(const uint8_t *p)
{
	return (uint16_t)(p[0] | (p[1] << 8));
}

static uint32_t get32(const uint8_t *p)
{
	return get16(p) | ((uint32_t)get16(p + 2) << 16);
}

static void test_sleeplog(void)
{
	uint8_t pkt[247];
	uint32_t cursor = 0;
	size_t len;
	uint16_t seq = 0, epochs_seen = 0, events_seen = 0;

	sleeplog_begin(&night, 1000000);
	for (uint16_t i = 0; i < 12; i++) {
		CHECK(sleeplog_add_epoch(&night, (uint16_t)(i * 10)));
	}
	sleeplog_add_event(&night, 1000005, NB_EV_NIGHT_STARTED, 2);
	sleeplog_add_event(&night, 1000300, NB_EV_WOKE_LIGHT, 0);

	/* MTU 23: 5 epochs per DATA packet -> 5, 5, 2, then 2 EVENTs. */
	while ((len = sleeplog_next_packet(&night, 23, &cursor, seq, pkt)) > 0) {
		CHECK(len <= 20);
		CHECK(get16(&pkt[1]) == seq);
		if (pkt[0] == NB_LOG_DATA) {
			CHECK(pkt[7] == 30);
			CHECK(get32(&pkt[3]) == 1000000u + epochs_seen * 30u);
			for (uint8_t j = 0; j < pkt[8]; j++) {
				CHECK(get16(&pkt[9 + 2 * j]) == (epochs_seen + j) * 10);
			}
			epochs_seen += pkt[8];
		} else {
			CHECK(pkt[0] == NB_LOG_EVENT);
			CHECK(len == 9);
			events_seen++;
		}
		seq++;
	}
	CHECK(epochs_seen == 12);
	CHECK(events_seen == 2);
	CHECK(seq == 5);
	CHECK(sleeplog_end_packet(seq, seq, pkt) == 5);
	CHECK(pkt[0] == NB_LOG_END && get16(&pkt[1]) == 5 && get16(&pkt[3]) == 5);

	/* Full night: no more epochs; full events: the last one is replaced, not dropped. */
	sleeplog_begin(&night, 0);
	for (int i = 0; i < SLEEPLOG_MAX_EPOCHS; i++) {
		(void)sleeplog_add_epoch(&night, 1);
	}
	CHECK(!sleeplog_add_epoch(&night, 1));
	for (int i = 0; i < SLEEPLOG_MAX_EVENTS + 3; i++) {
		sleeplog_add_event(&night, (uint32_t)i, NB_EV_DOCKED, 0);
	}
	CHECK(night.n_events == SLEEPLOG_MAX_EVENTS);
	CHECK(night.events[SLEEPLOG_MAX_EVENTS - 1].utc == SLEEPLOG_MAX_EVENTS + 2);

	/* MTU 247: one DATA packet holds 117 epochs. */
	cursor = 0;
	len = sleeplog_next_packet(&night, 247, &cursor, 0, pkt);
	CHECK(pkt[8] == 117 && len == 9 + 234 && cursor == 117);
}

/*
 * fw 0.9 bug (2026-12-09): smart wake fired at 07:2x, the app's Dismiss re-armed, and the band
 * picked the same 07:45 alarm again (next after now), so it kept buzzing in the window and at 07:45.
 */
static void test_dismiss_in_window(void)
{
	struct nb_alarm_cfg a;
	uint32_t today = BASE + 7u * 3600u + 45u * 60u;
	uint32_t dismiss_at = BASE + 7u * 3600u + 22u * 60u;

	nb_alarm_cfg_default(&a);
	a.flags = NB_ALARM_FLAG_ENABLED | NB_ALARM_FLAG_SMARTWAKE;
	a.days = 0x7F;
	a.hour = 7;
	a.minute = 45;
	/* The old re-arm: today's alarm again. */
	CHECK(alarm_next_utc(&a, dismiss_at, 0) == today);
	/* With the woken alarm marked done: tomorrow's. */
	CHECK(alarm_next_pending_utc(&a, dismiss_at, 0, today) == today + DAY);
	/* After the deadline too (repeats ended at 07:58). */
	CHECK(alarm_next_pending_utc(&a, today + 13u * 60u, 0, today) == today + DAY);
	/* Reset (re-arm + save the night) 1 h after the alarm time, not at the dismiss. */
	CHECK(!alarm_reset_due(today, dismiss_at));
	CHECK(!alarm_reset_due(today, today + 3599u));
	CHECK(alarm_reset_due(today, today + 3600u));
	/* Nothing done yet: normal next alarm. */
	CHECK(alarm_next_pending_utc(&a, dismiss_at, 0, 0) == today);
	/* alarm_next_pending_utc alone would still ring an alarm moved to 08:30 after waking; the band
	 * now uses alarm_plan_next, which skips the rest of that day (test_oneoff.c). */
	a.minute = 30;
	a.hour = 8;
	CHECK(alarm_next_pending_utc(&a, dismiss_at, 0, today) == BASE + 8u * 3600u + 30u * 60u);
}

/*
 * fw 0.9 lost the night: the log was smart wake's history, which every re-arm reset. Now the
 * night log (sleeplog) is separate: re-arming smart wake leaves it alone.
 */
static void test_night_log_survives_rearm(void)
{
	struct smartwake_cfg c;

	smartwake_default_cfg(&c);
	smartwake_arm(&sw, &c, 100000);
	sleeplog_begin(&night, 1000);
	for (uint32_t t = 30; t <= 30 * 600; t += 30) {
		(void)smartwake_feed(&sw, t, 80);
		(void)sleeplog_add_epoch(&night, 80);
	}
	sleeplog_add_event(&night, 30 * 600, NB_EV_WOKE_LIGHT, 0);
	smartwake_disarm(&sw);
	smartwake_arm(&sw, &c, 100000 + DAY); /* dismiss -> re-arm for tomorrow */
	CHECK(sw.n == 0);
	CHECK(night.n == 600);
	CHECK(night.n_events == 1);
	CHECK(night.epochs[599] == 80);
}

void test_movestop(void);
void test_tunelog(void);

void test_night(void)
{
	test_movestop();
	test_tunelog();
	test_dismiss_in_window();
	test_night_log_survives_rearm();
	test_night_start();
	test_docked_epochs();
	test_sleeplog();
}

/* Move to stop (src/movestop.c). */
static struct accel_sample mbatch[25];

/* 25 samples (2 s) swinging by amp mg on x; the swing carries on across batches. */
static unsigned phase;

static void make_batch(int16_t amp)
{
	for (int i = 0; i < 25; i++) {
		mbatch[i].x = (int16_t)(phase++ % 2 ? amp : -amp);
		mbatch[i].y = 0;
		mbatch[i].z = 1000;
	}
}

static int feed_until_done(struct movestop *m, int16_t amp, int batches, uint32_t per_batch)
{
	for (int i = 1; i <= batches; i++) {
		make_batch(amp);
		if (movestop_feed(m, mbatch, per_batch, 60) == MOVESTOP_DONE) {
			return i;
		}
	}
	return 0;
}

void test_movestop(void)
{
	struct movestop m;
	struct nb_night_cfg c;

	/* Setting: 0 off, 30-180 s. */
	nb_night_cfg_default(&c);
	CHECK(c.move_stop_s == 0 && nb_night_cfg_valid(&c));
	c.move_stop_s = 60;
	CHECK(nb_night_cfg_valid(&c));
	c.move_stop_s = 20;
	CHECK(!nb_night_cfg_valid(&c));
	c.move_stop_s = 181;
	CHECK(!nb_night_cfg_valid(&c));

	/* Walking (100 mg swings every sample, about 2.2 g/s): stops after 60 s, not before.
	 * 25-sample batches: 30 windows of 25 steps = 750 steps = 60 s, reached in batch 31. */
	movestop_reset(&m);
	CHECK(feed_until_done(&m, 50, 40, 25) == 31);

	/* Same with the app streaming motion (3-sample batches): time-based windows, same result.
	 * (fw 0.10 first test: per-batch judging reset the count every 0.5 s.) */
	movestop_reset(&m);
	int b = feed_until_done(&m, 50, 400, 3);

	CHECK(b >= 250 && b <= 252); /* 751 samples */

	/* Still on the bed: never. */
	movestop_reset(&m);
	CHECK(feed_until_done(&m, 5, 200, 25) == 0);

	/* Walking through a buzz: motor-on time doesn't reset, so 40 s + buzz + 20 s stops it. */
	movestop_reset(&m);
	CHECK(feed_until_done(&m, 50, 20, 25) == 0); /* 38 s judged, 2 s window in progress */
	CHECK(m.moving_ms == 38000);
	movestop_skip(&m);                            /* the buzz: partial window dropped */
	CHECK(m.moving_ms == 38000);
	CHECK(feed_until_done(&m, 50, 20, 25) == 12); /* 22 s more */

	/* Moving 40 s, still 6 s, moving 40 s: the break restarts the count. */
	movestop_reset(&m);
	CHECK(feed_until_done(&m, 50, 20, 25) == 0);
	make_batch(0);
	(void)movestop_feed(&m, mbatch, 25, 60); /* finishes the window in progress */
	CHECK(movestop_feed(&m, mbatch, 25, 60) == MOVESTOP_STILL); /* 2 s still: forgiven */
	CHECK(movestop_feed(&m, mbatch, 25, 60) == MOVESTOP_STILL); /* 4 s still: forgiven */
	CHECK(m.moving_ms == 40000);
	CHECK(movestop_feed(&m, mbatch, 25, 60) == MOVESTOP_RESET); /* 6 s still */
	CHECK(m.moving_ms == 0);
	CHECK(feed_until_done(&m, 50, 20, 25) == 0);

	/* Real walking from the second device test: windows of about 186, 118, 749, 818, 670 and
	 * 2743 mg/s, over and over. The two low windows are forgiven, so 4 of every 6 windows count
	 * (8 s per 12 s): 60 s is reached in the 8th round, about 92 s in. */
	{
		static const int16_t walk[6] = {17, 15, 40, 43, 37, 120};
		int done_at = 0;

		movestop_reset(&m);
		phase = 0;
		for (int i = 0; i < 120 && !done_at; i++) {
			make_batch(walk[i % 6]);
			if (movestop_feed(&m, mbatch, 25, 60) == MOVESTOP_DONE) {
				done_at = i + 1;
			}
		}
		CHECK(done_at >= 44 && done_at <= 48);
	}

	/* Rolling over in bed: one strong window every 10 s never adds up (three low windows reset). */
	movestop_reset(&m);
	for (int i = 0; i < 200; i++) {
		make_batch(i % 5 == 0 ? 60 : 3);
		CHECK(movestop_feed(&m, mbatch, 25, 60) != MOVESTOP_DONE);
	}

	/* Target 0 = off: never done. */
	movestop_reset(&m);
	make_batch(50);
	for (int i = 0; i < 100; i++) {
		CHECK(movestop_feed(&m, mbatch, 25, 0) != MOVESTOP_DONE);
	}
}

/* Tuning detail of the latest night (src/tunelog.c). */
static struct tunelog tl;

void test_tunelog(void)
{
	uint8_t pkt[247];
	uint32_t cursor = 0;
	size_t len;

	/* No night: nothing to send. */
	tunelog_begin(&tl, 0);
	CHECK(tunelog_next_packet(&tl, 247, &cursor, 0, 125, 2, 1, 20, pkt) == 0);

	tunelog_begin(&tl, 1000000);
	for (int i = 0; i < 200; i++) {
		uint8_t temp = tunelog_temp_due(&tl) ? tunelog_temp_code(3350) : NB_TUNE_TEMP_NONE;

		tunelog_add(&tl, (uint32_t)i * 2, (uint32_t)i * 40, temp);
	}
	CHECK(tl.n == 200);
	CHECK(tl.e[0].temp == (3350 - 1000) / 25); /* 33.5 C */
	CHECK(tl.e[1].temp == NB_TUNE_TEMP_NONE);
	CHECK(tl.e[10].temp != NB_TUNE_TEMP_NONE);
	CHECK(tl.e[199].active == 255);   /* 398 capped */
	CHECK(tl.e[100].max_step == 250); /* 4000 mg / 16 */
	CHECK(tl.e[199].max_step == 255); /* capped */
	CHECK(tunelog_temp_code(500) == 0);
	CHECK(tunelog_temp_code(9000) == 0xFE);

	/* Config packet first, then data packets covering every epoch. */
	cursor = 0;
	len = tunelog_next_packet(&tl, 247, &cursor, 7, 125, 2, 1, 20, pkt);
	CHECK(len == 13 && pkt[0] == NB_LOG_TUNE_CFG && pkt[1] == 7 && pkt[7] == 125 && pkt[9] == 2 &&
	      pkt[12] == TUNELOG_TEMP_EVERY);
	uint32_t total = 0;
	uint32_t first_utc = 0;

	while ((len = tunelog_next_packet(&tl, 247, &cursor, 8, 125, 2, 1, 20, pkt)) > 0) {
		CHECK(pkt[0] == NB_LOG_TUNE_DATA);
		CHECK(len == 8u + 3u * pkt[7] && len <= 244);
		if (total == 0) {
			first_utc = (uint32_t)pkt[3] | (uint32_t)pkt[4] << 8 | (uint32_t)pkt[5] << 16 |
				    (uint32_t)pkt[6] << 24;
			CHECK(pkt[8] == 0 && pkt[10] == tl.e[0].temp);
		} else {
			uint32_t utc = (uint32_t)pkt[3] | (uint32_t)pkt[4] << 8 |
				       (uint32_t)pkt[5] << 16 | (uint32_t)pkt[6] << 24;

			CHECK(utc == 1000000 + total * 30);
		}
		total += pkt[7];
	}
	CHECK(first_utc == 1000000);
	CHECK(total == 200);

	/* Full: stops at TUNELOG_MAX_EPOCHS. */
	tunelog_begin(&tl, 5);
	for (int i = 0; i < TUNELOG_MAX_EPOCHS + 5; i++) {
		tunelog_add(&tl, 1, 1, 0);
	}
	CHECK(tl.n == TUNELOG_MAX_EPOCHS);
}
