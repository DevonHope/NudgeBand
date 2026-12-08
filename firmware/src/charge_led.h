/* Charging light: shows the dock/charge state on the LED while the band is on the dock. */
#ifndef NUDGEBAND_CHARGE_LED_H
#define NUDGEBAND_CHARGE_LED_H

#include <stdbool.h>

/* Watch DOCK_PG (/PG) and start showing the charge state. Call after pmic_init() and led_init(). */
int charge_led_init(void);

/* Re-check the dock and charge state now (debounced). */
void charge_led_kick(void);

/* Pause the charging light while something else uses the LED (identify blink). Resuming re-checks. */
void charge_led_hold(bool hold);

#endif
