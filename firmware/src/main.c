/*
 * NudgeBand firmware: track movement all night, wake the wearer gently in light sleep inside the
 * window before the alarm. Status of every part: ../TODO.md.
 */
#include <stddef.h>
#include <string.h>

#include <zephyr/kernel.h>
#include <zephyr/sys/atomic.h>
#include <zephyr/bluetooth/services/bas.h>
#include <zephyr/drivers/hwinfo.h>
#include <zephyr/drivers/timer/nrf_grtc_timer.h>
#include <zephyr/linker/section_tags.h>
#include <zephyr/sys/crc.h>
#include <zephyr/logging/log.h>
#include <zephyr/settings/settings.h>

#include "accel.h"
#include "activity.h"
#include "alarm.h"
#include "band.h"
#include "ble.h"
#include "battery.h"
#include "dfu.h"
#include "board_io.h"
#include "charge_led.h"
#include "haptics.h"
#include "motor_check.h"
#include "led.h"
#include "movestop.h"
#include "night.h"
#include "pmic.h"
#include "power.h"
#include "sleeplog_store.h"
#include "smartwake.h"
#include "tunelog.h"

LOG_MODULE_REGISTER(main, LOG_LEVEL_INF);

#define EPOCH_S 30

static K_MUTEX_DEFINE(lock);
static K_SEM_DEFINE(fifo_ready, 0, 1);

/* Time: UTC at the moment the phone set it, plus uptime since then. */
static uint32_t utc_at_set;
static int64_t uptime_at_set_ms;
static int16_t tz_offset_min;
static bool time_set;
static bool time_restored; /* the clock came back from before a reset: ask the phone to confirm */

static struct nb_alarm_cfg alarm_cfg;
static bool alarm_saved; /* alarm_cfg came from the app (now or from flash), not the defaults */
static uint32_t next_alarm_utc;
static enum nb_state state = NB_STATE_IDLE;
static uint8_t repeats_left;
static enum nb_wake_reason last_wake_reason;
static uint32_t last_wake_utc;

/* Night settings (when tonight's tracking starts) and the night in progress. */
static struct nb_night_cfg night_cfg;
static bool night_saved;  /* night_cfg came from the app, not the defaults */
static bool night_open;   /* tonight's tracking has started */
static uint32_t undocked_since_utc; /* when the band left the dock; 0 on the dock or unknown */
static uint32_t done_alarm_utc;     /* last alarm used up (woke, or dismissed in its window) */
static uint32_t last_night_end_utc; /* when the last night was saved (RAM only), 0 = unknown */

/* One-off alarm (fw 0.11): replaces the regular alarm on its date. */
static struct nb_oneoff_cfg oneoff_cfg;
static bool next_is_oneoff; /* next_alarm_utc is the one-off alarm */

static struct smartwake sw;
static struct activity_acc acc;
/* Motor self-check: verdict of the last buzz (enum motor_check_result), shown in Status. */
static struct motor_check mcheck;
static uint8_t motor_result = MOTOR_CHECK_UNKNOWN;
static struct tunelog tune; /* tuning detail of the latest night (RAM only), under lock */

static void repeat_fn(struct k_work *w);
static K_WORK_DELAYABLE_DEFINE(repeat_work, repeat_fn);
static void test_alarm_fn(struct k_work *w);
static K_WORK_DELAYABLE_DEFINE(test_alarm_work, test_alarm_fn);

/* Debug motion stream: set from the BT thread, applied by the main loop (it owns the sensor). */
static atomic_t motion_want;

uint32_t band_now_utc(void)
{
	if (!time_set) {
		return 0;
	}
	return utc_at_set + (uint32_t)((k_uptime_get() - uptime_at_set_ms) / 1000);
}

/* Smart wake for the armed alarm: the one-off has its own switch, the rest comes from alarm_cfg. */
static bool smart_locked(void)
{
	return next_is_oneoff ? (oneoff_cfg.flags & NB_ONEOFF_FLAG_SMART) != 0
			      : (alarm_cfg.flags & NB_ALARM_FLAG_SMARTWAKE) != 0;
}

static uint32_t window_s_locked(void)
{
	return smart_locked() ? alarm_cfg.window_min * 60u : 0;
}

/*
 * done_alarm_utc and the one-off alarm (with its DONE flag) are kept in flash (settings keys
 * "nb/done", "nb/oneoff"), so a reset after a wake can't ring the same day again. Saved from the
 * system workqueue: they change in the main thread and in Bluetooth callbacks.
 */
static void persist_fn(struct k_work *w)
{
	struct nb_oneoff_cfg o;
	uint32_t done;
	int err;

	ARG_UNUSED(w);
	k_mutex_lock(&lock, K_FOREVER);
	o = oneoff_cfg;
	done = done_alarm_utc;
	k_mutex_unlock(&lock);
	err = settings_save_one("nb/done", &done, sizeof(done));
	if (!err) {
		err = settings_save_one("nb/oneoff", &o, sizeof(o));
	}
	if (err) {
		LOG_WRN("alarm state not saved (%d)", err);
	}
}
static K_WORK_DEFINE(persist_work, persist_fn);

/* This alarm is used up (it woke the wearer, or was dismissed in its window). */
static void mark_done_locked(void)
{
	done_alarm_utc = next_alarm_utc;
	if (next_is_oneoff) {
		oneoff_cfg.flags |= NB_ONEOFF_FLAG_DONE;
	}
	k_work_submit(&persist_work);
}

/*
 * "New night to sync" (advertising flag bit 1, settings key "nb/logrdy"): set when a night is
 * saved, cleared when the phone has read the log. Kept in flash so a reset doesn't lose it. Saved
 * from the system workqueue, not from the log or main thread holding the lock.
 */
static atomic_t log_unread;

static void log_unread_save_fn(struct k_work *w)
{
	uint8_t v = (uint8_t)atomic_get(&log_unread);
	int err;

	ARG_UNUSED(w);
	err = settings_save_one("nb/logrdy", &v, sizeof(v));
	if (err) {
		LOG_WRN("night sync flag not saved (%d)", err);
	}
}
static K_WORK_DEFINE(log_unread_save, log_unread_save_fn);

/* Uptime (s) when a "please sync" advertising flag last went up; -1 while none is up. */
static atomic_t flag_up_s = ATOMIC_INIT(-1);

