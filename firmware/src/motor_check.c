#include "motor_check.h"

static uint32_t change(const struct accel_sample *a, const struct accel_sample *b)
{
	int32_t dx = (int32_t)a->x - b->x, dy = (int32_t)a->y - b->y, dz = (int32_t)a->z - b->z;

	return (uint32_t)((dx < 0 ? -dx : dx) + (dy < 0 ? -dy : dy) + (dz < 0 ? -dz : dz));
}

void motor_check_init(struct motor_check *mc)
{
	*mc = (struct motor_check){0};
}

void motor_check_add(struct motor_check *mc, const struct accel_sample *s, uint32_t n, bool buzzing)
{
	if (buzzing && !mc->buzzing) {
		mc->sum = 0;
		mc->n = 0;
		mc->hits = 0;
	}
	mc->buzzing = buzzing;
	for (uint32_t i = 0; i < n; i++) {
		if (mc->have_prev) {
			uint32_t d = change(&s[i], &mc->prev);

			if (buzzing) {
				if (mc->sum < UINT32_MAX - d) {
					mc->sum += d;
					mc->n++;
				}
				if (d >= MOTOR_CHECK_HIT_MG) {
					mc->hits++;
				}
			} else {
				/* Running mean, about the last 16 samples (1.3 s); capped so a big move
				 * fades fast and doesn't hide the next buzz. */
				uint32_t d16 = (d > 1000 ? 1000 : d) * 16;

				mc->base_avg_x16 = mc->base_avg_x16 - mc->base_avg_x16 / 16 + d16 / 16;
			}
		}
		mc->prev = s[i];
		mc->have_prev = true;
	}
}

enum motor_check_result motor_check_finish(struct motor_check *mc)
{
	enum motor_check_result r;

	if (mc->n < MOTOR_CHECK_MIN_SAMPLES) {
		r = MOTOR_CHECK_UNKNOWN;
	} else {
		uint32_t mean = mc->sum / mc->n;
		uint32_t base = mc->base_avg_x16 / 16;

		if (mc->hits >= MOTOR_CHECK_HITS && base < MOTOR_CHECK_BUSY_MG) {
			r = MOTOR_CHECK_FELT;
		} else if (mean >= MOTOR_CHECK_MIN_MG && mean >= MOTOR_CHECK_FACTOR * base) {
			r = MOTOR_CHECK_FELT;
		} else if (base >= MOTOR_CHECK_MIN_MG) {
			r = MOTOR_CHECK_UNKNOWN; /* the wrist was moving too much to tell */
		} else {
			r = MOTOR_CHECK_NOT_FELT;
		}
	}
	mc->sum = 0;
	mc->n = 0;
	mc->hits = 0;
	mc->buzzing = false;
	return r;
}
