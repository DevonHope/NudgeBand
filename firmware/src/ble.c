/*
 * GATT side of docs/ble-protocol.md. Standard Battery and Device Information services come from
 * Zephyr (CONFIG_BT_BAS, CONFIG_BT_DIS); MCUmgr SMP for updates over the air is TODO.md 4.6.
 */
#include "ble.h"

#include <string.h>

#include <zephyr/bluetooth/bluetooth.h>
#include <zephyr/bluetooth/conn.h>
#include <zephyr/bluetooth/gatt.h>
#include <zephyr/bluetooth/uuid.h>
#include <zephyr/logging/log.h>
#include <zephyr/settings/settings.h>

#include <zephyr/kernel.h>
#include <zephyr/sys/atomic.h>
#include <zephyr/sys/byteorder.h>
#include <zephyr/sys/util.h>

#include "activity.h"
#include "band.h"
#include "protocol.h"
#include "sleeplog_store.h"

LOG_MODULE_REGISTER(ble, LOG_LEVEL_INF);

#define NB_UUID(short16) BT_UUID_128_ENCODE(NB_UUID_BASE_W32 | (short16), 0xa414, 0x4c37, 0x89d9, \
					    0x4dcc3036748eULL)

static const struct bt_uuid_128 uuid_svc = BT_UUID_INIT_128(NB_UUID(NB_UUID_SERVICE));
static const struct bt_uuid_128 uuid_time = BT_UUID_INIT_128(NB_UUID(NB_UUID_TIME));
static const struct bt_uuid_128 uuid_alarm = BT_UUID_INIT_128(NB_UUID(NB_UUID_ALARM));
static const struct bt_uuid_128 uuid_status = BT_UUID_INIT_128(NB_UUID(NB_UUID_STATUS));
static const struct bt_uuid_128 uuid_control = BT_UUID_INIT_128(NB_UUID(NB_UUID_CONTROL));
static const struct bt_uuid_128 uuid_log = BT_UUID_INIT_128(NB_UUID(NB_UUID_LOG));
static const struct bt_uuid_128 uuid_name = BT_UUID_INIT_128(NB_UUID(NB_UUID_NAME));
static const struct bt_uuid_128 uuid_motion = BT_UUID_INIT_128(NB_UUID(NB_UUID_MOTION));
static const struct bt_uuid_128 uuid_night = BT_UUID_INIT_128(NB_UUID(NB_UUID_NIGHT));
static const struct bt_uuid_128 uuid_oneoff = BT_UUID_INIT_128(NB_UUID(NB_UUID_ONEOFF));

static bool status_notify;
static bool control_indicate;
static bool motion_notify;

/* --- Time --- */

static ssize_t read_time(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			 uint16_t len, uint16_t offset)
{
	struct nb_time t;

	band_get_time(&t);
	return bt_gatt_attr_read(conn, attr, buf, len, offset, &t, sizeof(t));
}

static ssize_t write_time(struct bt_conn *conn, const struct bt_gatt_attr *attr, const void *buf,
			  uint16_t len, uint16_t offset, uint8_t flags)
{
	struct nb_time t;

	if (offset != 0 || len != sizeof(t)) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	memcpy(&t, buf, sizeof(t));
	if (!nb_time_valid(&t)) {
		return BT_GATT_ERR(BT_ATT_ERR_VALUE_NOT_ALLOWED);
	}
	band_set_time(&t);
	return len;
}

/* --- Alarm config --- */

static ssize_t read_alarm(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			  uint16_t len, uint16_t offset)
{
	struct nb_alarm_cfg c;

	band_get_alarm(&c);
	return bt_gatt_attr_read(conn, attr, buf, len, offset, &c, sizeof(c));
}

static ssize_t write_alarm(struct bt_conn *conn, const struct bt_gatt_attr *attr, const void *buf,
			   uint16_t len, uint16_t offset, uint8_t flags)
{
	struct nb_alarm_cfg c;

	if (offset != 0 || len != sizeof(c)) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	memcpy(&c, buf, sizeof(c));
	if (!nb_alarm_cfg_valid(&c)) {
		return BT_GATT_ERR(BT_ATT_ERR_VALUE_NOT_ALLOWED);
	}
	band_set_alarm(&c);
	return len;
}

