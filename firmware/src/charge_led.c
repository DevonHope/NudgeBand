/*
 * Charging light (TODO.md 2.4). While the band sits on the dock the LED shows:
 *   amber  charging, or dock power present but the charger's state can't be read
 *   green  charge done (battery full)
 *   red    charger fault (e.g. battery under-voltage or temperature)
 * Off the dock the LED is off (no battery drain).
 * While an alarm is on but the band has no clock (fw 0.12: after a flat battery), the light
 * alternates with dim blue every poll (5 s): "open the app so the alarm can ring". No buzz: the
 * band may be docked by the bed at night, and a buzz could be taken for the alarm.
 *
 * The dock is seen on DOCK_PG (/PG, low while VIN is good), so the light comes on even when the
 * charger doesn't answer on I2C. A /PG edge re-checks after a short debounce (the pogo contact can
 * bounce); while docked the state is re-read every few seconds, which also re-applies the LED
 * supply's load-switch setting after the charger's 50 s host-mode watchdog resets it.
 */
#include "band.h"
#include "charge_led.h"

#include <zephyr/kernel.h>
#include <zephyr/logging/log.h>

#include "board_io.h"
#include "led.h"
#include "pmic.h"

LOG_MODULE_REGISTER(charge_led, LOG_LEVEL_INF);

#define DEBOUNCE_MS 300
#define POLL_S      5
/* A fault must be read this many times in a row, FAULT_RECHECK_MS apart, before the light turns
 * red. Device test 2026-12-09: red flashed briefly on docking. The charger latches a fault (input
 * under-voltage while the pogo pins settle) that clears when read, so the next read is clean. */
#define FAULT_CONFIRM    3
#define FAULT_RECHECK_MS 1000

/* Kept dim: the band may sit on a bedside dock at night. PWM 0-255 at 5 mA full scale. */
struct rgb {
	uint8_t r, g, b;
};

static const struct rgb COLOUR_OFF = {0, 0, 0};
static const struct rgb COLOUR_CHARGING = {64, 16, 0}; /* amber */
static const struct rgb COLOUR_DONE = {0, 48, 0};      /* green */
static const struct rgb COLOUR_FAULT = {64, 0, 0};     /* red */
static const struct rgb COLOUR_NO_CLOCK = {0, 0, 48};  /* blue, alternating with the above */

static void work_fn(struct k_work *w);
static K_WORK_DELAYABLE_DEFINE(work, work_fn);
static struct gpio_callback pg_cb;
static atomic_t held;
static bool lit;

static struct rgb colour_for(enum pmic_chg_state s)
{
	switch (s) {
	case PMIC_CHG_DONE:
		return COLOUR_DONE;
	case PMIC_CHG_FAULT:
		return COLOUR_FAULT;
	case PMIC_CHG_CHARGING:
	case PMIC_CHG_READY:   /* VIN good but not (yet) charging */
	case PMIC_CHG_UNKNOWN: /* VIN good, charger not answering on I2C */
		return COLOUR_CHARGING;
	case PMIC_CHG_UNDOCKED:
	default:
		return COLOUR_OFF;
	}
}

static const char *const state_names[] = {
	[PMIC_CHG_UNDOCKED] = "off the dock",
	[PMIC_CHG_UNKNOWN] = "docked, charger not answering",
	[PMIC_CHG_READY] = "docked, not charging",
	[PMIC_CHG_CHARGING] = "charging",
	[PMIC_CHG_DONE] = "charge done",
	[PMIC_CHG_FAULT] = "charger fault",
};

static void work_fn(struct k_work *w)
{
	static enum pmic_chg_state last = PMIC_CHG_UNDOCKED;
	static bool first = true;
	static uint8_t fault_reads;
	enum pmic_chg_state s;
	struct rgb c;

	ARG_UNUSED(w);
	if (atomic_get(&held)) {
		return; /* charge_led_hold(false) re-checks */
	}
	s = pmic_charge_state();
	if (s != PMIC_CHG_FAULT) {
		fault_reads = 0;
	} else if (++fault_reads < FAULT_CONFIRM) {
		/* Not confirmed yet: keep the light as it was (amber if just docked) and look again. */
		if (!lit) {
			c = colour_for(PMIC_CHG_UNKNOWN);
			(void)led_set(c.r, c.g, c.b);
			lit = true;
		}
		k_work_reschedule(&work, K_MSEC(FAULT_RECHECK_MS));
		return;
	}
	if (s != last || first) {
		LOG_INF("%s", state_names[s]);
		if (!first) {
			band_power_changed(); /* tell the app now, not at the next 2 min refresh */
		}
		last = s;
		first = false;
	}
	c = colour_for(s);
	if (s != PMIC_CHG_UNDOCKED && band_clock_unknown()) {
		static bool blue;

		blue = !blue;
		if (blue) {
			c = COLOUR_NO_CLOCK;
		}
	}
	if (c.r || c.g || c.b) {
		/* Re-applied each poll: led_set re-checks the LED supply setting on the dock. */
		(void)led_set(c.r, c.g, c.b);
		lit = true;
	} else if (lit) {
		(void)led_set(0, 0, 0);
		lit = false;
	}
	if (s != PMIC_CHG_UNDOCKED) {
		k_work_reschedule(&work, K_SECONDS(POLL_S));
	}
}

static void pg_isr(const struct device *dev, struct gpio_callback *cb, uint32_t pins)
{
	ARG_UNUSED(dev);
	ARG_UNUSED(cb);
	ARG_UNUSED(pins);
	k_work_reschedule(&work, K_MSEC(DEBOUNCE_MS));
}

void charge_led_kick(void)
{
	k_work_reschedule(&work, K_MSEC(DEBOUNCE_MS));
}

void charge_led_hold(bool hold)
{
	atomic_set(&held, hold);
	if (hold) {
		lit = false; /* the other user of the LED turns it off when done */
	} else {
		k_work_reschedule(&work, K_NO_WAIT);
	}
}

int charge_led_init(void)
{
	int err;

	err = gpio_pin_interrupt_configure_dt(&io_dock_pg, GPIO_INT_EDGE_BOTH);
	if (!err) {
		gpio_init_callback(&pg_cb, pg_isr, BIT(io_dock_pg.pin));
		err = gpio_add_callback_dt(&io_dock_pg, &pg_cb);
	}
	if (err) {
		/* Still works from the main loop's battery refresh (every 2 min) and kicks. */
		LOG_WRN("no /PG interrupt (%d)", err);
	}
	k_work_reschedule(&work, K_NO_WAIT);
	return err;
}