static void note_flag(bool up)
{
	if (!up) {
		atomic_set(&flag_up_s, -1);
	} else if (atomic_get(&flag_up_s) < 0) {
		atomic_set(&flag_up_s, (atomic_val_t)(k_uptime_get() / 1000));
	}
}

static void set_log_unread(bool unread)
{
	if (atomic_set(&log_unread, unread) != (atomic_val_t)unread) {
		k_work_submit(&log_unread_save);
	}
	ble_set_log_ready(unread);
	if (unread) {
		note_flag(true); /* advertise fast for a while; lowered at the next epoch when no flag is up */
	}
}

static void close_night_locked(void)
{
	if (night_open) {
		night_open = false;
		sleeplog_store_end();
		last_night_end_utc = band_now_utc();
		set_log_unread(true); /* ask the phone to come and get it */
	}
}

/*
 * Work out the next alarm. Tracking for its night starts later, in end_of_epoch(), at the time
 * night_start_utc() gives. If a night is already running (the alarm was changed at night), it
 * carries on towards the new alarm.
 */
static void rearm_locked(void)
{
	uint32_t now = band_now_utc();
	struct alarm_plan plan = {0, false};

	if (now) {
		plan = alarm_plan_next(&alarm_cfg, &oneoff_cfg, now, tz_offset_min, done_alarm_utc);
	}
	next_alarm_utc = plan.utc;
	next_is_oneoff = plan.oneoff;
	if (night_open && (!next_alarm_utc || next_alarm_utc > now + NIGHT_MAX_S)) {
		close_night_locked(); /* alarm off, or no alarm tonight any more */
	}
	if (!next_alarm_utc) {
		smartwake_disarm(&sw);
		state = NB_STATE_IDLE;
		return;
	}
	if (night_open) {
		smartwake_retarget(&sw, next_alarm_utc, window_s_locked());
		state = (now + window_s_locked() >= next_alarm_utc) ? NB_STATE_IN_WINDOW : NB_STATE_TRACKING;
	} else {
		smartwake_disarm(&sw);
		state = NB_STATE_WAIT_NIGHT;
	}
	LOG_INF("next alarm at %u (UTC)%s, window %u min", next_alarm_utc,
		next_is_oneoff ? " (one-off)" : "", window_s_locked() / 60);
}

/* Why the band last restarted (enum nb_reset_kind), logged with the next night (log_reset_cause). */
static uint8_t boot_reset_kind = NB_RESET_POWER;
static bool restart_pending = true;
static uint32_t night_epochs; /* epochs logged in tonight's night */

/* Battery level in the night log every 4 h (with night start: 3-4 events a night of the 16). */
#define BATTERY_EVENT_EPOCHS 480

/* Tonight's tracking starts: fresh smart-wake history and a new night in the sleep log. */
static void open_night_locked(uint32_t now, enum night_reason why)
{
	struct smartwake_cfg cfg;

	smartwake_default_cfg(&cfg);
	cfg.epoch_s = EPOCH_S;
	cfg.window_s = window_s_locked();
	smartwake_arm(&sw, &cfg, next_alarm_utc);
	night_open = true;
	night_epochs = 0;
	state = NB_STATE_TRACKING;
	sleeplog_store_begin(now - EPOCH_S); /* the epoch that just ended is the first one */
	tunelog_begin(&tune, now - EPOCH_S);
	sleeplog_store_event(now, NB_EV_NIGHT_STARTED, (uint8_t)why);
	/* fw 0.12: a restart since the last night (flat battery, crash, update) and the battery level
	 * go in the night's log, so the phone keeps a record (nothing else on the band does). */
	if (restart_pending) {
		sleeplog_store_event(now, NB_EV_RESTARTED, boot_reset_kind);
		restart_pending = false;
	}
	sleeplog_store_event(now, NB_EV_BATTERY, pmic_battery_pct());
	LOG_INF("night started (reason %d)", why);
}

/*
 * Clock kept through a reset (fw 0.12). Before, any restart left the clock unset, so the alarm
 * couldn't ring until the phone set the time again. RAM marked __noinit isn't cleared by a reset (only power-on or
 * brown-out loses it), and the GRTC system counter (1 MHz) may keep counting through it. The main
 * loop saves the time here every time it wakes (every 2 s at night, 30 s by day). After a reset
 * the time comes back as the saved time plus the counter's progress, or plus a few seconds if the
 * counter restarted. After a flat battery the check fails and the clock stays unset.
 */
#define CLOCK_KEEP_MAGIC 0x4E42434Bu /* "NBCK" */

struct clock_keep {
	uint32_t magic;
	uint32_t utc;
	uint64_t counter_us;
	uint32_t done_alarm_utc; /* so an alarm already stopped this morning doesn't ring again */
	int16_t tz_offset_min;
	uint16_t reserved;
	uint32_t crc;
};

static __noinit struct clock_keep keep;

static uint32_t keep_crc(const struct clock_keep *k)
{
	return crc32_ieee((const uint8_t *)k, offsetof(struct clock_keep, crc));
}

static void clock_keep_save(void)
{
	k_mutex_lock(&lock, K_FOREVER);
	if (time_set) {
		keep.magic = CLOCK_KEEP_MAGIC;
		keep.utc = band_now_utc();
		keep.counter_us = z_nrf_grtc_timer_read();
		keep.done_alarm_utc = done_alarm_utc;
		keep.tz_offset_min = tz_offset_min;
		keep.reserved = 0;
		keep.crc = keep_crc(&keep);
	}
	k_mutex_unlock(&lock);
}

/* At boot, before the alarm is armed. Not after a power-on or brown-out: RAM was lost. */
static void clock_keep_restore(uint8_t reset_kind)
{
	uint64_t counter = z_nrf_grtc_timer_read();
	uint32_t gap_s = 2; /* the counter restarted: the reset itself takes about a second */
	bool ok = reset_kind != NB_RESET_POWER && keep.magic == CLOCK_KEEP_MAGIC &&
		  keep.crc == keep_crc(&keep);

	keep.magic = 0; /* one use */
	if (!ok) {
		LOG_INF("clock: nothing kept, waiting for the phone");
		return;
	}
	if (counter > keep.counter_us && counter - keep.counter_us < 3600ull * 1000000ull) {
		gap_s = (uint32_t)((counter - keep.counter_us) / 1000000ull);
	}
	k_mutex_lock(&lock, K_FOREVER);
	utc_at_set = keep.utc + gap_s;
	uptime_at_set_ms = k_uptime_get();
	tz_offset_min = keep.tz_offset_min;
	done_alarm_utc = keep.done_alarm_utc;
	time_set = true;
	time_restored = true;
	rearm_locked();
	k_mutex_unlock(&lock);
	LOG_WRN("clock: kept through the reset (%u s gap), alarm re-armed", gap_s);
}