/* --- Status --- */

static ssize_t read_status(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			   uint16_t len, uint16_t offset)
{
	struct nb_status st;

	band_get_status(&st);
	return bt_gatt_attr_read(conn, attr, buf, len, offset, &st, sizeof(st));
}

static void status_ccc(const struct bt_gatt_attr *attr, uint16_t value)
{
	status_notify = (value == BT_GATT_CCC_NOTIFY);
}

/* --- Control point --- */

static void control_ccc(const struct bt_gatt_attr *attr, uint16_t value)
{
	control_indicate = (value == BT_GATT_CCC_INDICATE);
}

static ssize_t write_control(struct bt_conn *conn, const struct bt_gatt_attr *attr,
			     const void *buf, uint16_t len, uint16_t offset, uint8_t flags);

static bool log_notify;

static void log_ccc(const struct bt_gatt_attr *attr, uint16_t value)
{
	ARG_UNUSED(attr);
	log_notify = (value == BT_GATT_CCC_NOTIFY);
}

/* --- Night settings --- */

static ssize_t read_night(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			  uint16_t len, uint16_t offset)
{
	struct nb_night_cfg c;

	band_get_night(&c);
	return bt_gatt_attr_read(conn, attr, buf, len, offset, &c, sizeof(c));
}

static ssize_t write_night(struct bt_conn *conn, const struct bt_gatt_attr *attr, const void *buf,
			   uint16_t len, uint16_t offset, uint8_t flags)
{
	struct nb_night_cfg c;

	if (offset != 0 || len != sizeof(c)) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	memcpy(&c, buf, sizeof(c));
	if (!nb_night_cfg_valid(&c)) {
		return BT_GATT_ERR(BT_ATT_ERR_VALUE_NOT_ALLOWED);
	}
	band_set_night(&c);
	return len;
}

/* --- One-off alarm --- */

static ssize_t read_oneoff(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			   uint16_t len, uint16_t offset)
{
	struct nb_oneoff_cfg c;

	band_get_oneoff(&c);
	return bt_gatt_attr_read(conn, attr, buf, len, offset, &c, sizeof(c));
}

static ssize_t write_oneoff(struct bt_conn *conn, const struct bt_gatt_attr *attr,
			    const void *buf, uint16_t len, uint16_t offset, uint8_t flags)
{
	struct nb_oneoff_cfg c;

	if (offset != 0 || len != sizeof(c)) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	memcpy(&c, buf, sizeof(c));
	if (!nb_oneoff_cfg_valid(&c)) {
		return BT_GATT_ERR(BT_ATT_ERR_VALUE_NOT_ALLOWED);
	}
	band_set_oneoff(&c);
	return len;
}

/* --- Band name --- */

/*
 * The name the band advertises (scan response) and shows in the app. Default NudgeBand-XXXX from
 * the address; the app can set its own, kept in flash under settings key "nbname/v".
 */
static char name[NB_NAME_MAX + 1];
static struct bt_data sd[1];

static void name_apply(void)
{
	(void)bt_set_name(name);
	sd[0].type = BT_DATA_NAME_COMPLETE;
	sd[0].data_len = strlen(name);
	sd[0].data = (const uint8_t *)name;
}

static int name_settings_set(const char *key, size_t len, settings_read_cb read_cb, void *cb_arg)
{
	uint8_t buf[NB_NAME_MAX];
	ssize_t n;

	if (strcmp(key, "v") != 0) {
		return -ENOENT;
	}
	if (len > sizeof(buf)) {
		return 0;
	}
	n = read_cb(cb_arg, buf, len);
	if (n > 0 && nb_name_valid(buf, (size_t)n)) {
		memcpy(name, buf, n);
		name[n] = '\0';
	}
	return 0;
}

SETTINGS_STATIC_HANDLER_DEFINE(nb_name, "nbname", NULL, name_settings_set, NULL, NULL);

static ssize_t read_name(struct bt_conn *conn, const struct bt_gatt_attr *attr, void *buf,
			 uint16_t len, uint16_t offset)
{
	return bt_gatt_attr_read(conn, attr, buf, len, offset, name, strlen(name));
}

