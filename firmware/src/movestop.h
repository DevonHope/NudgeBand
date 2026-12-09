/*
 * "Move to stop" (pure C, no Zephyr; host-tested): an optional way to stop a ringing alarm by
 * moving (getting up, walking, exercising) for a set time without a break.
 *
 * Only batches read while the motor is off count: the motor shakes the sensor much like a
 * moving arm. A motor-on batch neither adds nor breaks the run, so in practice the moving time
 * builds up in the pauses between buzzes (the repeat wait). Two still batches in a row (about
 * 4 s) start the count again.
 */
#ifndef NUDGEBAND_MOVESTOP_H
#define NUDGEBAND_MOVESTOP_H

#include <stdbool.h>
#include <stdint.h>

#include "activity.h"

/* Movement (mg per second, |dx|+|dy|+|dz| above the deadband) that counts as "moving". Turning
 * over in bed gives short bursts; walking with the band on the wrist stays well above this. */
#define MOVESTOP_MG_PER_S    1500u
#define MOVESTOP_SAMPLE_MS   80u /* 12.5 Hz */
#define MOVESTOP_STILL_LIMIT 2

struct movestop {
	uint32_t moving_ms;
	uint8_t still_batches;
	bool have_prev;
	struct accel_sample prev;
};

void movestop_reset(struct movestop *m);

/* A batch taken while the motor was running: ignored, and the next batch starts fresh. */
void movestop_skip(struct movestop *m);

/* A batch taken with the motor off. Returns true once moving for target_s without a break. */
bool movestop_feed(struct movestop *m, const struct accel_sample *s, uint32_t n, uint16_t target_s);

#endif