bool band_clock_unknown(void)
{
	bool unknown;

	k_mutex_lock(&lock, K_FOREVER);
	unknown = !time_set && (alarm_cfg.flags & NB_ALARM_FLAG_ENABLED);
	k_mutex_unlock(&lock);
	return unknown;
}

void band_set_time(const struct nb_time *t)
{
	k_mutex_lock(&lock, K_FOREVER);
	/* The app writes the time on every connect, and auto-reconnect can connect at night.
	 * A small correction must not re-arm, because that wipes tonight's smart-wake history. */
	uint32_t before = time_set ? band_now_utc() : 0;
	int32_t drift = (int32_t)(t->utc - before);
	bool small = time_set && t->tz_offset_min == tz_offset_min && drift > -120 && drift < 120;

	utc_at_set = t->utc;
	uptime_at_set_ms = k_uptime_get();
	tz_offset_min = t->tz_offset_min;
	time_set = true;
	time_restored = false;
	if (undocked_since_utc == 0 && !pmic_docked()) {
		undocked_since_utc = t->utc; /* off the dock since before the clock was known */
	}
	if (!small && (state == NB_STATE_IDLE || state == NB_STATE_TRACKING ||
		       state == NB_STATE_WAIT_NIGHT)) {
		rearm_locked();
	}
	k_mutex_unlock(&lock);
	ble_set_time_sync_wanted(false); /* synced: stop asking the phone */
	ble_status_changed();
}

/*
 * Ask the phone for the time (advertising flag) when the clock was never set, or (fw 0.12) only in
 * the 2 h before tonight's night starts if it's 12 h old, when the phone is most likely by the bed.
 * Every connect sets the time too (the morning night sync does it daily), so the flag is rarely
 * needed; NB_TIME_SYNC_EVERY_S is the backstop when no night is coming. The 32 kHz crystal drifts
 * a few seconds a day at most.
 */
#define TIME_SYNC_EVENING_AGE_S (12u * 3600u)
#define TIME_SYNC_EVENING_LEAD_S (2u * 3600u)

static uint32_t night_start_locked(uint32_t now);

static bool time_sync_wanted(void)
{
	bool want;

	k_mutex_lock(&lock, K_FOREVER);
	if (!time_set || time_restored) {
		want = true;
	} else {
		uint32_t age_s = (uint32_t)((k_uptime_get() - uptime_at_set_ms) / 1000);
		uint32_t now = band_now_utc();
		uint32_t start = night_start_locked(now);

		want = age_s >= NB_TIME_SYNC_EVERY_S ||
		       (age_s >= TIME_SYNC_EVENING_AGE_S && start && now + TIME_SYNC_EVENING_LEAD_S >= start &&
			now < start);
	}
	k_mutex_unlock(&lock);
	return want;
}

void band_get_time(struct nb_time *t)
{
	t->utc = band_now_utc();
	t->tz_offset_min = tz_offset_min;
	t->reserved = 0;
}

/*
 * The alarm is kept in flash (settings key "nb/alarm", RRAM via ZMS) so a reset, a flat battery
 * or a reflash without an erase keeps it. Loaded by settings_load() in ble_init(), after the
 * defaults are set in main().
 */
static int night_settings_set(size_t len, settings_read_cb read_cb, void *cb_arg)
{
	struct nb_night_cfg c;

	if (len != sizeof(c) || read_cb(cb_arg, &c, sizeof(c)) != sizeof(c) || !nb_night_cfg_valid(&c)) {
		LOG_WRN("stored night settings ignored (bad size or values)");
		return 0;
	}
	k_mutex_lock(&lock, K_FOREVER);
	night_cfg = c;
	night_saved = true;
	k_mutex_unlock(&lock);
	return 0;
}

static int alarm_settings_set(const char *name, size_t len, settings_read_cb read_cb, void *cb_arg)
{
	struct nb_alarm_cfg c;

	if (strcmp(name, "night") == 0) {
		return night_settings_set(len, read_cb, cb_arg);
	}
	if (strcmp(name, "logrdy") == 0) {
		uint8_t v = 0;

		if (len == sizeof(v) && read_cb(cb_arg, &v, sizeof(v)) == sizeof(v)) {
			atomic_set(&log_unread, v != 0);
		}
		return 0;
	}
	if (strcmp(name, "done") == 0) {
		uint32_t v = 0;

		if (len == sizeof(v) && read_cb(cb_arg, &v, sizeof(v)) == sizeof(v)) {
			k_mutex_lock(&lock, K_FOREVER);
			done_alarm_utc = v;
			k_mutex_unlock(&lock);
		}
		return 0;
	}
	if (strcmp(name, "oneoff") == 0) {
		struct nb_oneoff_cfg o;

		if (len == sizeof(o) && read_cb(cb_arg, &o, sizeof(o)) == sizeof(o)) {
			uint8_t done = o.flags & NB_ONEOFF_FLAG_DONE;

			o.flags &= (uint8_t)~NB_ONEOFF_FLAG_DONE; /* the app can't write it; we can */
			if (nb_oneoff_cfg_valid(&o)) {
				o.flags |= o.flags ? done : 0;
				k_mutex_lock(&lock, K_FOREVER);
				oneoff_cfg = o;
				k_mutex_unlock(&lock);
				LOG_INF("one-off alarm loaded: %04u-%02u-%02u %02u:%02u flags %u", o.year,
					o.month, o.day, o.hour, o.minute, o.flags);
			}
		}
		return 0;
	}
	if (strcmp(name, "alarm") != 0) {
		return -ENOENT;
	}
	if (len != sizeof(c) || read_cb(cb_arg, &c, sizeof(c)) != sizeof(c) || !nb_alarm_cfg_valid(&c)) {
		LOG_WRN("stored alarm ignored (bad size or values)");
		return 0;
	}
	k_mutex_lock(&lock, K_FOREVER);
	alarm_cfg = c;
	alarm_saved = true;
	k_mutex_unlock(&lock);
	LOG_INF("alarm loaded from flash: %02u:%02u, %s", c.hour, c.minute,
		(c.flags & NB_ALARM_FLAG_ENABLED) ? "on" : "off");
	return 0;
}