static ssize_t write_name(struct bt_conn *conn, const struct bt_gatt_attr *attr, const void *buf,
			  uint16_t len, uint16_t offset, uint8_t flags)
{
	if (offset != 0 || len > NB_NAME_MAX) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	if (!nb_name_valid(buf, len)) {
		return BT_GATT_ERR(BT_ATT_ERR_VALUE_NOT_ALLOWED);
	}
	memcpy(name, buf, len);
	name[len] = '\0';
	name_apply(); /* advertised from the next advertising start (after this connection) */
	int err = settings_save_one("nbname/v", name, len);

	if (err) {
		LOG_WRN("name not saved to flash (%d)", err);
	}
	LOG_INF("renamed to %s", name);
	return len;
}

/* --- Motion (debug stream) --- */

static void motion_ccc(const struct bt_gatt_attr *attr, uint16_t value)
{
	motion_notify = (value == BT_GATT_CCC_NOTIFY);
	band_motion_stream(motion_notify);
}

BT_GATT_SERVICE_DEFINE(nb_svc,
	BT_GATT_PRIMARY_SERVICE(&uuid_svc),
	BT_GATT_CHARACTERISTIC(&uuid_time.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_WRITE,
			       BT_GATT_PERM_READ_ENCRYPT | BT_GATT_PERM_WRITE_ENCRYPT, read_time,
			       write_time, NULL),
	BT_GATT_CHARACTERISTIC(&uuid_alarm.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_WRITE,
			       BT_GATT_PERM_READ_ENCRYPT | BT_GATT_PERM_WRITE_ENCRYPT, read_alarm,
			       write_alarm, NULL),
	BT_GATT_CHARACTERISTIC(&uuid_status.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_NOTIFY,
			       BT_GATT_PERM_READ_ENCRYPT, read_status, NULL, NULL),
	BT_GATT_CCC(status_ccc, BT_GATT_PERM_READ | BT_GATT_PERM_WRITE_ENCRYPT),
	BT_GATT_CHARACTERISTIC(&uuid_control.uuid, BT_GATT_CHRC_WRITE | BT_GATT_CHRC_INDICATE,
			       BT_GATT_PERM_WRITE_ENCRYPT, NULL, write_control, NULL),
	BT_GATT_CCC(control_ccc, BT_GATT_PERM_READ | BT_GATT_PERM_WRITE_ENCRYPT),
	BT_GATT_CHARACTERISTIC(&uuid_log.uuid, BT_GATT_CHRC_NOTIFY, BT_GATT_PERM_NONE, NULL, NULL,
			       NULL),
	BT_GATT_CCC(log_ccc, BT_GATT_PERM_READ | BT_GATT_PERM_WRITE_ENCRYPT),
	BT_GATT_CHARACTERISTIC(&uuid_name.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_WRITE,
			       BT_GATT_PERM_READ_ENCRYPT | BT_GATT_PERM_WRITE_ENCRYPT, read_name,
			       write_name, NULL),
	BT_GATT_CHARACTERISTIC(&uuid_motion.uuid, BT_GATT_CHRC_NOTIFY, BT_GATT_PERM_NONE, NULL, NULL,
			       NULL),
	BT_GATT_CCC(motion_ccc, BT_GATT_PERM_READ | BT_GATT_PERM_WRITE_ENCRYPT),
	BT_GATT_CHARACTERISTIC(&uuid_night.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_WRITE,
			       BT_GATT_PERM_READ_ENCRYPT | BT_GATT_PERM_WRITE_ENCRYPT, read_night,
			       write_night, NULL),
	BT_GATT_CHARACTERISTIC(&uuid_oneoff.uuid, BT_GATT_CHRC_READ | BT_GATT_CHRC_WRITE,
			       BT_GATT_PERM_READ_ENCRYPT | BT_GATT_PERM_WRITE_ENCRYPT, read_oneoff,
			       write_oneoff, NULL),
);

/* Attribute indexes in nb_svc.attrs (value attributes) */
#define ATTR_STATUS  6
#define ATTR_CONTROL 9
#define ATTR_LOG     12
#define ATTR_MOTION  17

static struct bt_gatt_indicate_params ind_params;
static uint8_t ind_buf[3];

