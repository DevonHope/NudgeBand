/*
 * Bluetooth firmware updates (docs/firmware-updates.md).
 *
 * The phone app uploads a signed image with MCUmgr's image group into MCUboot's second slot,
 * marks it for a test boot and asks for a restart. MCUboot checks the signature, swaps the
 * slots and boots it. The app reconnects and confirms the new image; if that never happens
 * (the new image crashes, hangs in a restart loop, or can't talk to the phone), the next restart
 * swaps the old image back. The image group, OS reset and nothing else are reachable, and only
 * over an encrypted (bonded) link: CONFIG_MCUMGR_TRANSPORT_BT_PERM_RW_ENCRYPT.
 *
 * This file adds the band's own rules on top (dfu_guard.h): no upload and no restart while the
 * alarm needs the band, on a low battery off the dock, or to an older version off the dock.
 * It also carries the clock across the update restart, so the alarm can ring even if the phone
 * doesn't reconnect afterwards.
 */
#include "dfu.h"

#include <string.h>

#include <zephyr/kernel.h>
#include <zephyr/logging/log.h>
#include <zephyr/logging/log_ctrl.h>
#include <zephyr/settings/settings.h>
#include <zephyr/sys/reboot.h>
#include <zephyr/fatal.h>
#include <app_version.h>

#include "band.h"
#include "dfu_guard.h"

LOG_MODULE_REGISTER(dfu, LOG_LEVEL_INF);

BUILD_ASSERT(APP_VERSION_MAJOR == FW_MAJOR && APP_VERSION_MINOR == FW_MINOR,
	     "firmware/VERSION and FW_MAJOR/FW_MINOR in band.h must match");

/*
 * A crash used to stop the band where it stood (last seen 2026-12-09: all LEDs red, no alarm).
 * Restart instead: the alarm and settings come back from flash, and an unconfirmed update that
 * crashes is swapped back out by MCUboot on that restart.
 */
void k_sys_fatal_error_handler(unsigned int reason, const struct arch_esf *esf)
{
	ARG_UNUSED(esf);
	LOG_PANIC();
	LOG_ERR("fatal error %u: restarting", reason);
	sys_reboot(SYS_REBOOT_COLD);
	CODE_UNREACHABLE;
}

#if defined(CONFIG_BOOTLOADER_MCUBOOT) && defined(CONFIG_MCUMGR)

#include <zephyr/dfu/mcuboot.h>
#include <zephyr/drivers/timer/nrf_grtc_timer.h>
#include <zephyr/mgmt/mcumgr/mgmt/callbacks.h>
#include <zephyr/mgmt/mcumgr/mgmt/mgmt_defines.h>
#include <zephyr/mgmt/mcumgr/grp/img_mgmt/img_mgmt.h>
#include <zephyr/mgmt/mcumgr/grp/img_mgmt/img_mgmt_callbacks.h>
#include <zephyr/mgmt/mcumgr/grp/os_mgmt/os_mgmt_callbacks.h>

/* The longest an update restart can take before the kept clock is no longer trusted. */
#define CLOCK_KEEP_MAX_US (10ull * 60u * 1000000u)

/*
 * Clock kept in flash over the update restart ("nbdfu/clk"). The GRTC system counter keeps
 * counting through a soft reset and MCUboot, so the gap is measured, not guessed. If the counter
 * went backwards (it was reset) or the gap is too long, the clock is dropped and the band waits
 * for the phone as after any power loss.
 */
struct clock_keep {
	uint32_t utc;
	int16_t tz_offset_min;
	uint16_t reserved;
	uint64_t counter_us;
};

static struct clock_keep kept;
static bool kept_loaded;

static int dfu_settings_set(const char *name, size_t len, settings_read_cb read_cb, void *cb_arg)
{
	if (strcmp(name, "clk") != 0) {
		return -ENOENT;
	}
	if (len == sizeof(kept) && read_cb(cb_arg, &kept, sizeof(kept)) == sizeof(kept)) {
		kept_loaded = true;
	}
	return 0;
}