SETTINGS_STATIC_HANDLER_DEFINE(nb_alarm, "nb", NULL, alarm_settings_set, NULL, NULL);

void band_get_alarm(struct nb_alarm_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	*cfg = alarm_cfg;
	k_mutex_unlock(&lock);
}

void band_set_alarm(const struct nb_alarm_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	uint32_t now = band_now_utc();

	if (now && memcmp(&alarm_cfg, cfg, sizeof(*cfg)) != 0) {
		sleeplog_store_event(now, NB_EV_ALARM_CHANGED, NB_ALARM_CHANGE_REGULAR);
	}
	alarm_cfg = *cfg;
	alarm_saved = true;
	if (state != NB_STATE_WAKING && state != NB_STATE_WAIT_REPEAT && state != NB_STATE_DONE) {
		rearm_locked(); /* while DONE, the new alarm is armed at the reset */
	}
	k_mutex_unlock(&lock);
	/* Keep it across resets; the RAM copy is already in use if the write fails. */
	int err = settings_save_one("nb/alarm", cfg, sizeof(*cfg));

	if (err) {
		LOG_WRN("alarm not saved to flash (%d)", err);
	}
	ble_status_changed();
}

/*
 * A one-off set while the alarm is done for today. If it is for later today, that is the user asking
 * to be woken again: save this morning's night and arm it now (else the 1 h reset would find it
 * already missed). Anything else waits for the reset as before. A work item: saving the night
 * writes flash, which must not run on the Bluetooth thread.
 */
static void oneoff_after_wake_fn(struct k_work *w)
{
	bool armed = false;

	ARG_UNUSED(w);
	k_mutex_lock(&lock, K_FOREVER);
	uint32_t now = band_now_utc();
	uint32_t t = now ? alarm_oneoff_utc(&oneoff_cfg, tz_offset_min) : 0;

	if (state == NB_STATE_DONE && !(oneoff_cfg.flags & NB_ONEOFF_FLAG_DONE) && t > now &&
	    t > done_alarm_utc &&
	    alarm_local_day(t, tz_offset_min) == alarm_local_day(now, tz_offset_min)) {
		close_night_locked();
		rearm_locked();
		armed = true;
	}
	k_mutex_unlock(&lock);
	if (armed) {
		ble_status_changed();
	}
}
static K_WORK_DEFINE(oneoff_after_wake_work, oneoff_after_wake_fn);

void band_get_oneoff(struct nb_oneoff_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	*cfg = oneoff_cfg;
	k_mutex_unlock(&lock);
}

void band_set_oneoff(const struct nb_oneoff_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	uint32_t now = band_now_utc();
	bool changed = memcmp(&oneoff_cfg, cfg, sizeof(*cfg)) != 0;

	oneoff_cfg = *cfg; /* a new write clears DONE: the user asked for this alarm */
	if (changed && now) {
		sleeplog_store_event(now, NB_EV_ALARM_CHANGED,
				     cfg->flags ? NB_ALARM_CHANGE_ONEOFF_SET
						: NB_ALARM_CHANGE_ONEOFF_CLEARED);
	}
	if (state == NB_STATE_DONE) {
		/* Woken already today: see oneoff_after_wake_fn. */
		k_work_submit(&oneoff_after_wake_work);
	} else if (state != NB_STATE_WAKING && state != NB_STATE_WAIT_REPEAT) {
		rearm_locked();
	}
	k_mutex_unlock(&lock);
	k_work_submit(&persist_work);
	LOG_INF("one-off alarm: %04u-%02u-%02u %02u:%02u flags %u", cfg->year, cfg->month, cfg->day,
		cfg->hour, cfg->minute, cfg->flags);
	ble_status_changed();
}

void band_get_night(struct nb_night_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	*cfg = night_cfg;
	k_mutex_unlock(&lock);
}

void band_set_night(const struct nb_night_cfg *cfg)
{
	k_mutex_lock(&lock, K_FOREVER);
	night_cfg = *cfg; /* used from the next epoch on; a night already running carries on */
	night_saved = true;
	k_mutex_unlock(&lock);
	int err = settings_save_one("nb/night", cfg, sizeof(*cfg));

	if (err) {
		LOG_WRN("night settings not saved to flash (%d)", err);
	}
	LOG_INF("night settings: flags %u, %02u:%02u, undock delay %u min", cfg->flags, cfg->hour,
		cfg->minute, cfg->undock_delay_min);
	ble_status_changed();
}

size_t band_tune_next_packet(uint16_t mtu, uint32_t *cursor, uint16_t seq, uint8_t *out)
{
	k_mutex_lock(&lock, K_FOREVER);
	/* 12.5 Hz, +/-2 g, low-power mode 1: see accel.c */
	size_t len = tunelog_next_packet(&tune, mtu, cursor, seq, 125, 2, 1, ACTIVITY_DEADBAND_MG, out);

	k_mutex_unlock(&lock);
	return len;
}

void band_log_read_done(void)
{
	set_log_unread(false);
}

void band_log_clear(void)
{
	set_log_unread(false);
	sleeplog_store_clear(band_now_utc());
	ble_status_changed();
}

static int64_t undock_uptime_s = -1; /* uptime when the band left the dock; -1 on the dock */

/* Dock state changed (from battery_refresh, main thread). */
static void dock_changed(bool docked)
{
	k_mutex_lock(&lock, K_FOREVER);
	uint32_t now = band_now_utc();

	undocked_since_utc = docked ? 0 : now;
	undock_uptime_s = docked ? -1 : (int64_t)(k_uptime_get() / 1000);
	if (now) {
		sleeplog_store_event(now, docked ? NB_EV_DOCKED : NB_EV_UNDOCKED, 0);
	}
	k_mutex_unlock(&lock);
}