static void respond(struct bt_conn *conn, uint8_t opcode, enum nb_cp_result result)
{
	if (!control_indicate) {
		return;
	}
	ind_buf[0] = NB_CP_RESPONSE;
	ind_buf[1] = opcode;
	ind_buf[2] = result;
	memset(&ind_params, 0, sizeof(ind_params));
	ind_params.attr = &nb_svc.attrs[ATTR_CONTROL];
	ind_params.data = ind_buf;
	ind_params.len = sizeof(ind_buf);
	(void)bt_gatt_indicate(conn, &ind_params);
}

/*
 * LOG_READ: the control point answers OK at once; a thread of its own then sends every stored
 * night as Sleep log notifications (DATA, EVENT), then END. Notifications wait for free buffers,
 * so a 7-night download (about 14 KB) takes a few seconds and never drops a packet.
 */
static atomic_t log_busy;
static struct bt_conn *log_conn;
static uint32_t log_from;
static bool log_tuning; /* LOG_READ flags bit 0: also send the latest night's tuning detail */
static uint16_t log_seq;
static bool log_failed;
static K_SEM_DEFINE(log_go, 0, 1);

static int log_send(const uint8_t *pkt, size_t len)
{
	for (int tries = 0; tries < 200; tries++) {
		int err = bt_gatt_notify(log_conn, &nb_svc.attrs[ATTR_LOG], pkt, len);

		if (err != -ENOMEM) {
			return err;
		}
		k_sleep(K_MSEC(10)); /* no free buffer: wait for the radio to send some */
	}
	return -ENOMEM;
}

static void log_send_night(const struct sleeplog_night *night, void *ctx)
{
	uint8_t pkt[247];
	uint16_t mtu = MIN(bt_gatt_get_mtu(log_conn), sizeof(pkt) + 3);
	uint32_t cursor = 0;
	size_t len;

	ARG_UNUSED(ctx);
	while (!log_failed && (len = sleeplog_next_packet(night, mtu, &cursor, log_seq, pkt)) > 0) {
		if (log_send(pkt, len)) {
			log_failed = true;
			return;
		}
		log_seq++;
	}
}

static void log_thread(void *a, void *b, void *c)
{
	ARG_UNUSED(a);
	ARG_UNUSED(b);
	ARG_UNUSED(c);
	for (;;) {
		uint8_t end[sizeof(struct nb_log_end)];

		k_sem_take(&log_go, K_FOREVER);
		log_seq = 0;
		log_failed = false;
		int nights = sleeplog_store_for_each(log_from, log_send_night, NULL);

		if (log_tuning && !log_failed) {
			uint8_t pkt[247];
			uint16_t mtu = MIN(bt_gatt_get_mtu(log_conn), sizeof(pkt) + 3);
			uint32_t cursor = 0;
			size_t len;

			while (!log_failed &&
			       (len = band_tune_next_packet(mtu, &cursor, log_seq, pkt)) > 0) {
				if (log_send(pkt, len)) {
					log_failed = true;
				} else {
					log_seq++;
				}
			}
		}

		if (!log_failed) {
			size_t len = sleeplog_end_packet(log_seq, log_seq, end);

			log_failed = log_send(end, len) != 0;
		}
		LOG_INF("log read: %d nights, %u packets%s", nights, log_seq,
			log_failed ? ", stopped (link lost?)" : "");
		if (!log_failed) {
			band_log_read_done();
		}
		bt_conn_unref(log_conn);
		log_conn = NULL;
		atomic_set(&log_busy, 0);
	}
}

/* 3 KB: settings/ZMS reads of a night (480-byte chunk buffers) run on this stack. */
K_THREAD_DEFINE(log_tid, 3072, log_thread, NULL, NULL, NULL, 7, 0, 0);

static enum nb_cp_result log_read_start(struct bt_conn *conn, uint32_t from_utc, uint8_t flags)
{
	if (!log_notify) {
		return NB_CP_NOT_READY; /* the app must turn on Sleep log notifications first */
	}
	if (!atomic_cas(&log_busy, 0, 1)) {
		return NB_CP_BUSY;
	}
	log_conn = bt_conn_ref(conn);
	log_from = from_utc;
	log_tuning = (flags & NB_LOG_READ_FLAG_TUNING) != 0;
	k_sem_give(&log_go);
	return NB_CP_OK;
}

