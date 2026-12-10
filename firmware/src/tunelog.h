/*
 * Tuning detail for the latest night (pure C, no Zephyr; host-tested). Added after the first real
 * night (2026-12-09/10): to tune the smart wake and detect "off the wrist", the app needs more than
 * the activity sum. Per 30 s epoch it keeps how many sample steps were above the deadband, the
 * largest single step, and the skin-side temperature every TUNELOG_TEMP_EVERY epochs.
 *
 * Kept in RAM for the latest night only (a reset loses it); the app downloads it with the night,
 * about an hour after the alarm (LOG_READ flags bit 0).
 */
#ifndef NUDGEBAND_TUNELOG_H
#define NUDGEBAND_TUNELOG_H

#include <stddef.h>
#include <stdint.h>

#include "protocol.h"

#define TUNELOG_MAX_EPOCHS 1440
#define TUNELOG_TEMP_EVERY 10 /* 5 min */

struct tunelog_epoch {
	uint8_t active;   /* sample steps above the deadband, capped at 255 */
	uint8_t max_step; /* largest step / 16 mg, capped at 255 */
	uint8_t temp;     /* NB_TUNE_TEMP_NONE or (C - 10) x 4 */
};

struct tunelog {
	uint32_t start_utc; /* 0 = empty */
	uint16_t n;
	struct tunelog_epoch e[TUNELOG_MAX_EPOCHS];
};

void tunelog_begin(struct tunelog *t, uint32_t start_utc);
void tunelog_add(struct tunelog *t, uint32_t active, uint32_t max_step_mg, uint8_t temp);

/* Temperature in 1/100 C to the stored byte. */
uint8_t tunelog_temp_code(int32_t centi_c);

/* True for the epochs that should carry a temperature reading. */
static inline int tunelog_temp_due(const struct tunelog *t)
{
	return t->n % TUNELOG_TEMP_EVERY == 0;
}

/*
 * Streaming like sleeplog_next_packet: cursor 0 gives the TUNE_CFG packet, then TUNE_DATA packets.
 * Returns 0 when done (or when there is no night).
 */
size_t tunelog_next_packet(const struct tunelog *t, uint16_t mtu, uint32_t *cursor, uint16_t seq,
			   uint16_t odr_x10, uint8_t range_g, uint8_t mode, uint8_t deadband,
			   uint8_t *out);

#endif
