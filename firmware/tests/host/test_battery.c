/* Battery level from VBMON (src/battery.c). */
#include "battery.h"
#include "test.h"

void test_battery(void)
{
	/* VBATREG */
	CHECK(battery_vbreg_to_mv(0x78) == 4200); /* BQ25125 default */
	CHECK(battery_vbreg_to_mv(0x96) == 4350);

	/* Datasheet example: range 10, threshold 011 = 84-86 % of VBATREG. */
	uint8_t r84 = (0x2 << 5) | (0x3 << 2);
	CHECK(battery_vbmon_to_mv(r84, 4200) == 4200u * 85u / 100u);
	/* Range 11, threshold 111 = 98-100 %: about 4.16 V. */
	CHECK(battery_vbmon_to_mv((0x3 << 5) | (0x7 << 2), 4200) == 4158);
	/* VBMON_READ bit and unused bits are ignored. */
	CHECK(battery_vbmon_to_mv(0x80 | r84 | 0x3, 4200) == battery_vbmon_to_mv(r84, 4200));
	/* Empty reading in a high range: unknown. Lowest range: empty cell. */
	CHECK(battery_vbmon_to_mv(0x3 << 5, 4200) == 0);
	CHECK(battery_vbmon_to_mv(0x00, 4200) == 2520);

	/* Voltage to percent: monotonic, clamped, never above 100 (the old firmware sent 0xFF). */
	CHECK(battery_mv_to_pct(0) == 0);
	CHECK(battery_mv_to_pct(3300) == 0);
	CHECK(battery_mv_to_pct(4180) == 100);
	CHECK(battery_mv_to_pct(4350) == 100);
	CHECK(battery_mv_to_pct(3800) == 52);
	uint8_t prev = 0;
	for (uint16_t mv = 3000; mv <= 4400; mv += 5) {
		uint8_t p = battery_mv_to_pct(mv);

		CHECK(p >= prev && p <= 100);
		prev = p;
	}
	for (int reg = 0; reg < 256; reg++) {
		uint16_t mv = battery_vbmon_to_mv((uint8_t)reg, 4200);

		CHECK(mv == 0 || (mv >= 2520 && mv <= 4200));
	}

	/* Refresh plan: on battery always read; docked full = 100 %; docked first reading too. */
	CHECK(battery_plan(false, 1, true) == BATTERY_READ_VBMON);
	CHECK(battery_plan(false, -1, false) == BATTERY_READ_VBMON);
	CHECK(battery_plan(true, 2, false) == BATTERY_FULL);
	CHECK(battery_plan(true, 2, true) == BATTERY_FULL);
	CHECK(battery_plan(true, 1, false) == BATTERY_READ_VBMON);
	CHECK(battery_plan(true, 0, false) == BATTERY_READ_VBMON);
	CHECK(battery_plan(true, 1, true) == BATTERY_READ_VBMON); /* track the charge */
	CHECK(battery_plan(true, 0, true) == BATTERY_READ_VBMON);
	CHECK(battery_plan(true, -1, true) == BATTERY_KEEP);
	CHECK(battery_plan(true, -1, false) == BATTERY_READ_VBMON);

	/* Smooth estimate: first reading = middle of its range. */
	struct battery_est e = {0};

	CHECK(battery_est_update(&e, 8, 18, false, 0) == 13);

	/* Charging 30 mA into 60 mAh = 50 %/h: about 0.4 % per 30 s reading, never a 10 % jump,
	 * even as VBMON steps through 18, 36, 56 % ranges. */
	uint8_t last = 13, biggest_step = 0;

	for (int i = 1; i <= 240; i++) { /* 2 h of 30 s readings */
		uint8_t lo = i < 40 ? 8 : (i < 100 ? 18 : (i < 160 ? 36 : 56));
		uint8_t hi = i < 40 ? 18 : (i < 100 ? 36 : (i < 160 ? 56 : 99));
		uint8_t p = battery_est_update(&e, lo, hi, true, 30);

		CHECK(p >= last); /* never down while charging */
		if (p - last > biggest_step) {
			biggest_step = (uint8_t)(p - last);
		}
		last = p;
	}
	CHECK(biggest_step <= 2);
	CHECK(last > 60 && last <= 99); /* 100 % only from the charger's done flag */
	CHECK(battery_est_full(&e) == 100);

	/* Off the dock: reading range 80-92: comes down 1 % per reading, never up. */
	uint8_t q = 100;

	for (int i = 0; i < 20; i++) {
		uint8_t p = battery_est_update(&e, 80, 92, false, 30);

		CHECK(p <= q && q - p <= 1);
		q = p;
	}
	CHECK(q == 92);
	/* On battery a higher reading (jitter) doesn't push it up. */
	CHECK(battery_est_update(&e, 95, 99, false, 30) == 92);
}
