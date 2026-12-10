#include "tunelog.h"


static void put16(uint8_t *p, uint16_t v)
{
	p[0] = (uint8_t)v;
	p[1] = (uint8_t)(v >> 8);
}

static void put32(uint8_t *p, uint32_t v)
{
	put16(p, (uint16_t)v);
	put16(p + 2, (uint16_t)(v >> 16));
}

void tunelog_begin(struct tunelog *t, uint32_t start_utc)
{
	t->start_utc = start_utc;
	t->n = 0;
}

void tunelog_add(struct tunelog *t, uint32_t active, uint32_t max_step_mg, uint8_t temp)
{
	if (!t->start_utc || t->n >= TUNELOG_MAX_EPOCHS) {
		return;
	}
	t->e[t->n].active = active > 255u ? 255u : (uint8_t)active;
	max_step_mg /= 16u;
	t->e[t->n].max_step = max_step_mg > 255u ? 255u : (uint8_t)max_step_mg;
	t->e[t->n].temp = temp;
	t->n++;
}

uint8_t tunelog_temp_code(int32_t centi_c)
{
	int32_t q = (centi_c - 1000) / 25; /* 0.25 C steps from 10 C */

	if (q < 0) {
		return 0;
	}
	return q > 0xFE ? 0xFE : (uint8_t)q;
}

size_t tunelog_next_packet(const struct tunelog *t, uint16_t mtu, uint32_t *cursor, uint16_t seq,
			   uint16_t odr_x10, uint8_t range_g, uint8_t mode, uint8_t deadband,
			   uint8_t *out)
{
	uint32_t c = *cursor;

	if (!t->start_utc || t->n == 0) {
		return 0;
	}
	if (c == 0) {
		out[0] = NB_LOG_TUNE_CFG;
		put16(&out[1], seq);
		put32(&out[3], t->start_utc);
		put16(&out[7], odr_x10);
		out[9] = range_g;
		out[10] = mode;
		out[11] = deadband;
		out[12] = TUNELOG_TEMP_EVERY;
		*cursor = 1;
		return sizeof(struct nb_log_tune_cfg);
	}
	c -= 1; /* epochs sent so far */
	if (c >= t->n) {
		return 0;
	}
	uint32_t per = (mtu - 3u - sizeof(struct nb_log_tune_hdr)) / 3u;
	uint32_t left = t->n - c;
	uint8_t k = (uint8_t)(left < per ? left : (per > 255u ? 255u : per));

	out[0] = NB_LOG_TUNE_DATA;
	put16(&out[1], seq);
	put32(&out[3], t->start_utc + c * 30u);
	out[7] = k;
	for (uint8_t j = 0; j < k; j++) {
		out[8 + 3 * j] = t->e[c + j].active;
		out[9 + 3 * j] = t->e[c + j].max_step;
		out[10 + 3 * j] = t->e[c + j].temp;
	}
	*cursor = c + k + 1;
	return sizeof(struct nb_log_tune_hdr) + 3u * k;
}
