/*
 * One night of the sleep log, and how it is sent to the app (pure C, no Zephyr; host-tested).
 *
 * A night is the 30 s activity values from the night start (see night.h) to the end of the alarm,
 * plus events (night started, wake window, woke, dismissed, docked, undocked). The band keeps the
 * last SLEEPLOG_NIGHTS nights in flash (sleeplog_store.c); the app downloads them with LOG_READ
 * (docs/ble-protocol.md, Sleep log) and keeps its own copy.
 */
#ifndef NUDGEBAND_SLEEPLOG_H
#define NUDGEBAND_SLEEPLOG_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "protocol.h"

#define SLEEPLOG_NIGHTS     7
#define SLEEPLOG_MAX_EPOCHS 1440 /* 12 h of 30 s epochs */
#define SLEEPLOG_MAX_EVENTS 16
#define SLEEPLOG_EPOCH_S    30

struct sleeplog_event {
	uint32_t utc;
	uint8_t code; /* enum nb_log_event_code */
	uint8_t arg;
};

struct sleeplog_night {
	uint32_t start_utc; /* end of the first epoch minus 30 s; 0 = empty */
	uint16_t n;
	uint8_t n_events;
	uint16_t epochs[SLEEPLOG_MAX_EPOCHS];
	struct sleeplog_event events[SLEEPLOG_MAX_EVENTS];
};

void sleeplog_begin(struct sleeplog_night *night, uint32_t start_utc);

/* Adds one epoch; false once the night is full. */
bool sleeplog_add_epoch(struct sleeplog_night *night, uint16_t activity);

/* Adds an event; when full, the last slot is overwritten so the final wake is never lost. */
void sleeplog_add_event(struct sleeplog_night *night, uint32_t utc, uint8_t code, uint8_t arg);

/* UTC at which epoch i starts. */
static inline uint32_t sleeplog_epoch_utc(const struct sleeplog_night *night, uint16_t i)
{
	return night->start_utc + (uint32_t)i * SLEEPLOG_EPOCH_S;
}

/*
 * Streaming: call with *cursor = 0 for a night, then again while it returns > 0. Each call writes
 * the next DATA or EVENT notification into out (at least mtu - 3 bytes) and returns its length.
 * Returns 0 when the night is done. seq is the packet's sequence number.
 */
size_t sleeplog_next_packet(const struct sleeplog_night *night, uint16_t mtu, uint32_t *cursor,
			    uint16_t seq, uint8_t *out);

/* The END notification after the last night. */
size_t sleeplog_end_packet(uint16_t seq, uint16_t packets_before, uint8_t *out);

#endif