static ssize_t write_control(struct bt_conn *conn, const struct bt_gatt_attr *attr,
			     const void *buf, uint16_t len, uint16_t offset, uint8_t flags)
{
	const uint8_t *p = buf;
	enum nb_cp_result r = NB_CP_OK;

	if (offset != 0 || len < 1) {
		return BT_GATT_ERR(BT_ATT_ERR_INVALID_ATTRIBUTE_LEN);
	}
	switch (p[0]) {
	case NB_CP_TEST_BUZZ:
		r = (len == 3) ? band_test_buzz(p[1], p[2]) : NB_CP_INVALID;
		break;
	case NB_CP_STOP_BUZZ:
		if (len != 1) {
			r = NB_CP_INVALID;
			break;
		}
		band_stop_buzz();
		break;
	case NB_CP_DISMISS:
		if (len != 1) {
			r = NB_CP_INVALID;
			break;
		}
		band_dismiss();
		break;
	case NB_CP_IDENTIFY:
		if (len != 1) {
			r = NB_CP_INVALID;
			break;
		}
		band_identify();
		break;
	case NB_CP_TEST_ALARM:
		r = (len == 2) ? band_test_alarm(p[1]) : NB_CP_INVALID;
		break;
	case NB_CP_LOG_READ:
		/* 5 bytes, or 6 with flags (fw 0.10: bit 0 = tuning detail too) */
		r = (len == 5 || len == 6)
			    ? log_read_start(conn, sys_get_le32(&p[1]), len == 6 ? p[5] : 0)
			    : NB_CP_INVALID;
		break;
	case NB_CP_LOG_CLEAR:
		r = atomic_get(&log_busy) ? NB_CP_BUSY : NB_CP_OK;
		if (r == NB_CP_OK) {
			band_log_clear();
		}
		break;
	default:
		r = NB_CP_UNSUPPORTED;
		break;
	}
	respond(conn, p[0], r);
	return len;
}

void ble_motion_send(const struct accel_sample *smp, int n)
{
	uint8_t pkt[1 + NB_MOTION_MAX_SAMPLES * 6];

	if (!motion_notify) {
		return;
	}
	for (int i = 0; i < n; i += NB_MOTION_MAX_SAMPLES) {
		int k = MIN(n - i, NB_MOTION_MAX_SAMPLES);

		pkt[0] = (uint8_t)k;
		for (int j = 0; j < k; j++) {
			sys_put_le16((uint16_t)smp[i + j].x, &pkt[1 + j * 6]);
			sys_put_le16((uint16_t)smp[i + j].y, &pkt[3 + j * 6]);
			sys_put_le16((uint16_t)smp[i + j].z, &pkt[5 + j * 6]);
		}
		(void)bt_gatt_notify(NULL, &nb_svc.attrs[ATTR_MOTION], pkt, 1 + k * 6);
	}
}

void ble_status_changed(void)
{
	struct nb_status st;

	if (!status_notify) {
		return;
	}
	band_get_status(&st);
	(void)bt_gatt_notify(NULL, &nb_svc.attrs[ATTR_STATUS], &st, sizeof(st));
}

/* --- Advertising and connections --- */

/* Starts with "time sync wanted": the clock is unset at boot. */
static uint8_t adv_mfg[] = {NB_ADV_COMPANY & 0xFF, NB_ADV_COMPANY >> 8, NB_ADV_MAGIC,
			   NB_ADV_FLAG_TIME_SYNC};
static K_MUTEX_DEFINE(adv_lock);

/* 3 + 18 + 6 = 27 of the 31 bytes. The name goes in the scan response. */
static const struct bt_data ad[] = {
	BT_DATA_BYTES(BT_DATA_FLAGS, (BT_LE_AD_GENERAL | BT_LE_AD_NO_BREDR)),
	BT_DATA_BYTES(BT_DATA_UUID128_ALL, NB_UUID(NB_UUID_SERVICE)),
	BT_DATA(BT_DATA_MANUFACTURER_DATA, adv_mfg, sizeof(adv_mfg)),
};

/*
 * Two speeds (fw 0.12, power.h): about 1 s when the phone is likely to want the band soon, about
 * 3 s otherwise. Advertising was the band's biggest steady drain at 1 s all day. An app on screen
 * scans all the time, so it still finds the band within about 3 s; the phone's background scan
 * (one short look every 5 s) takes a few looks longer.
 */
