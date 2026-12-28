#include "power.h"

static bool sensor_needed(const struct power_in *in)
{
	if (in->night_open || in->ringing || in->buzzing || in->streaming) {
		return true;
	}
	/* Docked: not worn, the night logs "no data" anyway. */
	if (in->docked) {
		return false;
	}
	return in->now_utc && in->night_start_utc &&
	       in->now_utc + POWER_SENSOR_LEAD_S >= in->night_start_utc;
}

void power_plan(const struct power_in *in, struct power_plan *out)
{
	out->sensor_on = sensor_needed(in);
	out->adv_fast = in->around_alarm || in->ringing || in->clock_unknown || in->uptime_s < POWER_FAST_AFTER_EVENT_S ||
			in->since_undock_s < POWER_FAST_AFTER_EVENT_S ||
			in->since_flag_s < POWER_FAST_FLAG_S;
	out->battery_every_epochs = (in->connected || in->docked) ? 1 : POWER_BATTERY_IDLE_EPOCHS;
}
