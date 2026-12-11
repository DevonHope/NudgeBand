/*
 * "Move to stop" (pure C, no Zephyr; host-tested): an optional way to stop a ringing alarm by
 * moving (getting up, walking, exercising) for a set time.
 *
 * Movement is judged in windows of MOVESTOP_WINDOW samples (2 s at 12.5 Hz), whatever size the
 * FIFO batches are (3 samples while the app streams motion, 25 otherwise). Only samples read while
 * the motor is off count: the motor shakes the sensor much like a moving arm. Motor-on time
 * neither adds nor breaks the run, so walking through a buzz carries the count on into the next
 * pause. Low windows add nothing but are forgiven: walking dips below the threshold every few
 * seconds (second device test: 186, 118, 749, 818, 670, 2743 mg/s). Only three low windows in a
 * row (about 6 s standing still) start the count again.
 */
#ifndef NUDGEBAND_MOVESTOP_H
#define NUDGEBAND_MOVESTOP_H

#include <stdbool.h>
#include <stdint.h>

#include "activity.h"

/* Movement (mg per second, |dx|+|dy|+|dz| above the deadband) that counts as "moving". Device
 * tests (2026-12-09): 1500 never triggered while walking, 700 caught only about half of the
 * walking windows. Turning over in bed gives short bursts, which can't add up to the time needed. */
#define MOVESTOP_MG_PER_S    400u
#define MOVESTOP_SAMPLE_MS   80u /* 12.5 Hz */
#define MOVESTOP_WINDOW      25u /* samples per judgement: 2 s */
#define MOVESTOP_STILL_LIMIT 3 /* low windows in a row that restart the count */

enum movestop_event {
	MOVESTOP_NONE = 0,
	MOVESTOP_MOVING,  /* a moving window was added */
	MOVESTOP_STILL,   /* a low window (forgiven unless STILL_LIMIT in a row) */
	MOVESTOP_RESET,   /* still too long: the count started again */
	MOVESTOP_DONE,    /* moved for the target time: stop the alarm */
};

struct movestop {
	uint32_t moving_ms;
	uint8_t still_windows;
	bool have_prev;
	struct accel_sample prev;
	uint32_t win_sum;   /* mg above deadband in the current window */
	uint32_t win_steps; /* sample-to-sample steps in the current window */
	uint32_t last_rate; /* mg/s of the last judged window (for logs) */
};

void movestop_reset(struct movestop *m);

/* Samples taken while the motor was running: ignored; the next samples start a fresh window. */
void movestop_skip(struct movestop *m);

/*
 * Samples taken with the motor off. Returns the most important thing that happened (DONE once
 * moving for target_s in total without a reset; target_s 0 = feature off, never DONE).
 */
enum movestop_event movestop_feed(struct movestop *m, const struct accel_sample *s, uint32_t n,
				  uint16_t target_s);

#endif
