/* NudgeBand Bluetooth service (docs/ble-protocol.md). */
#ifndef NUDGEBAND_BLE_H
#define NUDGEBAND_BLE_H

#include <stdbool.h>

int ble_init(void);

/* Tell a subscribed phone that Status changed. */
void ble_status_changed(void);

/* Advertise that the band wants the phone to set its time (see protocol.h). */
void ble_set_time_sync_wanted(bool want);

/* Send motion samples to the app if it asked for them (Motion notifications). */
struct accel_sample;
void ble_motion_send(const struct accel_sample *s, int n);

#endif
