/*
 * Byte layouts of the NudgeBand Bluetooth service. The spec is docs/ble-protocol.md (shared with
 * the Android app); keep the two in step. Pure C, little-endian target, unit-tested on the host.
 */
#ifndef NUDGEBAND_PROTOCOL_H
#define NUDGEBAND_PROTOCOL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define NB_PACKED __attribute__((packed))

/* Service a56e0001-a414-4c37-89d9-4dcc3036748e; characteristics share the base. */
#define NB_UUID_BASE_W32 0xa56e0000u
#define NB_UUID_SERVICE  0x0001
#define NB_UUID_TIME     0x0002
#define NB_UUID_ALARM    0x0003
#define NB_UUID_STATUS   0x0004
#define NB_UUID_CONTROL  0x0005
#define NB_UUID_LOG      0x0006
#define NB_UUID_NAME     0x0007
#define NB_UUID_MOTION   0x0008
#define NB_UUID_NIGHT    0x0009
#define NB_UUID_ONEOFF   0x000A

/* Motion stream (debug): u8 count, then count x (i16 x, i16 y, i16 z) in mg. */
#define NB_MOTION_MAX_SAMPLES 3 /* fits the default ATT MTU of 23 */

/* Band name (Name characteristic): UTF-8, 1-20 bytes, no control characters. */
#define NB_NAME_MAX 20

struct NB_PACKED nb_time {
	uint32_t utc;
	int16_t tz_offset_min;
	uint16_t reserved;
};

#define NB_ALARM_VERSION        1
#define NB_ALARM_FLAG_ENABLED   0x01
#define NB_ALARM_FLAG_SMARTWAKE 0x02

struct NB_PACKED nb_alarm_cfg {
	uint8_t version;
	uint8_t flags;
	uint8_t days; /* bit 0 Monday ... bit 6 Sunday; 0 = next occurrence only */
	uint8_t hour; /* local */
	uint8_t minute;
	uint8_t window_min;
	uint8_t intensity;
	uint8_t pattern; /* 0 soft ramp, 1 slow pulses, 2 heartbeat */
	uint8_t ramp_s;
	uint8_t buzz_s;
	uint8_t repeat_min;
	uint8_t max_repeats;
};

/*
 * Night settings (0x0009, fw 0.10+): when tracking for the night starts. With neither flag set,
 * the night is the NB_NIGHT_AUTO_H hours before the alarm. With both, whichever comes first.
 */
#define NB_NIGHT_VERSION       1
#define NB_NIGHT_FLAG_AT_TIME  0x01 /* start at hour:minute (local) before the alarm */
#define NB_NIGHT_FLAG_UNDOCKED 0x02 /* start undock_delay_min after the band leaves the dock */
#define NB_NIGHT_AUTO_H        9
#define NB_NIGHT_MAX_DELAY_MIN 120
#define NB_MOVE_STOP_MIN_S     30
#define NB_MOVE_STOP_MAX_S     180

struct NB_PACKED nb_night_cfg {
	uint8_t version;
	uint8_t flags;
	uint8_t hour; /* local */
	uint8_t minute;
	uint8_t undock_delay_min;
	uint8_t move_stop_s; /* 0 off, else 30-180: moving this long stops a ringing alarm */
	uint8_t reserved[2];
};

/*
 * One-off alarm (0x000A, fw 0.11+): one alarm on a set local date. It replaces the regular alarm on
 * that date: the regular alarm doesn't ring that day, before or after it. Ramp, buzz, repeats and
 * window come from the regular alarm config. The band sets the DONE flag once it has rung (or was
 * dismissed in its window); it is forgotten once its date has passed. Writing flags 0 cancels it.
 */
#define NB_ONEOFF_VERSION     1
#define NB_ONEOFF_FLAG_SET    0x01 /* a one-off alarm is set */
#define NB_ONEOFF_FLAG_SMART  0x02 /* smart wake in the regular alarm's window; else exact */
#define NB_ONEOFF_FLAG_DONE   0x04 /* set by the band: it rang (or was dismissed); app writes 0 */
#define NB_ONEOFF_MIN_YEAR    2024
#define NB_ONEOFF_MAX_YEAR    2099

struct NB_PACKED nb_oneoff_cfg {
	uint8_t version;
	uint8_t flags;
	uint16_t year; /* local date */
	uint8_t month; /* 1-12 */
	uint8_t day;   /* 1-31, valid for the month */
	uint8_t hour;  /* local */
	uint8_t minute;
};

enum nb_state {
	NB_STATE_IDLE = 0,
	NB_STATE_TRACKING = 1,
	NB_STATE_IN_WINDOW = 2,
	NB_STATE_WAKING = 3,
	NB_STATE_WAIT_REPEAT = 4,
	NB_STATE_WAIT_NIGHT = 5, /* alarm set, tonight's tracking not started yet (fw 0.10+) */
	NB_STATE_DONE = 6,       /* alarm done for today; re-arms 1 h after the alarm time (fw 0.10+) */
};