void band_get_status(struct nb_status *st)
{
	k_mutex_lock(&lock, K_FOREVER);
	st->version = NB_STATUS_VERSION;
	st->state = state;
	st->battery_pct = pmic_battery_pct();
	st->flags = (pmic_docked() ? NB_FLAG_DOCKED : 0) | (pmic_charging() ? NB_FLAG_CHARGING : 0) |
		    (time_set ? NB_FLAG_TIME_SET : 0) | (next_alarm_utc ? NB_FLAG_ALARM_ARMED : 0) |
		    (sleeplog_store_epochs() ? NB_FLAG_LOG_HAS_DATA : 0) |
		    (alarm_saved ? NB_FLAG_ALARM_SAVED : 0) | (night_saved ? NB_FLAG_NIGHT_SAVED : 0) |
		    (night_open ? NB_FLAG_NIGHT_STARTED : 0);
	st->next_alarm_utc = next_alarm_utc;
	st->fw_major = FW_MAJOR;
	st->fw_minor = FW_MINOR;
	st->last_wake_reason = last_wake_reason;
	st->motor_check = motor_result;
	st->last_wake_utc = last_wake_utc;
	st->stored_epochs = sleeplog_store_epochs();
	k_mutex_unlock(&lock);
}

void band_dfu_guard_in(struct dfu_guard_in *in)
{
	k_mutex_lock(&lock, K_FOREVER);
	in->state = state;
	in->night_open = night_open;
	in->now_utc = band_now_utc();
	in->window_utc = next_alarm_utc ? next_alarm_utc - window_s_locked() : 0;
	in->docked = pmic_docked();
	in->battery_pct = pmic_battery_pct();
	k_mutex_unlock(&lock);
}

static void buzz_locked(void)
{
	(void)haptics_start(alarm_cfg.intensity, alarm_cfg.pattern, alarm_cfg.ramp_s,
			    alarm_cfg.buzz_s);
	state = NB_STATE_WAKING;
	k_sem_give(&fifo_ready); /* main loop: sensor on for the motor check and move to stop */
	/* After the buzz, wait repeat_min, then buzz again (until dismissed or out of repeats). */
	k_work_reschedule(&repeat_work, K_SECONDS(alarm_cfg.buzz_s));
}

static void repeat_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	k_mutex_lock(&lock, K_FOREVER);
	if (state == NB_STATE_WAKING) {
		if (repeats_left == 0 || alarm_cfg.repeat_min == 0) {
			if (last_wake_reason != NB_WAKE_TEST) {
				state = NB_STATE_DONE; /* re-arms 1 h after the alarm time */
			} else {
				rearm_locked(); /* test over: back to the night */
			}
		} else {
			repeats_left--;
			state = NB_STATE_WAIT_REPEAT;
			k_work_reschedule(&repeat_work, K_MINUTES(alarm_cfg.repeat_min));
		}
	} else if (state == NB_STATE_WAIT_REPEAT) {
		buzz_locked();
	}
	k_mutex_unlock(&lock);
	ble_status_changed();
}

static void wake_locked(enum nb_wake_reason why)
{
	last_wake_reason = why;
	last_wake_utc = band_now_utc();
	repeats_left = alarm_cfg.max_repeats;
	if (why != NB_WAKE_TEST) {
		/* This alarm is used up, even if it woke early in the window: a dismiss or the end of
		 * the repeats then re-arms tomorrow's, never this morning's again (fw 0.9 bug). */
		mark_done_locked();
		smartwake_disarm(&sw); /* a test at night leaves the night's tracking running */
		uint8_t ev = why == NB_WAKE_LIGHT_SLEEP ? NB_EV_WOKE_LIGHT
			     : why == NB_WAKE_EXACT     ? NB_EV_EXACT_ALARM
							: NB_EV_WOKE_DEADLINE;

		sleeplog_store_event(last_wake_utc, ev, 0);
	}
	LOG_INF("wake: reason %d", why);
	buzz_locked();
}

enum nb_cp_result band_test_buzz(uint8_t intensity, uint8_t seconds)
{
	/* intensity is the motor drive 0-255, the same scale as the alarm's (docs/ble-protocol.md). */
	if (seconds < 1 || seconds > 10) {
		return NB_CP_INVALID;
	}
	if (state == NB_STATE_WAKING) {
		return NB_CP_BUSY;
	}
	LOG_INF("test buzz: drive %u for %u s", intensity, seconds);
	if (haptics_start(intensity, 0, 1, seconds)) {
		return NB_CP_BUSY;
	}
	k_sem_give(&fifo_ready); /* main loop: sensor on for the motor check */
	return NB_CP_OK;
}

void band_stop_buzz(void)
{
	haptics_stop();
}

static void test_alarm_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	k_mutex_lock(&lock, K_FOREVER);
	if (state != NB_STATE_WAKING && state != NB_STATE_WAIT_REPEAT) {
		wake_locked(NB_WAKE_TEST);
	}
	k_mutex_unlock(&lock);
	ble_status_changed();
}

enum nb_cp_result band_test_alarm(uint8_t delay_s)
{
	enum nb_cp_result r = NB_CP_OK;

	k_mutex_lock(&lock, K_FOREVER);
	if (state == NB_STATE_WAKING || state == NB_STATE_WAIT_REPEAT) {
		r = NB_CP_BUSY;
	} else {
		LOG_INF("test alarm in %u s", delay_s);
		k_work_reschedule(&test_alarm_work, K_SECONDS(delay_s));
	}
	k_mutex_unlock(&lock);
	return r;
}

static atomic_t power_changed;

static void power_settle_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	atomic_set(&power_changed, 1);
	k_sem_give(&fifo_ready);
}
static K_WORK_DELAYABLE_DEFINE(power_settle_work, power_settle_fn);

void band_power_changed(void)
{
	atomic_set(&power_changed, 1);
	k_sem_give(&fifo_ready);
	/* Read again once the charger has settled (STAT and the battery reading lag the edge). */
	k_work_reschedule(&power_settle_work, K_SECONDS(1));
}

void band_motion_stream(bool on)
{
	atomic_set(&motion_want, on ? 1 : 0);
	k_sem_give(&fifo_ready); /* let the main loop apply it now */
}

/* Two short buzzes after the alarm is turned off, so the wearer knows it's off (user, 2026-12-09).
 * A work item: dismiss can come from a Bluetooth callback, which must not drive the motor (I2C,
 * sleeps) or it overflows the BT stack. */
static void confirm_off_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	(void)haptics_confirm(alarm_cfg.intensity);
}
static K_WORK_DELAYABLE_DEFINE(confirm_off_work, confirm_off_fn);

