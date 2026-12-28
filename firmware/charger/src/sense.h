/* Charger rev A: ADC readings to physical units (hardware/charger/rev-a/pcb/scripts/parts.py). Pure C, host-tested. */
#ifndef CHARGER_SENSE_H
#define CHARGER_SENSE_H

#define SENSE_VREF 3.3f

/* ADC0 (GPIO26): INA180A3 (x100) across R20 0.1 ohm -> 10 V/A. Returns amps. */
float sense_current_a(float adc_v);
/* ADC1 (GPIO27): 1N4148 peak detector at the coil, R23 100k / R24 10k (11:1). Returns tank peak volts. */
float sense_tank_v(float adc_v);
/* ADC2 (GPIO28): R25 10k to 3.3 V, TH1 10k B3380 NTC to GND. Returns degrees C (very low/high readings clamp). */
float sense_temp_c(float adc_v);
/* 12-bit raw count to volts */
float sense_raw_to_v(unsigned raw);

#endif
