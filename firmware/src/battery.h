/*
 * Battery level from the BQ25125's VBMON reading (hardware-independent, host-tested).
 * VBMON gives the battery voltage as a fraction of VBATREG in 2 % steps from 60 % to 100 %.
 */
#ifndef NUDGEBAND_BATTERY_H
#define NUDGEBAND_BATTERY_H

#include <stdbool.h>
#include <stdint.h>

#define BATTERY_PCT_UNKNOWN 0xFF

/* Battery voltage in mV from VBMON register 0x0A and VBATREG (mV); 0 if the reading is empty. */
uint16_t battery_vbmon_to_mv(uint8_t vbmon_reg, uint16_t vbatreg_mv);

/* VBATREG in mV from register 0x05 (3.6 V + 10 mV per step in bits 7:1). */
uint16_t battery_vbreg_to_mv(uint8_t reg05);

/* Rough state of charge (0-100) of a 4.2 V LiPo cell at rest. */
uint8_t battery_mv_to_pct(uint16_t mv);

/* What a battery refresh should do (see battery_plan). */
enum battery_action {
	BATTERY_KEEP,       /* keep the last reading */
	BATTERY_READ_VBMON, /* take a VBMON reading */
	BATTERY_FULL,       /* charge done: report 100 % */
};

/*
 * Choose the battery refresh action. stat is the charger STAT field (0 ready, 1 charging, 2 done,
 * 3 fault) or -1 if the charger didn't answer.
 * - On battery: always read VBMON.
 * - Docked and charge done: the cell is full.
 * - Docked with no reading yet (e.g. the band booted on the dock): read VBMON anyway. While
 *   charging it reads a little high, but a rough level beats "unknown" for hours on the dock.
 * - Otherwise docked: keep the last reading (it was taken off the dock).
 */
enum battery_action battery_plan(bool docked, int stat, bool have_reading);

#endif