/* how: logged with the DISMISSED event, 0 = from the app, 1 = by moving (move to stop). */
static void dismiss_locked(uint8_t how)
{
	k_work_cancel_delayable(&test_alarm_work);
	haptics_stop();
	k_work_cancel_delayable(&repeat_work);
	if (state == NB_STATE_WAKING || state == NB_STATE_WAIT_REPEAT ||
	    state == NB_STATE_IN_WINDOW) {
		bool test = state != NB_STATE_IN_WINDOW && last_wake_reason == NB_WAKE_TEST;

		/* After a short gap, so the stop is felt as a pause before the two beats. */
		k_work_reschedule(&confirm_off_work, K_MSEC(400));

		if (!test) {
			uint32_t now = band_now_utc();

			if (now) {
				sleeplog_store_event(now, NB_EV_DISMISSED, how);
			}
			if (state == NB_STATE_IN_WINDOW) {
				mark_done_locked(); /* up early: this alarm is done */
				smartwake_disarm(&sw);
			}
			/* Stop here; the night log carries on, and the band re-arms for the next alarm
			 * 1 h after this alarm's time (end_of_epoch). */
			state = NB_STATE_DONE;
		} else {
			rearm_locked();
		}
	}
}

void band_dismiss(void)
{
	k_mutex_lock(&lock, K_FOREVER);
	dismiss_locked(0);
	k_mutex_unlock(&lock);
	ble_status_changed();
}

/*
 * Move to stop (Night settings move_stop_s): while the alarm rings, moving for that long without
 * a break stops it like a dismiss. Fed every FIFO batch from the main loop.
 */
static struct movestop mstop;

static void move_stop_batch(const struct accel_sample *s, int n, bool motor_on)
{
	static bool motor_was_on;
	static bool ringing_was;
	bool stop = false;
	/* A batch that straddles the motor stopping still holds some of its shaking: skip it too. */
	bool shaky = motor_on || motor_was_on;

	motor_was_on = motor_on;
	k_mutex_lock(&lock, K_FOREVER);
	bool ringing = state == NB_STATE_WAKING || state == NB_STATE_WAIT_REPEAT;

	if (ringing && !ringing_was) {
		if (night_cfg.move_stop_s) {
			LOG_INF("move to stop: on, need %u s of movement (motor-off time only)",
				night_cfg.move_stop_s);
		} else {
			LOG_INF("move to stop: off");
		}
	}
	ringing_was = ringing;
	if (ringing && night_cfg.move_stop_s) {
		if (shaky) {
			movestop_skip(&mstop);
		} else {
			enum movestop_event ev =
				movestop_feed(&mstop, s, (uint32_t)n, night_cfg.move_stop_s);

			if (ev != MOVESTOP_NONE) {
				/* One line per 2 s window while ringing, for tuning the threshold. */
				LOG_INF("move to stop: %u mg/s (need %u), %s, moving %u/%u s",
					mstop.last_rate, MOVESTOP_MG_PER_S,
					ev == MOVESTOP_MOVING ? "moving"
					: ev == MOVESTOP_RESET ? "still: count reset"
					: ev == MOVESTOP_DONE  ? "done"
							       : "still",
					mstop.moving_ms / 1000, night_cfg.move_stop_s);
			}
			if (ev == MOVESTOP_DONE) {
				LOG_INF("move to stop: alarm stopped");
				dismiss_locked(1);
				stop = true;
			}
		}
	} else {
		movestop_reset(&mstop);
	}
	k_mutex_unlock(&lock);
	if (stop) {
		ble_status_changed();
	}
}

/* IDENTIFY: blink the LED blue twice (on 250 ms, off 250 ms) from a work item, so the Bluetooth
 * thread isn't held while the LED is lit. */
static void identify_fn(struct k_work *w);
static K_WORK_DELAYABLE_DEFINE(identify_work, identify_fn);
static uint8_t identify_step;

static void identify_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	bool on = (identify_step % 2) == 0;

	if (identify_step == 0) {
		charge_led_hold(true);
	}
	(void)led_set(0, 0, on ? 128 : 0);
	if (++identify_step < 4) {
		k_work_reschedule(&identify_work, K_MSEC(250));
	} else {
		charge_led_hold(false); /* back to the charging light if docked */
	}
}

void band_identify(void)
{
	LOG_INF("identify: blink LED");
	identify_step = 0;
	k_work_reschedule(&identify_work, K_NO_WAIT);
}

/* When tonight's tracking will start, or 0 if no night is waiting to start. Caller holds lock. */
static uint32_t night_start_locked(uint32_t now)
{
	if (!now || !next_alarm_utc || night_open || state != NB_STATE_WAIT_NIGHT) {
		return 0;
	}
	return night_start_utc(&night_cfg, next_alarm_utc, tz_offset_min, window_s_locked(),
			       undocked_since_utc, NULL);
}

/* Called once per epoch with that epoch's activity. */
/* activity: the epoch's sum (ACTIVITY_NONE if the motor ran); active, max_step: tuning detail;
 * temp: tunelog temperature byte (NB_TUNE_TEMP_NONE if it couldn't be read). */