#define NB_STATUS_VERSION      1
#define NB_FLAG_DOCKED         0x01
#define NB_FLAG_CHARGING       0x02
#define NB_FLAG_TIME_SET       0x04
#define NB_FLAG_ALARM_ARMED    0x08
#define NB_FLAG_LOG_HAS_DATA   0x10
#define NB_FLAG_ALARM_SAVED    0x20 /* the alarm was set by the app (kept in flash), not the default */
#define NB_FLAG_NIGHT_SAVED    0x40 /* night settings set by the app (kept in flash), fw 0.10+ */
#define NB_FLAG_NIGHT_STARTED  0x80 /* tonight's tracking has started, fw 0.10+ */

/*
 * Advertising: manufacturer data (company 0xFFFF, the "no company" test id) "N", flags.
 * Flag bit 0 asks the paired phone to connect and set the time: clock unset, not synced for
 * NB_TIME_SYNC_EVERY_S, or (fw 0.12+) 12 h old in the 2 h before the night starts. Bit 1 (fw 0.10)
 * says a finished night is saved that the phone hasn't read yet, so the app downloads it in the
 * background. The app scans for both.
 */
#define NB_ADV_COMPANY         0xFFFF
#define NB_ADV_MAGIC           0x4E
#define NB_ADV_FLAG_TIME_SYNC  0x01
#define NB_ADV_FLAG_LOG_READY  0x02
#define NB_TIME_SYNC_EVERY_S   (24u * 3600u) /* fw 0.12; was 6 h */

enum nb_wake_reason {
	NB_WAKE_NONE = 0,
	NB_WAKE_LIGHT_SLEEP = 1,
	NB_WAKE_DEADLINE = 2,
	NB_WAKE_TEST = 3,
	NB_WAKE_EXACT = 4,
};

struct NB_PACKED nb_status {
	uint8_t version;
	uint8_t state;
	uint8_t battery_pct;
	uint8_t flags;
	uint32_t next_alarm_utc;
	uint8_t fw_major;
	uint8_t fw_minor;
	uint8_t last_wake_reason;
	uint8_t motor_check; /* last buzz seen by the motion sensor: 0 unknown, 1 felt, 2 not felt */
	uint32_t last_wake_utc;
	uint16_t stored_epochs;
};

/* Control point opcodes and results */
#define NB_CP_TEST_BUZZ 0x01
#define NB_CP_STOP_BUZZ 0x02
#define NB_CP_LOG_READ  0x03
#define NB_CP_LOG_CLEAR 0x04
#define NB_CP_DISMISS   0x05
#define NB_CP_IDENTIFY  0x06
#define NB_CP_TEST_ALARM 0x07 /* u8 delay s: run the full alarm wake-up (ramp, buzz, repeats) */
#define NB_CP_RESPONSE  0x80

enum nb_cp_result {
	NB_CP_OK = 0,
	NB_CP_UNSUPPORTED = 1,
	NB_CP_INVALID = 2,
	NB_CP_BUSY = 3,
	NB_CP_NOT_READY = 4,
};

/* Sleep log notifications */
#define NB_LOG_DATA  0x01
#define NB_LOG_EVENT 0x02
#define NB_LOG_END   0x03
/* fw 0.10, only when LOG_READ asks for them (flags bit 0): extra detail of the latest night, for
 * tuning the smart wake and off-wrist detection. */
#define NB_LOG_TUNE_CFG  0x04
#define NB_LOG_TUNE_DATA 0x05
#define NB_LOG_READ_FLAG_TUNING 0x01

struct NB_PACKED nb_log_data_hdr {
	uint8_t type;
	uint16_t seq;
	uint32_t first_epoch_utc;
	uint8_t epoch_s;
	uint8_t count;
	/* followed by count x u16 activity */
};

struct NB_PACKED nb_log_event {
	uint8_t type;
	uint16_t seq;
	uint32_t utc;
	uint8_t event;
	uint8_t arg;
};

/* Sleep log EVENT codes */
enum nb_log_event_code {
	NB_EV_WINDOW_STARTED = 1,
	NB_EV_WOKE_LIGHT = 2,
	NB_EV_WOKE_DEADLINE = 3,
	NB_EV_DISMISSED = 4,
	NB_EV_DOCKED = 5,
	NB_EV_UNDOCKED = 6,
	NB_EV_EXACT_ALARM = 7,
	NB_EV_NIGHT_STARTED = 8, /* arg: 1 at the set time, 2 after undocking, 3 automatic */
	NB_EV_ALARM_CHANGED = 9, /* fw 0.11: arg NB_ALARM_CHANGE_* */
	NB_EV_BATTERY = 10,   /* fw 0.12: arg battery % (255 unknown); at night start, then every 4 h */
	NB_EV_RESTARTED = 11, /* fw 0.12: the band restarted since the last night; arg NB_RESET_* */
};

