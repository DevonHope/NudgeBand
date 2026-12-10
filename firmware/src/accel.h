/* LIS2DW12 motion sensor: low-power sampling into its FIFO, read in batches. */
#ifndef NUDGEBAND_ACCEL_H
#define NUDGEBAND_ACCEL_H

#include <stdint.h>

#include "activity.h"

#define ACCEL_ODR_HZ   12.5
#define ACCEL_FIFO_WTM 25 /* samples per batch: one wake every 2 s */

int accel_init(void);

/* Start sampling; INT1 fires each time ACCEL_FIFO_WTM samples are waiting. */
int accel_start(void);
int accel_stop(void);

/* Samples per FIFO interrupt: ACCEL_FIFO_WTM normally, a few while the app streams motion. */
int accel_set_batch(uint8_t samples);

/* Read every sample in the FIFO (up to max), in mg. Returns the count or a negative error. */
int accel_read_fifo(struct accel_sample *out, int max);

/* Sensor temperature in 1/100 C (the band's back sits on the skin, so this follows it slowly). */
int accel_read_temp(int32_t *centi_c);

#endif
