/* When the band accepts a Bluetooth firmware update (see dfu_guard.h). */
#include "dfu_guard.h"

#include "protocol.h"

#define MCUBOOT_IMAGE_MAGIC 0x96f3b83du
#define MCUBOOT_HDR_MIN     28u /* magic(4) load(4) hdr_size(2) prot_tlv(2) img_size(4) flags(4) ver(8) */

enum dfu_block dfu_guard(const struct dfu_guard_in *in)
{
	switch (in->state) {
	case NB_STATE_TRACKING:
	case NB_STATE_IN_WINDOW:
	case NB_STATE_WAKING:
	case NB_STATE_WAIT_REPEAT:
	case NB_STATE_DONE:
		return DFU_BLOCK_ALARM_BUSY;
	default:
		break;
	}
	if (in->night_open) {
		return DFU_BLOCK_ALARM_BUSY;
	}
	if (in->now_utc && in->window_utc && in->now_utc + DFU_ALARM_MARGIN_S >= in->window_utc) {
		return DFU_BLOCK_NEAR_ALARM;
	}
	if (!in->docked && (in->battery_pct > 100 || in->battery_pct < DFU_MIN_BATTERY_PCT)) {
		return DFU_BLOCK_LOW_BATTERY;
	}
	return DFU_ALLOWED;
}

int dfu_version_cmp(const struct dfu_version *a, const struct dfu_version *b)
{
	if (a->major != b->major) {
		return a->major < b->major ? -1 : 1;
	}
	if (a->minor != b->minor) {
		return a->minor < b->minor ? -1 : 1;
	}
	if (a->revision != b->revision) {
		return a->revision < b->revision ? -1 : 1;
	}
	return 0;
}

enum dfu_block dfu_guard_image(const struct dfu_guard_in *in, const struct dfu_version *cur,
			       const struct dfu_version *img)
{
	enum dfu_block b = dfu_guard(in);

	if (b != DFU_ALLOWED) {
		return b;
	}
	if (dfu_version_cmp(img, cur) < 0 && !in->docked) {
		return DFU_BLOCK_DOWNGRADE;
	}
	return DFU_ALLOWED;
}

static uint32_t le32(const uint8_t *p)
{
	return (uint32_t)p[0] | ((uint32_t)p[1] << 8) | ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

bool dfu_image_version(const uint8_t *data, uint32_t len, struct dfu_version *out)
{
	if (len < MCUBOOT_HDR_MIN || le32(data) != MCUBOOT_IMAGE_MAGIC) {
		return false;
	}
	/* struct image_version at offset 20: major u8, minor u8, revision u16, build u32 */
	out->major = data[20];
	out->minor = data[21];
	out->revision = (uint16_t)(data[22] | (data[23] << 8));
	return true;
}
