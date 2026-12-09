#include "movestop.h"

#include <stdlib.h>

void movestop_reset(struct movestop *m)
{
	m->moving_ms = 0;
	m->still_windows = 0;
	m->have_prev = false;
	m->win_sum = 0;
	m->win_steps = 0;
	m->last_rate = 0;
}

void movestop_skip(struct movestop *m)
{
	/* Drop the partial window and don't measure across the motor-on gap. */
	m->have_prev = false;
	m->win_sum = 0;
	m->win_steps = 0;
}

static enum movestop_event judge(struct movestop *m)
{
	enum movestop_event ev;

	m->last_rate = m->win_sum * 1000u / (m->win_steps * MOVESTOP_SAMPLE_MS);
	if (m->last_rate >= MOVESTOP_MG_PER_S) {
		m->moving_ms += m->win_steps * MOVESTOP_SAMPLE_MS;
		m->still_windows = 0;
		ev = MOVESTOP_MOVING;
	} else if (++m->still_windows >= MOVESTOP_STILL_LIMIT) {
		ev = m->moving_ms ? MOVESTOP_RESET : MOVESTOP_STILL;
		m->moving_ms = 0;
	} else {
		ev = MOVESTOP_STILL;
	}
	m->win_sum = 0;
	m->win_steps = 0;
	return ev;
}

enum movestop_event movestop_feed(struct movestop *m, const struct accel_sample *s, uint32_t n,
				  uint16_t target_s)
{
	enum movestop_event out = MOVESTOP_NONE;

	for (uint32_t i = 0; i < n; i++) {
		if (m->have_prev) {
			uint32_t d = (uint32_t)abs(s[i].x - m->prev.x) + (uint32_t)abs(s[i].y - m->prev.y) +
				     (uint32_t)abs(s[i].z - m->prev.z);

			m->win_sum += d > ACTIVITY_DEADBAND_MG ? d - ACTIVITY_DEADBAND_MG : 0;
			m->win_steps++;
		}
		m->prev = s[i];
		m->have_prev = true;
		if (m->win_steps >= MOVESTOP_WINDOW) {
			enum movestop_event ev = judge(m);

			if (out != MOVESTOP_RESET) {
				out = ev; /* a reset in this call is worth logging over later windows */
			}
			if (target_s != 0 && m->moving_ms >= (uint32_t)target_s * 1000u) {
				return MOVESTOP_DONE;
			}
		}
	}
	return out;
}
