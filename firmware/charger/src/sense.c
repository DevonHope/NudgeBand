#include "sense.h"

#include <math.h>

#define SHUNT_OHM 0.1f
#define INA_GAIN 100.0f
#define TANK_DIV ((100.0f + 10.0f) / 10.0f)
#define TANK_DIODE_V 0.4f   /* 1N4148 at the detector's tiny current */
#define NTC_R25 10000.0f
#define NTC_B 3380.0f
#define NTC_TOP 10000.0f

float sense_raw_to_v(unsigned raw) { return (float)raw * SENSE_VREF / 4095.0f; }

float sense_current_a(float adc_v) { return adc_v / (SHUNT_OHM * INA_GAIN); }

float sense_tank_v(float adc_v)
{
    float v = adc_v * TANK_DIV;
    return v > 0.05f ? v + TANK_DIODE_V : 0.0f;
}

float sense_temp_c(float adc_v)
{
    if (adc_v < 0.02f)
        return 150.0f;   /* NTC shorted or very hot: report hot so the pad stops */
    if (adc_v > SENSE_VREF - 0.02f)
        return -40.0f;   /* NTC open */
    float r = NTC_TOP * adc_v / (SENSE_VREF - adc_v);
    float inv_t = 1.0f / 298.15f + logf(r / NTC_R25) / NTC_B;
    return 1.0f / inv_t - 273.15f;
}