static void end_of_epoch(uint16_t activity, uint32_t active, uint32_t max_step, uint8_t temp)
{
	enum smartwake_result r;
	uint32_t now;
	bool changed = false;

	k_mutex_lock(&lock, K_FOREVER);
	now = band_now_utc();
	if (pmic_docked()) {
		activity = ACTIVITY_NONE; /* on the dock: not worn */
	}
	if (state == NB_STATE_DONE && now && alarm_reset_due(done_alarm_utc, now)) {
		close_night_locked(); /* saves the night to flash */
		rearm_locked();
		changed = true;
	}
	if (now && !next_is_oneoff && alarm_oneoff_expired(&oneoff_cfg, now, tz_offset_min)) {
		nb_oneoff_cfg_default(&oneoff_cfg); /* its date is over: back to the regular alarm only */
		k_work_submit(&persist_work);
		LOG_INF("one-off alarm expired");
	}
	if (now && next_alarm_utc && !night_open && state == NB_STATE_WAIT_NIGHT) {
		enum night_reason why;
		uint32_t start = night_start_utc(&night_cfg, next_alarm_utc, tz_offset_min,
						 window_s_locked(), undocked_since_utc, &why);

		start = night_hold_after_save(start, last_night_end_utc, next_alarm_utc,
					      window_s_locked());

		if (now >= start) {
			open_night_locked(now, why);
			changed = true;
		}
	}
	if (night_open) {
		sleeplog_store_epoch(activity);
		if (++night_epochs % BATTERY_EVENT_EPOCHS == 0) {
			sleeplog_store_event(now, NB_EV_BATTERY, pmic_battery_pct());
		}
		tunelog_add(&tune, active, max_step, tunelog_temp_due(&tune) ? temp : NB_TUNE_TEMP_NONE);
	}
	r = (now && night_open) ? smartwake_feed(&sw, now, activity) : SMARTWAKE_NONE;
	if (state == NB_STATE_TRACKING && sw.armed && now + sw.cfg.window_s >= sw.alarm_s) {
		state = NB_STATE_IN_WINDOW;
		if (sw.cfg.window_s) {
			sleeplog_store_event(now, NB_EV_WINDOW_STARTED, alarm_cfg.window_min);
		}
		changed = true;
	}
	if (r == SMARTWAKE_LIGHT_SLEEP) {
		wake_locked(NB_WAKE_LIGHT_SLEEP);
		changed = true;
	} else if (r == SMARTWAKE_DEADLINE) {
		wake_locked(smart_locked() ? NB_WAKE_DEADLINE : NB_WAKE_EXACT);
		changed = true;
	}
	k_mutex_unlock(&lock);
	if (changed) {
		ble_status_changed();
	}
}

/* Battery and dock state: refresh, push to the Battery service, notify Status on a change. */
#define BATTERY_EVERY_EPOCHS 1 /* every 30 s (user, 2026-12-09); Status is notified only on a change */

static void battery_refresh(void)
{
	static uint8_t last_pct = BATTERY_PCT_UNKNOWN;
	static bool last_docked, last_charging;
	uint8_t pct;
	bool docked, charging_now;

	(void)pmic_update();
	pct = pmic_battery_pct();
	docked = pmic_docked();
	charging_now = pmic_charging();
	if (pct <= 100) {
		(void)bt_bas_set_battery_level(pct);
	}
	if (docked != last_docked) {
		charge_led_kick(); /* backup for a missed /PG edge */
		dock_changed(docked);
	}
	if (pct != last_pct || docked != last_docked || charging_now != last_charging) {
		last_pct = pct;
		last_docked = docked;
		last_charging = charging_now;
		ble_status_changed();
	}
}

static struct gpio_callback acc_cb;

static void acc_int1_isr(const struct device *dev, struct gpio_callback *cb, uint32_t pins)
{
	k_sem_give(&fifo_ready);
}

/*
 * Why the band last restarted (device test 2026-12-09: a possible reset while buzzing off the dock).
 * Logged first thing, so it sits at the top of the RTT buffer until the dock's probe reads it, even
 * if the band restarted away from the dock. On the nRF54L a power-on or brown-out sets no bit, so
 * 0 means "power came up" (battery connected, or the supply dipped too low).
 */
static void log_reset_cause(void)
{
	static const struct {
		uint32_t bit;
		const char *name;
	} names[] = {
		{RESET_PIN, "reset pin"},          {RESET_SOFTWARE, "software"},
		{RESET_BROWNOUT, "brown-out"},     {RESET_POR, "power-on"},
		{RESET_WATCHDOG, "watchdog"},      {RESET_DEBUG, "debugger"},
		{RESET_SECURITY, "security"},      {RESET_LOW_POWER_WAKE, "wake from off"},
		{RESET_CPU_LOCKUP, "CPU lockup"},  {RESET_CLOCK, "clock"},
		{RESET_HARDWARE, "hardware"},      {RESET_USER, "user"},
		{RESET_TEMPERATURE, "temperature"},
	};
	uint32_t cause = 0;
	int err = hwinfo_get_reset_cause(&cause);

	if (err) {
		LOG_WRN("Reset cause: not available (%d)", err);
		return;
	}
	if (cause == 0) {
		LOG_WRN("Reset cause: 0x0 (power-on or brown-out)");
	}
	for (size_t i = 0; i < ARRAY_SIZE(names); i++) {
		if (cause & names[i].bit) {
			LOG_WRN("Reset cause: 0x%x includes %s", cause, names[i].name);
		}
	}
	boot_reset_kind = (cause & RESET_PIN)                      ? NB_RESET_PIN
			  : (cause & RESET_SOFTWARE)                 ? NB_RESET_SOFTWARE
			  : (cause & RESET_WATCHDOG)                 ? NB_RESET_WATCHDOG
			  : (cause & RESET_CPU_LOCKUP)               ? NB_RESET_LOCKUP
			  : (cause & RESET_DEBUG)                    ? NB_RESET_DEBUGGER
			  : (cause & ~(RESET_POR | RESET_BROWNOUT)) ? NB_RESET_OTHER
								     : NB_RESET_POWER;
	(void)hwinfo_clear_reset_cause(); /* so the next boot shows only its own cause */
}

