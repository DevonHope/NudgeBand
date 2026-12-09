#include "sleeplog.h"

#include <string.h>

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

void sleeplog_begin(struct sleeplog_night *night, uint32_t start_utc)
{
	night->start_utc = start_utc;
	night->n = 0;
	night->n_events = 0;
}

bool sleeplog_add_epoch(struct sleeplog_night *night, uint16_t activity)
{
	if (night->n >= SLEEPLOG_MAX_EPOCHS) {
		return false;
	}
	night->epochs[night->n++] = activity;
	return true;
}

void sleeplog_add_event(struct sleeplog_night *night, uint32_t utc, uint8_t code, uint8_t arg)
{
	uint8_t i = night->n_events < SLEEPLOG_MAX_EVENTS ? night->n_events++ : SLEEPLOG_MAX_EVENTS - 1;

	night->events[i].utc = utc;
	night->events[i].code = code;
	night->events[i].arg = arg;
}

/* cursor: epochs first (index into epochs), then events (n + event index). */
size_t sleeplog_next_packet(const struct sleeplog_night *night, uint16_t mtu, uint32_t *cursor,
			    uint16_t seq, uint8_t *out)
{
	uint32_t c = *cursor;

	if (c < night->n) {
		uint8_t per = nb_log_epochs_per_packet(mtu);
		uint32_t left = night->n - c;
		uint8_t k = left < per ? (uint8_t)left : per;

		out[0] = NB_LOG_DATA;
		put16(&out[1], seq);
		put32(&out[3], sleeplog_epoch_utc(night, (uint16_t)c));
		out[7] = SLEEPLOG_EPOCH_S;
		out[8] = k;
		for (uint8_t j = 0; j < k; j++) {
			put16(&out[9 + 2 * j], night->epochs[c + j]);
		}
		*cursor = c + k;
		return sizeof(struct nb_log_data_hdr) + 2u * k;
	}
	if (c - night->n < night->n_events) {
		const struct sleeplog_event *e = &night->events[c - night->n];

		out[0] = NB_LOG_EVENT;
		put16(&out[1], seq);
		put32(&out[3], e->utc);
		out[7] = e->code;
		out[8] = e->arg;
		*cursor = c + 1;
		return sizeof(struct nb_log_event);
	}
	return 0;
}

size_t sleeplog_end_packet(uint16_t seq, uint16_t packets_before, uint8_t *out)
{
	out[0] = NB_LOG_END;
	put16(&out[1], seq);
	put16(&out[3], packets_before);
	return sizeof(struct nb_log_end);
}