#define ADV_PARAM_FAST BT_LE_ADV_PARAM(BT_LE_ADV_OPT_CONN, 1600, 1760, NULL) /* 1.0-1.1 s */
#define ADV_PARAM_SLOW BT_LE_ADV_PARAM(BT_LE_ADV_OPT_CONN, 4800, 5280, NULL) /* 3.0-3.3 s */

static atomic_t adv_fast = ATOMIC_INIT(1);
static atomic_t conn_count;

static void adv_start(void)
{
	int err = bt_le_adv_start(atomic_get(&adv_fast) ? ADV_PARAM_FAST : ADV_PARAM_SLOW, ad,
				  ARRAY_SIZE(ad), sd, ARRAY_SIZE(sd));

	if (err && err != -EALREADY) {
		LOG_ERR("advertising failed (%d)", err);
	}
}

static void adv_set_flag(uint8_t flag, bool on, const char *what)
{
	k_mutex_lock(&adv_lock, K_FOREVER);
	uint8_t flags = on ? (adv_mfg[3] | flag) : (adv_mfg[3] & ~flag);

	if (adv_mfg[3] != flags) {
		adv_mfg[3] = flags;
		LOG_INF("advertising: %s %s", what, on ? "on" : "off");
		/* -EAGAIN while connected (not advertising): adv_start() picks it up later. */
		(void)bt_le_adv_update_data(ad, ARRAY_SIZE(ad), sd, ARRAY_SIZE(sd));
	}
	k_mutex_unlock(&adv_lock);
}

void ble_set_adv_fast(bool fast)
{
	k_mutex_lock(&adv_lock, K_FOREVER);
	if (atomic_set(&adv_fast, fast) != (atomic_val_t)fast) {
		LOG_INF("advertising: %s", fast ? "fast (1 s)" : "slow (3 s)");
		if (atomic_get(&conn_count) == 0) {
			/* Restart with the new interval; while connected, recycled() uses it later. */
			(void)bt_le_adv_stop();
			adv_start();
		}
	}
	k_mutex_unlock(&adv_lock);
}

bool ble_connected(void)
{
	return atomic_get(&conn_count) > 0;
}

void ble_set_time_sync_wanted(bool want)
{
	adv_set_flag(NB_ADV_FLAG_TIME_SYNC, want, "time sync wanted");
}

void ble_set_log_ready(bool ready)
{
	adv_set_flag(NB_ADV_FLAG_LOG_READY, ready, "new night to sync");
}

static void connected(struct bt_conn *conn, uint8_t err)
{
	if (err) {
		return;
	}
	LOG_INF("connected");
	atomic_inc(&conn_count);
	band_power_changed(); /* fresh battery reading for the app, and 30 s readings from now on */
	/* Ask for encryption straight away; Just Works pairing on the first connection. */
	(void)bt_conn_set_security(conn, BT_SECURITY_L2);
}

static void disconnected(struct bt_conn *conn, uint8_t reason)
{
	LOG_INF("disconnected (0x%02x)", reason);
	if (atomic_get(&conn_count) > 0) {
		atomic_dec(&conn_count);
	}
	if (motion_notify) {
		motion_notify = false; /* debug stream only while the app is connected and asks */
		band_motion_stream(false);
	}
}

static void recycled(void)
{
	adv_start();
}

BT_CONN_CB_DEFINE(conn_cb) = {
	.connected = connected,
	.disconnected = disconnected,
	.recycled = recycled,
};

int ble_init(void)
{
	bt_addr_le_t addr;
	size_t count = 1;
	int err = bt_enable(NULL);

	if (err) {
		LOG_ERR("bt_enable failed (%d)", err);
		return err;
	}
	if (IS_ENABLED(CONFIG_BT_SETTINGS)) {
		settings_load(); /* bonds, and the alarm and name if the app set them */
	}
	if (name[0] == '\0') {
		bt_id_get(&addr, &count);
		snprintk(name, sizeof(name), "NudgeBand-%02X%02X", addr.a.val[1], addr.a.val[0]);
	}
	name_apply();
	adv_start();
	LOG_INF("advertising as %s", name);
	return 0;
}
