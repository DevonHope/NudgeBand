/* Charger rev A control: when to drive the coil and how hard. Pure C, no hardware; host-tested (../tests).
 *
 * The driver is a full bridge (UCC27524 outputs A and B) on a series-tuned tank. Power is set by the duty d of each
 * leg (0..0.5): leg A is high for d of the period centred on one half-cycle, leg B for d centred on the other, so the
 * coil sees a three-level wave whose fundamental scales with sin(pi * d). d = 0.5 is a full square wave.
 *
 * The loop: the caller applies ctl_out_t (enable, frequency, duty), waits dwell_ms, measures, and passes the
 * measurement back to ctl_update(), which returns the next output.
 *
 *   PING   every ping_period_ms drive at ping_duty for ping_dwell_ms. A ping that differs from the learned empty-pad
 *          baseline (current or tank voltage) means something is on the pad -> SWEEP.
 *   SWEEP  find the frequency with the most coil current at sweep_duty (the tank's resonance with the band on it).
 *   RAMP   raise the duty step by step, measuring input power. A band's charger draws a fixed current, so power
 *          climbs steeply until the band's LDO regulates and then flattens: hold a small margin above that knee.
 *          Power that keeps climbing with no knee past metal_power_w is a foreign object (a coin, a key) -> FAULT.
 *          Power that never rises above the empty-pad losses means a band that has finished charging, or nothing.
 *   HOLD   keep the duty; re-run the ramp every recheck_ms. Input power back near the empty-pad losses for
 *          done_ms -> the band is full (or gone): back to PING.
 *   FAULT  drive off. Pad too hot (until it cools), over-current, tank over-voltage, or metal; retry later.
 */
#ifndef CHARGER_CONTROL_H
#define CHARGER_CONTROL_H

#include <stdbool.h>
#include <stdint.h>

typedef enum { CTL_PING, CTL_SWEEP, CTL_RAMP, CTL_HOLD, CTL_FAULT } ctl_state_t;
typedef enum { FAULT_NONE, FAULT_HOT, FAULT_OVERCURRENT, FAULT_OVERVOLTAGE, FAULT_METAL } ctl_fault_t;
typedef enum { LED_OFF, LED_ON, LED_BLINK_SLOW, LED_BLINK_FAST } ctl_led_t;

typedef struct {
    float vbus_v;            /* USB supply, for power = vbus * current */
    float f_min_hz, f_max_hz, f_step_hz, f_default_hz;
    float ping_duty, sweep_duty, duty_min, duty_max, duty_step, hold_margin;
    uint32_t ping_period_ms, ping_dwell_ms, sweep_dwell_ms, ramp_dwell_ms, hold_dwell_ms;
    uint32_t recheck_ms, done_ms, full_retry_ms, fault_retry_ms, hot_retry_ms;
    float presence_frac;     /* ping differs from baseline by this fraction -> object */
    float knee_frac;         /* slope below this fraction of the steepest slope seen -> knee */
    float band_min_w;        /* knee only counts above this much power over the empty-pad losses */
    float metal_power_w;     /* no knee and more than this over the empty-pad losses -> metal */
    float noload_w;          /* within this of the empty-pad losses -> no load */
    float i_max_a, v_tank_max, t_max_c, t_resume_c;
} ctl_cfg_t;

typedef struct {
    float i_a;       /* supply current */
    float v_tank;    /* coil peak voltage */
    float t_c;       /* pad temperature */
    uint32_t now_ms;
} ctl_meas_t;

/* empty-pad ping signature; the caller keeps it in flash so a band already on the pad at power-up is seen */
typedef struct {
    bool valid;
    float i_a, v_tank;
} ctl_baseline_t;

typedef struct {
    bool en;
    float freq_hz;
    float duty;
    uint32_t dwell_ms;
    ctl_led_t green, red;
} ctl_out_t;

#define CTL_MAX_STEPS 64

typedef struct {
    ctl_cfg_t cfg;
    ctl_state_t state;
    ctl_fault_t fault;
    ctl_out_t out;
    /* empty-pad baseline at ping_duty */
    bool have_base;
    float base_i, base_v;
    /* signature of a band that was full at the last ramp (so we don't re-ramp every ping) */
    bool have_full;
    float full_i, full_v;
    uint32_t full_since_ms;
    float last_ping_i, last_ping_v;
    /* sweep */
    float sweep_f, best_f, best_i;
    /* ramp */
    int steps;
    float ramp_p[CTL_MAX_STEPS];
    float max_slope;
    float knee_duty;
    float freq;
    /* hold */
    uint32_t hold_since_ms, low_since_ms;
    bool low;
    uint32_t fault_since_ms;
    uint32_t next_ping_ms;
    bool charging;   /* last ramp found a band that draws power */
} ctl_t;

void ctl_default_cfg(ctl_cfg_t *cfg);
/* start in PING (the first ping goes out at once); stored may be NULL. Returns the first output. */
ctl_out_t ctl_init(ctl_t *c, const ctl_cfg_t *cfg, const ctl_baseline_t *stored, uint32_t now_ms);
/* current empty-pad baseline (save it when it has moved, see main.c) */
ctl_baseline_t ctl_baseline(const ctl_t *c);
/* the measurement taken with the previous output, after its dwell; returns the next output */
ctl_out_t ctl_update(ctl_t *c, const ctl_meas_t *m);
/* empty-pad input power expected at duty d (losses scale with the coil current squared) */
float ctl_empty_power(const ctl_t *c, float duty);
const char *ctl_state_name(ctl_state_t s);
const char *ctl_fault_name(ctl_fault_t f);

#endif
