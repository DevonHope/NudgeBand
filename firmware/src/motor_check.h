/*
 * Motor self-check from the motion sensor. The motor (about 235 Hz) shows up at 12.5 Hz as
 * extra jitter between samples (seen on fw 0.9, 2026-12-09). Compare the mean sample-to-sample
 * change during a buzz with the quiet baseline just before it: clearly higher = the motor ran.
 * Measured 2026-12-09 (band flat on the dock, drive 230): quiet 12-19 mg per sample, full drive
 * 1180-2189 mg, but a ramp below ~70 % is invisible at 12.5 Hz. So big single changes ("hits",
 * 200 mg+) decide, which works however long the ramp is; the mean rule is a fallback.
 */
#ifndef NUDGEBAND_MOTOR_CHECK_H
#define NUDGEBAND_MOTOR_CHECK_H

#include <stdbool.h>
#include <stdint.h>

#include "activity.h"

enum motor_check_result {
	MOTOR_CHECK_UNKNOWN = 0,   /* no buzz yet, or too short to tell */
	MOTOR_CHECK_FELT = 1,      /* the sensor saw the buzz */
	MOTOR_CHECK_NOT_FELT = 2,  /* buzzed but the sensor saw nothing: motor or driver problem */
};

#define MOTOR_CHECK_MIN_SAMPLES 6   /* about 0.5 s of buzz at 12.5 Hz */
#define MOTOR_CHECK_MIN_MG      30  /* mean change per sample that counts as vibration */
#define MOTOR_CHECK_FACTOR      3   /* ... and at least this many times the quiet baseline */
#define MOTOR_CHECK_HIT_MG      200 /* one sample-to-sample change this big = motor at full drive */
#define MOTOR_CHECK_HITS        3   /* hits needed in one buzz */
#define MOTOR_CHECK_BUSY_MG     100 /* baseline above this: the wrist moved too much to trust hits */

struct motor_check {
	struct accel_sample prev;
	bool have_prev;
	bool buzzing;
	uint32_t base_avg_x16; /* running mean change while quiet, x16 */
	uint32_t sum;          /* during the current buzz */
	uint32_t n;
	uint32_t hits;         /* changes of MOTOR_CHECK_HIT_MG or more during the buzz */
};

void motor_check_init(struct motor_check *mc);

/* Feed every sample batch; buzzing = the motor was driven for this batch. */
void motor_check_add(struct motor_check *mc, const struct accel_sample *s, uint32_t n, bool buzzing);

/* Call when a buzz ends: the verdict for that buzz. */
enum motor_check_result motor_check_finish(struct motor_check *mc);

#endif