/* NB_EV_RESTARTED arguments: why the band last restarted (first match in this order). */
enum nb_reset_kind {
	NB_RESET_POWER = 0,    /* power-on or brown-out (no bit set: battery ran flat or was connected) */
	NB_RESET_PIN = 1,
	NB_RESET_SOFTWARE = 2, /* includes a firmware update */
	NB_RESET_WATCHDOG = 3,
	NB_RESET_LOCKUP = 4,   /* CPU lockup (a crash) */
	NB_RESET_DEBUGGER = 5,
	NB_RESET_OTHER = 6,
};

/* NB_EV_ALARM_CHANGED arguments */
#define NB_ALARM_CHANGE_REGULAR       1 /* the regular alarm config was changed */
#define NB_ALARM_CHANGE_ONEOFF_SET    2 /* a one-off alarm was set or changed */
#define NB_ALARM_CHANGE_ONEOFF_CLEARED 3 /* the one-off alarm was cancelled */

/* How the latest night was measured (one per LOG_READ with tuning). */
struct NB_PACKED nb_log_tune_cfg {
	uint8_t type;
	uint16_t seq;
	uint32_t start_utc;  /* first epoch, as in DATA */
	uint16_t odr_x10;    /* accelerometer rate, Hz x 10 (125 = 12.5 Hz) */
	uint8_t range_g;     /* full scale, g */
	uint8_t mode;        /* 1 = low-power mode 1 (12-bit) */
	uint8_t deadband_mg; /* ACTIVITY_DEADBAND_MG */
	uint8_t temp_every;  /* epochs between temperature readings */
};

/* Per epoch: 3 bytes {active steps (0-255), largest step / 16 mg (0-255), temperature}. */
struct NB_PACKED nb_log_tune_hdr {
	uint8_t type;
	uint16_t seq;
	uint32_t first_epoch_utc;
	uint8_t count;
	/* followed by count x {u8 active, u8 max_step_16mg, u8 temp} */
};

/* Temperature byte: (C - 10) x 4, so 0.25 C steps from 10 C; 0xFF = not read this epoch. */
#define NB_TUNE_TEMP_NONE 0xFF

struct NB_PACKED nb_log_end {
	uint8_t type;
	uint16_t seq;
	uint16_t packets;
};

_Static_assert(sizeof(struct nb_time) == 8, "Time is 8 bytes");
_Static_assert(sizeof(struct nb_alarm_cfg) == 12, "Alarm config is 12 bytes");
_Static_assert(sizeof(struct nb_status) == 18, "Status is 18 bytes");
_Static_assert(sizeof(struct nb_night_cfg) == 8, "Night settings are 8 bytes");
_Static_assert(sizeof(struct nb_oneoff_cfg) == 8, "One-off alarm is 8 bytes");
_Static_assert(sizeof(struct nb_log_data_hdr) == 9, "Log DATA header is 9 bytes");
_Static_assert(sizeof(struct nb_log_event) == 9, "Log EVENT is 9 bytes");
_Static_assert(sizeof(struct nb_log_end) == 5, "Log END is 5 bytes");
_Static_assert(sizeof(struct nb_log_tune_cfg) == 13, "Log TUNE_CFG is 13 bytes");
_Static_assert(sizeof(struct nb_log_tune_hdr) == 8, "Log TUNE_DATA header is 8 bytes");

/* Defaults from the spec. */
void nb_alarm_cfg_default(struct nb_alarm_cfg *cfg);

/* True if every field is in range (the band answers ATT 0x13 otherwise). */
bool nb_alarm_cfg_valid(const struct nb_alarm_cfg *cfg);

void nb_night_cfg_default(struct nb_night_cfg *cfg);

/* No one-off alarm (version 1, flags 0). */
void nb_oneoff_cfg_default(struct nb_oneoff_cfg *cfg);
/* A write from the app: flags 0 (cancel), or SET (+ SMART) with a real date and time. The app may
 * not write DONE; only the band sets it. */
bool nb_oneoff_cfg_valid(const struct nb_oneoff_cfg *cfg);
bool nb_night_cfg_valid(const struct nb_night_cfg *cfg);

/* True if a Time write is plausible: after 2024-01-01, UTC offset -12 h to +14 h, reserved 0. */
#define NB_TIME_MIN_UTC 1704067200u
bool nb_time_valid(const struct nb_time *t);

/* True if buf is a usable band name: 1 to NB_NAME_MAX bytes of valid UTF-8, no control characters. */
bool nb_name_valid(const uint8_t *buf, size_t len);

/* Activity values that fit one DATA packet at this ATT MTU. */
static inline uint8_t nb_log_epochs_per_packet(uint16_t mtu)
{
	uint32_t n = (mtu - 3u - sizeof(struct nb_log_data_hdr)) / 2u;

	return n > 255u ? 255u : (uint8_t)n;
}

#endif
