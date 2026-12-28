/*
 * When the band accepts a Bluetooth firmware update (pure C, host-tested).
 *
 * An update must never cost the user their alarm or tonight's sleep log, so the band itself
 * refuses to take an image, or to restart into one, while any of these hold:
 *  - the alarm is ringing, in its window, tracking a night, or just done (DONE keeps "already
 *    woke today" in RAM, a restart would forget it and could ring a second time);
 *  - the alarm window starts in less than DFU_ALARM_MARGIN_S;
 *  - the battery is below DFU_MIN_BATTERY_PCT (or not measured yet) and the band is off the dock;
 *  - the image is an older version than the one running, unless the band is on the dock
 *    (going back is allowed, but only with the band in hand).
 * The app checks the same rules first so it can explain them; the band has the final word.
 */
#ifndef NUDGEBAND_DFU_GUARD_H
#define NUDGEBAND_DFU_GUARD_H

#include <stdbool.h>
#include <stdint.h>

#define DFU_ALARM_MARGIN_S  (2u * 3600u)
#define DFU_MIN_BATTERY_PCT 30u

enum dfu_block {
	DFU_ALLOWED = 0,
	DFU_BLOCK_ALARM_BUSY,  /* ringing, in the window, tracking, or done for today */
	DFU_BLOCK_NEAR_ALARM,  /* window starts within DFU_ALARM_MARGIN_S */
	DFU_BLOCK_LOW_BATTERY, /* below DFU_MIN_BATTERY_PCT (or unknown) off the dock */
	DFU_BLOCK_DOWNGRADE,   /* older image, band not on the dock */
};

struct dfu_guard_in {
	uint8_t state;          /* enum nb_state (protocol.h) */
	bool night_open;        /* tonight's tracking has started */
	bool docked;
	uint8_t battery_pct;    /* 0-100, 0xFF = not measured yet */
	uint32_t now_utc;       /* 0 = clock unknown (the alarm can't ring then anyway) */
	uint32_t window_utc;    /* start of the next alarm window, 0 = no alarm armed */
};

/* Version as MCUboot stores it in the image header. */
struct dfu_version {
	uint8_t major;
	uint8_t minor;
	uint16_t revision;
};

/* May an update start (or the band restart into one) right now? */
enum dfu_block dfu_guard(const struct dfu_guard_in *in);

/* Same, for an image of version img, with cur running. */
enum dfu_block dfu_guard_image(const struct dfu_guard_in *in, const struct dfu_version *cur,
			       const struct dfu_version *img);

/* <0, 0, >0 like strcmp. */
int dfu_version_cmp(const struct dfu_version *a, const struct dfu_version *b);

/*
 * Reads the version from the start of an MCUboot image (the first upload chunk).
 * Returns false if the data is too short or isn't an MCUboot image.
 */
bool dfu_image_version(const uint8_t *data, uint32_t len, struct dfu_version *out);

#endif
