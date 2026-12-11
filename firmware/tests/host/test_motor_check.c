/* Motor self-check (src/motor_check.c). */
#include "motor_check.h"
#include "test.h"

static void feed(struct motor_check *mc, int count, int jitter, bool buzzing)
{
	struct accel_sample s;

	for (int i = 0; i < count; i++) {
		s.x = (int16_t)((i & 1) ? jitter : 0);
		s.y = 0;
		s.z = 1000;
		motor_check_add(mc, &s, 1, buzzing);
	}
}

void test_motor_check(void)
{
	struct motor_check mc;

	/* Quiet wrist, then a buzz with 60 mg jitter: felt. */
	motor_check_init(&mc);
	feed(&mc, 40, 2, false);
	feed(&mc, 25, 60, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_FELT);

	/* Buzz commanded but the sensor stays quiet: not felt. */
	feed(&mc, 40, 2, false);
	feed(&mc, 25, 3, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_NOT_FELT);

	/* Too short to tell. */
	feed(&mc, 40, 2, false);
	feed(&mc, 3, 60, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_UNKNOWN);

	/* Busy baseline (moving arm, 40 mg): a 60 mg buzz can't be told apart: unknown, no alarm. */
	feed(&mc, 60, 40, false);
	feed(&mc, 25, 60, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_UNKNOWN);

	/* Strong buzz over the same busy baseline: felt. */
	feed(&mc, 60, 40, false);
	feed(&mc, 25, 200, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_FELT);

	/* Measured shape: long ramp invisible (15 mg), then 2 s at full drive (1500 mg). The mean
	 * alone might miss it after a 60 s ramp; the hits catch it. */
	feed(&mc, 40, 15, false);
	feed(&mc, 750, 15, true);
	feed(&mc, 25, 1500, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_FELT);

	/* Weak buzz that never reaches full drive, on a quiet wrist: not felt. */
	feed(&mc, 40, 15, false);
	feed(&mc, 100, 20, true);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_NOT_FELT);

	/* No buzz at all. */
	motor_check_init(&mc);
	CHECK(motor_check_finish(&mc) == MOTOR_CHECK_UNKNOWN);
}
