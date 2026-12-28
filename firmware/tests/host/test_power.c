/* Power plan (src/power.c): sensor, advertising speed and battery reading cadence. */
#include <stdint.h>

#include "power.h"
#include "test.h"

#define NOW 1800000000u

static struct power_in day(void)
{
	struct power_in in = {0};

	in.now_utc = NOW;
	in.night_start_utc = NOW + 6u * 3600u;
	in.uptime_s = 100000;
	in.since_undock_s = UINT32_MAX;
	in.since_flag_s = UINT32_MAX;
	return in;
}

void test_power(void)
{
	struct power_plan p;
	struct power_in in = day();

	/* Daytime, nothing going on: everything slow and off. */
	power_plan(&in, &p);
	CHECK(!p.sensor_on);
	CHECK(!p.adv_fast);
	CHECK(p.battery_every_epochs == POWER_BATTERY_IDLE_EPOCHS);

	/* Sensor starts a little before the night, so the first logged epoch is whole. */
	in.now_utc = in.night_start_utc - POWER_SENSOR_LEAD_S - 1;
	power_plan(&in, &p);
	CHECK(!p.sensor_on);
	in.now_utc = in.night_start_utc - POWER_SENSOR_LEAD_S;
	power_plan(&in, &p);
	CHECK(p.sensor_on);
	/* ... but not on the dock (not worn). */
	in.docked = true;
	power_plan(&in, &p);
	CHECK(!p.sensor_on);
	CHECK(p.battery_every_epochs == 1);

	/* Night open: on, even docked (the night carries on; docked epochs log as no data). */
	in = day();
	in.night_open = true;
	in.docked = true;
	power_plan(&in, &p);
	CHECK(p.sensor_on);
	CHECK(!p.adv_fast); /* tracking, before the window: slow */

	/* Window / ringing / done: fast advertising for the Stop popup and the night sync. */
	in = day();
	in.night_open = true;
	in.around_alarm = true;
	power_plan(&in, &p);
	CHECK(p.adv_fast);
	in.ringing = true;
	in.night_open = false;
	power_plan(&in, &p);
	CHECK(p.sensor_on); /* move to stop and the motor check need it */

	/* Any buzz or the debug motion stream turns the sensor on in the day. */
	in = day();
	in.buzzing = true;
	power_plan(&in, &p);
	CHECK(p.sensor_on);
	in = day();
	in.streaming = true;
	power_plan(&in, &p);
	CHECK(p.sensor_on);

	/* No clock or no alarm: no night coming, sensor off. */
	in = day();
	in.now_utc = 0;
	power_plan(&in, &p);
	CHECK(!p.sensor_on);
	in = day();
	in.night_start_utc = 0;
	power_plan(&in, &p);
	CHECK(!p.sensor_on);

	/* Fast advertising after boot, after undocking and for a while after a sync flag goes up. */
	in = day();
	in.uptime_s = POWER_FAST_AFTER_EVENT_S - 1;
	power_plan(&in, &p);
	CHECK(p.adv_fast);
	in = day();
	in.since_undock_s = POWER_FAST_AFTER_EVENT_S - 1;
	power_plan(&in, &p);
	CHECK(p.adv_fast);
	in.since_undock_s = POWER_FAST_AFTER_EVENT_S;
	power_plan(&in, &p);
	CHECK(!p.adv_fast);
	in = day();
	in.since_flag_s = POWER_FAST_FLAG_S - 1;
	power_plan(&in, &p);
	CHECK(p.adv_fast);
	in.since_flag_s = POWER_FAST_FLAG_S;
	power_plan(&in, &p);
	CHECK(!p.adv_fast);

	/* No clock with an alarm on: fast until the phone sets it. */
	in = day();
	in.clock_unknown = true;
	power_plan(&in, &p);
	CHECK(p.adv_fast);

	/* Connected: battery every epoch for the app. */
	in = day();
	in.connected = true;
	power_plan(&in, &p);
	CHECK(p.battery_every_epochs == 1);
}
