/* Bluetooth firmware updates: MCUmgr (SMP) over Bluetooth into MCUboot's second slot. */
#ifndef NUDGEBAND_DFU_H
#define NUDGEBAND_DFU_H

/*
 * Call once after ble_init() (settings are loaded by then): registers the update rules, puts the
 * clock back if this boot follows an update restart, and logs whether the running image is
 * confirmed. No-op in builds without MCUboot.
 */
void dfu_init(void);

#endif