SETTINGS_STATIC_HANDLER_DEFINE(nb_dfu, "nbdfu", NULL, dfu_settings_set, NULL, NULL);

static void clock_restore(void)
{
	if (!kept_loaded) {
		return;
	}
	(void)settings_delete("nbdfu/clk"); /* one use only */
	uint64_t now = z_nrf_grtc_timer_read();

	if (kept.utc == 0 || now < kept.counter_us || now - kept.counter_us > CLOCK_KEEP_MAX_US) {
		LOG_WRN("clock from before the update not usable, waiting for the phone");
		return;
	}
	struct nb_time t = {
		.utc = kept.utc + (uint32_t)((now - kept.counter_us) / 1000000u),
		.tz_offset_min = kept.tz_offset_min,
	};
	band_set_time(&t);
	LOG_INF("clock kept through the update restart (%u s)",
		(uint32_t)((now - kept.counter_us) / 1000000u));
}

static void clock_keep_save(void)
{
	struct nb_time t;
	struct clock_keep k = {0};

	band_get_time(&t);
	if (t.utc == 0) {
		return; /* nothing to keep */
	}
	k.utc = t.utc;
	k.tz_offset_min = t.tz_offset_min;
	k.counter_us = z_nrf_grtc_timer_read();
	int err = settings_save_one("nbdfu/clk", &k, sizeof(k));

	if (err) {
		LOG_WRN("couldn't keep the clock for the restart (%d)", err);
	}
}

static const char *block_name(enum dfu_block b)
{
	switch (b) {
	case DFU_BLOCK_ALARM_BUSY:
		return "alarm or night in progress";
	case DFU_BLOCK_NEAR_ALARM:
		return "alarm window starts soon";
	case DFU_BLOCK_LOW_BATTERY:
		return "battery low, put the band on the dock";
	case DFU_BLOCK_DOWNGRADE:
		return "older version, only on the dock";
	default:
		return "ok";
	}
}

/* The app reads these as SMP rc 256 + enum dfu_block (docs/firmware-updates.md). */
static enum mgmt_cb_return refuse(int32_t *rc, enum dfu_block b)
{
	LOG_WRN("update refused: %s", block_name(b));
	*rc = MGMT_ERR_EPERUSER + (int32_t)b;
	return MGMT_CB_ERROR_RC;
}

static enum mgmt_cb_return upload_cb(uint32_t event, enum mgmt_cb_return prev_status, int32_t *rc,
				     uint16_t *group, bool *abort_more, void *data, size_t data_size)
{
	const struct img_mgmt_upload_check *chk = data;
	struct dfu_guard_in in;
	enum dfu_block b;

	ARG_UNUSED(prev_status);
	ARG_UNUSED(group);
	ARG_UNUSED(abort_more);
	if (event != MGMT_EVT_OP_IMG_MGMT_DFU_CHUNK || data_size != sizeof(*chk)) {
		return MGMT_CB_OK;
	}
	band_dfu_guard_in(&in);
	if (chk->req->off == 0) {
		/* First chunk: it starts with the MCUboot header, which holds the version. */
		const struct dfu_version cur = {APP_VERSION_MAJOR, APP_VERSION_MINOR, APP_PATCHLEVEL};
		struct dfu_version img;

		if (!dfu_image_version(chk->req->img_data.value, chk->req->img_data.len, &img)) {
			LOG_WRN("update refused: not an MCUboot image");
			*rc = MGMT_ERR_EINVAL;
			return MGMT_CB_ERROR_RC;
		}
		b = dfu_guard_image(&in, &cur, &img);
		if (b != DFU_ALLOWED) {
			return refuse(rc, b);
		}
		LOG_INF("update to %u.%u.%u starting (%llu bytes)", img.major, img.minor,
			img.revision, chk->action->size);
		return MGMT_CB_OK;
	}
	/* Later chunks: stop if the band started needing to be left alone meanwhile. */
	b = dfu_guard(&in);
	return b == DFU_ALLOWED ? MGMT_CB_OK : refuse(rc, b);
}

