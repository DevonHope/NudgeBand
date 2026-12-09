#include "movestop.h"

#include <stdlib.h>

void movestop_reset(struct movestop *m)
{
	m->moving_ms = 0;
	m->still_batches = 0;
	m->have_prev = false;
}

void movestop_skip(struct movestop *m)
{
	m->have_prev = false; /* don't measure across the motor-on gap */
}

bool movestop_feed(struct movestop *m, const struct accel_sample *s, uint32_t n, uint16_t target_s)
{
	uint32_t sum = 0;
	uint32_t steps = 0;

	for (uint32_t i = 0; i < n; i++) {
		if (m->have_prev) {
			uint32_t d = (uint32_t)abs(s[i].x - m->prev.x) + (uint32_t)abs(s[i].y - m->prev.y) +
				     (uint32_t)abs(s[i].z - m->prev.z);

			sum += d > ACTIVITY_DEADBAND_MG ? d - ACTIVITY_DEADBAND_MG : 0;
			steps++;
		}
		m->prev = s[i];
		m->have_prev = true;
	}
	if (steps == 0) {
		return false;
	}
	/* mg per second over this batch */
	if ((uint64_t)sum * 1000u >= (uint64_t)MOVESTOP_MG_PER_S * steps * MOVESTOP_SAMPLE_MS) {
		m->moving_ms += steps * MOVESTOP_SAMPLE_MS;
		m->still_batches = 0;
	} else if (++m->still_batches >= MOVESTOP_STILL_LIMIT) {
		m->moving_ms = 0;
	}
	return target_s != 0 && m->moving_ms >= (uint32_t)target_s * 1000u;
}
