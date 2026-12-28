/* Bluetooth update rules (src/dfu_guard.c). */
#include <string.h>

#include "dfu_guard.h"
#include "protocol.h"
#include "test.h"

#define NOW 1767225600u /* 2026-01-01 00:00 UTC */

static struct dfu_guard_in ok_in(void)
{
	struct dfu_guard_in in = {
		.state = NB_STATE_WAIT_NIGHT,
		.night_open = false,
		.docked = false,
		.battery_pct = 80,
		.now_utc = NOW,
		.window_utc = NOW + 10u * 3600u,
	};
	return in;
}

static void test_guard_states(void)
{
	struct dfu_guard_in in = ok_in();

	CHECK(dfu_guard(&in) == DFU_ALLOWED);
	in.state = NB_STATE_IDLE;
	in.window_utc = 0;
	CHECK(dfu_guard(&in) == DFU_ALLOWED);

	static const uint8_t busy[] = {NB_STATE_TRACKING, NB_STATE_IN_WINDOW, NB_STATE_WAKING,
				       NB_STATE_WAIT_REPEAT, NB_STATE_DONE};
	for (unsigned i = 0; i < sizeof(busy); i++) {
		in = ok_in();
		in.state = busy[i];
		CHECK(dfu_guard(&in) == DFU_BLOCK_ALARM_BUSY);
		in.docked = true; /* the dock doesn't make a ringing alarm safe to interrupt */
		CHECK(dfu_guard(&in) == DFU_BLOCK_ALARM_BUSY);
	}
	in = ok_in();
	in.night_open = true;
	CHECK(dfu_guard(&in) == DFU_BLOCK_ALARM_BUSY);
}

static void test_guard_alarm_margin(void)
{
	struct dfu_guard_in in = ok_in();

	in.window_utc = NOW + DFU_ALARM_MARGIN_S + 1;
	CHECK(dfu_guard(&in) == DFU_ALLOWED);
	in.window_utc = NOW + DFU_ALARM_MARGIN_S;
	CHECK(dfu_guard(&in) == DFU_BLOCK_NEAR_ALARM);
	in.window_utc = NOW + 60;
	CHECK(dfu_guard(&in) == DFU_BLOCK_NEAR_ALARM);
	in.docked = true;
	CHECK(dfu_guard(&in) == DFU_BLOCK_NEAR_ALARM);
	/* Clock unknown: the alarm can't ring before the phone sets it, nothing to protect. */
	in.now_utc = 0;
	CHECK(dfu_guard(&in) == DFU_ALLOWED);
}

static void test_guard_battery(void)
{
	struct dfu_guard_in in = ok_in();

	in.battery_pct = DFU_MIN_BATTERY_PCT;
	CHECK(dfu_guard(&in) == DFU_ALLOWED);
	in.battery_pct = DFU_MIN_BATTERY_PCT - 1;
	CHECK(dfu_guard(&in) == DFU_BLOCK_LOW_BATTERY);
	in.battery_pct = 0xFF; /* not measured yet */
	CHECK(dfu_guard(&in) == DFU_BLOCK_LOW_BATTERY);
	in.docked = true; /* charging: fine */
	CHECK(dfu_guard(&in) == DFU_ALLOWED);
	in.battery_pct = 5;
	CHECK(dfu_guard(&in) == DFU_ALLOWED);
}

static void test_guard_version(void)
{
	struct dfu_guard_in in = ok_in();
	struct dfu_version cur = {0, 13, 0};
	struct dfu_version newer = {0, 14, 0};
	struct dfu_version same = {0, 13, 0};
	struct dfu_version older = {0, 12, 3};
	struct dfu_version patch = {0, 13, 1};

	CHECK(dfu_version_cmp(&newer, &cur) > 0);
	CHECK(dfu_version_cmp(&patch, &cur) > 0);
	CHECK(dfu_version_cmp(&older, &cur) < 0);
	CHECK(dfu_version_cmp(&same, &cur) == 0);
	CHECK(dfu_guard_image(&in, &cur, &newer) == DFU_ALLOWED);
	CHECK(dfu_guard_image(&in, &cur, &same) == DFU_ALLOWED);
	CHECK(dfu_guard_image(&in, &cur, &older) == DFU_BLOCK_DOWNGRADE);
	in.docked = true;
	CHECK(dfu_guard_image(&in, &cur, &older) == DFU_ALLOWED);
	in.state = NB_STATE_WAKING; /* busy beats everything */
	CHECK(dfu_guard_image(&in, &cur, &newer) == DFU_BLOCK_ALARM_BUSY);
}

static void test_image_version(void)
{
	uint8_t hdr[32];
	struct dfu_version v;

	memset(hdr, 0, sizeof(hdr));
	hdr[0] = 0x3d; hdr[1] = 0xb8; hdr[2] = 0xf3; hdr[3] = 0x96; /* IMAGE_MAGIC, little-endian */
	hdr[20] = 0;
	hdr[21] = 13;
	hdr[22] = 0x02;
	hdr[23] = 0x01;
	CHECK(dfu_image_version(hdr, sizeof(hdr), &v));
	CHECK(v.major == 0 && v.minor == 13 && v.revision == 0x0102);
	CHECK(!dfu_image_version(hdr, 27, &v)); /* too short */
	hdr[0] = 0;
	CHECK(!dfu_image_version(hdr, sizeof(hdr), &v)); /* not an MCUboot image */
}

void test_dfu(void)
{
	test_guard_states();
	test_guard_alarm_margin();
	test_guard_battery();
	test_guard_version();
	test_image_version();
}
