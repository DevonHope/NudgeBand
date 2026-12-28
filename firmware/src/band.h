/* The band's shared state and the actions the Bluetooth service can ask for (main.c). */
#ifndef NUDGEBAND_BAND_H
#define NUDGEBAND_BAND_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "dfu_guard.h"
#include "protocol.h"

#define FW_MAJOR 0
#define FW_MINOR 13 /* keep firmware/VERSION in step (dfu.c checks) */

/* UTC now, or 0 if the phone has not set the time since power-up. */
uint32_t band_now_utc(void);

void band_set_time(const struct nb_time *t);
void band_get_time(struct nb_time *t);

void band_get_alarm(struct nb_alarm_cfg *cfg);
void band_set_alarm(const struct nb_alarm_cfg *cfg); /* already validated */

/* One-off alarm (fw 0.11): replaces the regular alarm on its date (kept in flash). */
void band_get_oneoff(struct nb_oneoff_cfg *cfg);
void band_set_oneoff(const struct nb_oneoff_cfg *cfg); /* already validated */

void band_get_status(struct nb_status *st);

/* Night settings: when tonight's tracking starts (kept in flash). */
void band_get_night(struct nb_night_cfg *cfg);
void band_set_night(const struct nb_night_cfg *cfg); /* already validated */

/* LOG_CLEAR: forget every stored night. */
void band_log_clear(void);

/* A LOG_READ sent everything it was asked for (log thread): the phone has the saved nights. */
void band_log_read_done(void);

/* Tuning detail of the latest night, streamed like the log (see tunelog.h). */
size_t band_tune_next_packet(uint16_t mtu, uint32_t *cursor, uint16_t seq, uint8_t *out);

enum nb_cp_result band_test_buzz(uint8_t intensity, uint8_t seconds);
void band_stop_buzz(void);
void band_dismiss(void);
void band_identify(void);

/* Debug: run the whole alarm wake-up (ramp, buzz, repeats until dismissed) after delay_s. */
enum nb_cp_result band_test_alarm(uint8_t delay_s);

/* Debug: the app wants live motion samples (Motion characteristic notifications on/off). */
void band_motion_stream(bool on);

/* What the Bluetooth update rules need to know (dfu_guard.h), from any thread. */
void band_dfu_guard_in(struct dfu_guard_in *in);

/* Dock or charge state changed: refresh battery + Status soon (from any thread). */
void band_power_changed(void);

/* No clock (never set, or lost in a power loss) while an alarm is on: the alarm can't ring. */
bool band_clock_unknown(void);

#endif
