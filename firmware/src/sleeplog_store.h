/*
 * The last SLEEPLOG_NIGHTS nights, kept in flash (settings keys under "nblog", RRAM via ZMS), so
 * a reset or a few nights without the phone lose nothing. See sleeplog.h for what a night holds.
 *
 * Flash layout: "nblog/next" = slot for the next night (u8); per slot s (0-6):
 * "nblog/s/h" = header (u32 start UTC, u16 epochs, u8 events, then events of 6 bytes each),
 * "nblog/s/cK" = epochs K*CHUNK ... (K+1)*CHUNK-1 as u16. A chunk is written when it fills
 * (every 2 h) and when the night ends or the app reads the log, so a reset mid-night loses at
 * most the epochs since the last write.
 */
#ifndef NUDGEBAND_SLEEPLOG_STORE_H
#define NUDGEBAND_SLEEPLOG_STORE_H

#include <stdbool.h>
#include <stdint.h>

#include "sleeplog.h"

/* Starts a new night in the oldest slot (its old night is deleted). */
void sleeplog_store_begin(uint32_t start_utc);
/* Adds the next epoch of the open night (ignored if no night is open). */
void sleeplog_store_epoch(uint16_t activity);
/* Adds an event to the open night (ignored if no night is open). */
void sleeplog_store_event(uint32_t utc, uint8_t code, uint8_t arg);
/* Writes what is left and closes the night. */
void sleeplog_store_end(void);
bool sleeplog_store_is_open(void);

/* Epochs held, all nights together (Status "stored log epochs"). */
uint16_t sleeplog_store_epochs(void);

/* Deletes every stored night; an open night starts again empty from start_utc. */
void sleeplog_store_clear(uint32_t start_utc);

/*
 * Calls fn for each stored night that has epochs or events at or after from_utc, oldest first
 * (the open night last). The night passed to fn is a copy, valid only during the call. Must not be
 * called from two threads at once. Returns the number of nights passed.
 */
int sleeplog_store_for_each(uint32_t from_utc, void (*fn)(const struct sleeplog_night *, void *),
			    void *ctx);

#endif