int main(void)
{
	static struct accel_sample batch[32];
	int64_t epoch_end_ms;
	int err;

	LOG_INF("NudgeBand firmware %d.%d", FW_MAJOR, FW_MINOR);
	log_reset_cause();

	nb_alarm_cfg_default(&alarm_cfg);
	nb_night_cfg_default(&night_cfg);
	nb_oneoff_cfg_default(&oneoff_cfg);
	err = board_io_init();
	if (err) {
		LOG_ERR("board_io_init failed (%d)", err);
		return 0;
	}
	(void)pmic_init();
	(void)led_init();
	(void)charge_led_init();
	(void)haptics_init();
	err = accel_init();
	(void)ble_init(); /* loads the alarm and night settings */
	clock_keep_restore(boot_reset_kind);
	ble_set_log_ready(atomic_get(&log_unread) != 0); /* loaded from flash by ble_init() */
	dfu_init(); /* after settings are loaded: clock kept over an update restart */
	battery_refresh();

	if (err == 0) {
		gpio_pin_interrupt_configure_dt(&io_acc_int1, GPIO_INT_EDGE_TO_ACTIVE);
		gpio_init_callback(&acc_cb, acc_int1_isr, BIT(io_acc_int1.pin));
		gpio_add_callback_dt(&io_acc_int1, &acc_cb);
		activity_reset(&acc);
		motor_check_init(&mcheck);
	}
	bool accel_ok = err == 0;

	epoch_end_ms = k_uptime_get() + EPOCH_S * 1000;
	uint32_t epochs = 0;
	bool streaming = false;
	bool buzz_prev = false;
	bool motor_in_epoch = false;
	/* Motion sensor on/off (power.h); the epoch it starts in has gaps, so it logs as no data. */
	bool sensor_on = false;
	bool sensor_gap_in_epoch = true;
	struct power_plan plan = {.sensor_on = true, .adv_fast = true, .battery_every_epochs = 1};

	for (;;) {
		/* With the sensor on, its FIFO interrupt wakes us every 2 s (the timeout covers a missed
		 * one). With it off, sleep to the end of the epoch unless something needs us sooner. */
		int64_t wait_ms = sensor_on ? 3000 : MAX(epoch_end_ms - k_uptime_get(), 0);

		(void)k_sem_take(&fifo_ready, K_MSEC(wait_ms));

		if (atomic_cas(&power_changed, 1, 0)) {
			battery_refresh(); /* docked/undocked or charging changed: notify the app */
		}

		bool want = atomic_get(&motion_want) != 0;
		bool busy = haptics_busy();

		/* Work out what may stay on now (cheap: a few comparisons under the lock). */
		{
			struct power_in in = {0};
			int64_t up_s = k_uptime_get() / 1000;
			atomic_val_t flag_s = atomic_get(&flag_up_s);

			k_mutex_lock(&lock, K_FOREVER);
			in.now_utc = band_now_utc();
			in.night_start_utc = night_start_locked(in.now_utc);
			in.night_open = night_open;
			in.ringing = state == NB_STATE_WAKING || state == NB_STATE_WAIT_REPEAT;
			in.around_alarm = in.ringing || state == NB_STATE_IN_WINDOW || state == NB_STATE_DONE;
			k_mutex_unlock(&lock);
			in.buzzing = busy || buzz_prev;
			in.streaming = want;
			in.connected = ble_connected();
			in.docked = pmic_docked();
			in.clock_unknown = !in.now_utc && (alarm_cfg.flags & NB_ALARM_FLAG_ENABLED);
			in.uptime_s = (uint32_t)up_s;
			in.since_undock_s = undock_uptime_s < 0 ? UINT32_MAX : (uint32_t)(up_s - undock_uptime_s);
			if (!time_set) {
				flag_s = flag_s < 0 ? 0 : flag_s; /* clock unset: the time flag is up */
			}
			in.since_flag_s = flag_s < 0 ? UINT32_MAX : (uint32_t)(up_s - flag_s);
			power_plan(&in, &plan);
		}
		ble_set_adv_fast(plan.adv_fast);
		clock_keep_save();

		if (accel_ok && plan.sensor_on != sensor_on) {
			if (plan.sensor_on) {
				if (accel_start() == 0) {
					sensor_on = true;
					streaming = false; /* accel_start sets the normal batch size */
					activity_skip(&acc);
					sensor_gap_in_epoch = true;
					LOG_INF("motion sensor on");
				}
			} else if (accel_stop() == 0) {
				sensor_on = false;
				streaming = false;
				LOG_INF("motion sensor off");
			}
		}
		if (sensor_on && want != streaming) {
			/* Small FIFO batches while streaming (about 4 updates a second), else one per 2 s. */
			if (accel_set_batch(want ? NB_MOTION_MAX_SAMPLES : ACCEL_FIFO_WTM) == 0) {
				streaming = want;
				LOG_INF("motion stream %s", want ? "on" : "off");
			}
		}

		int n = sensor_on ? accel_read_fifo(batch, ARRAY_SIZE(batch)) : 0;

		/*
		 * A batch covers about 2 s: count it as buzz if the motor ran at its start or end.
		 * Buzz samples go to the motor check and are left out of the movement measure, so
		 * the alarm (or a test buzz in the night) doesn't count as the sleeper moving.
		 */
		bool in_buzz = busy || buzz_prev;

		if (n > 0) {
			move_stop_batch(batch, n, busy);
			motor_check_add(&mcheck, batch, (uint32_t)n, in_buzz);
			if (in_buzz) {
				activity_skip(&acc); /* don't count the jump across the buzz either */
				motor_in_epoch = true;
			} else {
				activity_add(&acc, batch, (uint32_t)n);
			}
			if (streaming) {
				ble_motion_send(batch, n);
			}
		}
		if (buzz_prev && !busy) {
			static const char *const verdict[] = {"unknown", "felt", "NOT felt"};

			motor_result = (uint8_t)motor_check_finish(&mcheck);
			LOG_INF("motor check: %s", verdict[motor_result]);
			ble_status_changed();
		}
		buzz_prev = busy;
		/* TODO(TODO.md 3.1): also mark epochs as "no data" while off the wrist (docked is done). */
		while (k_uptime_get() >= epoch_end_ms) {
			int32_t centi;
			uint8_t temp = (sensor_on && accel_read_temp(&centi) == 0) ? tunelog_temp_code(centi)
										 : NB_TUNE_TEMP_NONE;
			uint32_t active = acc.active;
			uint32_t max_step = acc.max_step;
			uint16_t a = activity_end_epoch(&acc);

			/* A buzz shakes the sensor: log the epoch as "no data" (first real night: buzz
			 * epochs showed as 0, which looks like deep stillness). So is an epoch the sensor
			 * was off for, even in part (fw 0.12: it sleeps outside the night). */
			end_of_epoch((motor_in_epoch || sensor_gap_in_epoch || !sensor_on) ? ACTIVITY_NONE : a,
				     active, max_step, temp);
			motor_in_epoch = false;
			sensor_gap_in_epoch = !sensor_on;
			epoch_end_ms += EPOCH_S * 1000;
			bool sync = time_sync_wanted();

			ble_set_time_sync_wanted(sync);
			if (sync) {
				note_flag(true);
			} else if (!atomic_get(&log_unread)) {
				note_flag(false);
			}
			/* Every epoch (30 s) while the app is connected or docked, else every 5 min; until
			 * there is a first reading, every epoch. */
			if (++epochs % plan.battery_every_epochs == 0 ||
			    pmic_battery_pct() == BATTERY_PCT_UNKNOWN) {
				battery_refresh();
			}
		}
	}
	return 0;
}