static enum mgmt_cb_return reset_cb(uint32_t event, enum mgmt_cb_return prev_status, int32_t *rc,
				    uint16_t *group, bool *abort_more, void *data, size_t data_size)
{
	struct dfu_guard_in in;
	enum dfu_block b;

	ARG_UNUSED(prev_status);
	ARG_UNUSED(group);
	ARG_UNUSED(abort_more);
	ARG_UNUSED(data);
	ARG_UNUSED(data_size);
	if (event != MGMT_EVT_OP_OS_MGMT_RESET) {
		return MGMT_CB_OK;
	}
	/* Even a "force" reset waits: the alarm comes first. */
	band_dfu_guard_in(&in);
	b = dfu_guard(&in);
	if (b != DFU_ALLOWED) {
		return refuse(rc, b);
	}
	clock_keep_save();
	LOG_INF("restarting for the update");
	return MGMT_CB_OK;
}

static enum mgmt_cb_return status_cb(uint32_t event, enum mgmt_cb_return prev_status, int32_t *rc,
				     uint16_t *group, bool *abort_more, void *data, size_t data_size)
{
	ARG_UNUSED(prev_status);
	ARG_UNUSED(rc);
	ARG_UNUSED(group);
	ARG_UNUSED(abort_more);
	ARG_UNUSED(data);
	ARG_UNUSED(data_size);
	switch (event) {
	case MGMT_EVT_OP_IMG_MGMT_DFU_STOPPED:
		LOG_INF("update upload stopped");
		break;
	case MGMT_EVT_OP_IMG_MGMT_DFU_PENDING:
		LOG_INF("update uploaded, waiting for the restart");
		break;
	case MGMT_EVT_OP_IMG_MGMT_DFU_CONFIRMED:
		LOG_INF("running image confirmed");
		break;
	default:
		break;
	}
	return MGMT_CB_OK;
}

static struct mgmt_callback upload_hook = {
	.callback = upload_cb,
	.event_id = MGMT_EVT_OP_IMG_MGMT_DFU_CHUNK,
};
static struct mgmt_callback reset_hook = {
	.callback = reset_cb,
	.event_id = MGMT_EVT_OP_OS_MGMT_RESET,
};
static struct mgmt_callback status_hook = {
	.callback = status_cb,
	.event_id = MGMT_EVT_OP_IMG_MGMT_DFU_STOPPED | MGMT_EVT_OP_IMG_MGMT_DFU_PENDING |
		    MGMT_EVT_OP_IMG_MGMT_DFU_CONFIRMED,
};

void dfu_init(void)
{
	mgmt_callback_register(&upload_hook);
	mgmt_callback_register(&reset_hook);
	mgmt_callback_register(&status_hook);
	clock_restore();
	/*
	 * Trial or not comes from MCUboot's swap state, not boot_is_img_confirmed(): after a dock
	 * flash slot 0 has no MCUboot trailer, so that flag reads "not confirmed" although MCUboot
	 * treats the image as permanent and MCUmgr lists it as confirmed. A trial boot after a
	 * Bluetooth update is swap type REVERT: the app confirms it, or the next restart reverts.
	 */
	if (mcuboot_swap_type() == BOOT_SWAP_TYPE_REVERT) {
		LOG_WRN("firmware %s on trial: waiting for the app to confirm it", APP_VERSION_STRING);
	} else {
		LOG_INF("firmware %s, permanent%s", APP_VERSION_STRING,
			boot_is_img_confirmed() ? "" : " (dock flash, no MCUboot trailer)");
	}
}

#else /* no MCUboot: plain build, flashed through the dock */

void dfu_init(void)
{
}

#endif
