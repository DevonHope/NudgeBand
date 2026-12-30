#include "control.h"

#include <math.h>
#include <stddef.h>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

void ctl_default_cfg(ctl_cfg_t *cfg)
{
    *cfg = (ctl_cfg_t){
        .vbus_v = 5.0f,
        .f_min_hz = 380e3f, .f_max_hz = 420e3f, .f_step_hz = 2e3f, .f_default_hz = 400e3f,
        .ping_duty = 0.06f, .sweep_duty = 0.08f, .duty_min = 0.04f, .duty_max = 0.5f, .duty_step = 0.02f,
        .hold_margin = 0.04f,
        .ping_period_ms = 2000, .ping_dwell_ms = 20, .sweep_dwell_ms = 3, .ramp_dwell_ms = 60, .hold_dwell_ms = 250,
        .recheck_ms = 30000, .done_ms = 10000, .full_retry_ms = 300000, .fault_retry_ms = 30000, .hot_retry_ms = 60000,
        .presence_frac = 0.12f, .knee_frac = 0.35f,
        .band_min_w = 0.08f, .metal_power_w = 0.6f, .noload_w = 0.04f,
        .i_max_a = 0.25f, .v_tank_max = 30.0f, .t_max_c = 40.0f, .t_resume_c = 35.0f,
    };
}

const char *ctl_state_name(ctl_state_t s)
{
    static const char *n[] = {"ping", "sweep", "ramp", "hold", "fault"};
    return (unsigned)s < sizeof n / sizeof n[0] ? n[s] : "?";
}

const char *ctl_fault_name(ctl_fault_t f)
{
    static const char *n[] = {"none", "too hot", "over-current", "tank over-voltage", "metal on the pad"};
    return (unsigned)f < sizeof n / sizeof n[0] ? n[f] : "?";
}

static float s2(float d) { float s = sinf((float)M_PI * d); return s * s; }

ctl_baseline_t ctl_baseline(const ctl_t *c)
{
    return (ctl_baseline_t){.valid = c->have_base, .i_a = c->base_i, .v_tank = c->base_v};
}

float ctl_empty_power(const ctl_t *c, float duty)
{
    if (!c->have_base)
        return 0.0f;
    return c->cfg.vbus_v * c->base_i * s2(duty) / s2(c->cfg.ping_duty);
}

static bool differs(float a, float ref, float frac)
{
    float r = fabsf(ref) > 1e-6f ? fabsf(ref) : 1e-6f;
    return fabsf(a - ref) / r > frac;
}

static ctl_out_t off(ctl_t *c, uint32_t dwell)
{
    c->out = (ctl_out_t){.en = false, .freq_hz = c->freq, .duty = 0.0f, .dwell_ms = dwell,
                         .green = LED_OFF, .red = LED_OFF};
    return c->out;
}

static ctl_out_t drive(ctl_t *c, float f, float d, uint32_t dwell, ctl_led_t green)
{
    c->out = (ctl_out_t){.en = true, .freq_hz = f, .duty = d, .dwell_ms = dwell, .green = green, .red = LED_OFF};
    return c->out;
}

static ctl_out_t wait_ping(ctl_t *c, uint32_t now)
{
    c->state = CTL_PING;
    uint32_t left = (int32_t)(c->next_ping_ms - now) > 0 ? c->next_ping_ms - now : 0;
    if (left == 0)
        return drive(c, c->freq, c->cfg.ping_duty, c->cfg.ping_dwell_ms, LED_OFF);
    return off(c, left < 100 ? left : 100);   /* wake at least every 100 ms to watch the temperature */
}

static ctl_out_t to_ping(ctl_t *c, uint32_t now, uint32_t delay)
{
    c->next_ping_ms = now + delay;
    return wait_ping(c, now);
}

static ctl_out_t to_fault(ctl_t *c, ctl_fault_t f, uint32_t now)
{
    c->state = CTL_FAULT;
    c->fault = f;
    c->fault_since_ms = now;
    c->charging = false;
    off(c, 200);
    c->out.red = f == FAULT_HOT ? LED_BLINK_SLOW : LED_BLINK_FAST;
    return c->out;
}

static ctl_out_t start_ramp(ctl_t *c, float d0)
{
    c->state = CTL_RAMP;
    c->steps = 0;
    c->max_slope = 0.0f;
    if (d0 < c->cfg.duty_min)
        d0 = c->cfg.duty_min;
    return drive(c, c->freq, d0, c->cfg.ramp_dwell_ms, LED_BLINK_SLOW);
}

static ctl_out_t start_hold(ctl_t *c, float duty, uint32_t now)
{
    c->state = CTL_HOLD;
    c->charging = true;
    c->hold_since_ms = now;
    c->low = false;
    return drive(c, c->freq, duty, c->cfg.hold_dwell_ms, LED_ON);
}

ctl_out_t ctl_init(ctl_t *c, const ctl_cfg_t *cfg, const ctl_baseline_t *stored, uint32_t now_ms)
{
    *c = (ctl_t){0};
    c->cfg = *cfg;
    if (stored && stored->valid) {
        c->have_base = true;
        c->base_i = stored->i_a;
        c->base_v = stored->v_tank;
    }
    c->freq = cfg->f_default_hz;
    c->best_f = cfg->f_default_hz;
    return to_ping(c, now_ms, 0);
}

static ctl_out_t start_sweep(ctl_t *c)
{
    c->state = CTL_SWEEP;
    c->sweep_f = c->cfg.f_min_hz;
    c->best_i = -1.0f;
    return drive(c, c->sweep_f, c->cfg.sweep_duty, c->cfg.sweep_dwell_ms, LED_BLINK_SLOW);
}

/* the ramp is over without a knee: decide what is on the pad */
static ctl_out_t ramp_end(ctl_t *c, float p_over, float duty, uint32_t now)
{
    if (p_over >= c->cfg.band_min_w)                  /* draws power but never flattened: weakly coupled band */
        return start_hold(c, duty, now);
    /* (nearly) no load: a band that has finished charging, or the baseline was learned with something on the pad */
    c->charging = false;
    c->have_full = true;
    c->full_i = c->last_ping_i;
    c->full_v = c->last_ping_v;
    c->full_since_ms = now;
    return to_ping(c, now, c->cfg.ping_period_ms);
}

ctl_out_t ctl_update(ctl_t *c, const ctl_meas_t *m)
{
    const ctl_cfg_t *k = &c->cfg;
    uint32_t now = m->now_ms;
    bool was_on = c->out.en;
    float duty = c->out.duty;

    /* safety, every state */
    if (c->state != CTL_FAULT) {
        if (m->t_c > k->t_max_c)
            return to_fault(c, FAULT_HOT, now);
        if (was_on && m->i_a > k->i_max_a)
            return to_fault(c, FAULT_OVERCURRENT, now);
        if (was_on && m->v_tank > k->v_tank_max && c->state != CTL_RAMP)
            return to_fault(c, FAULT_OVERVOLTAGE, now);
    }

    switch (c->state) {
    case CTL_PING: {
        if (!was_on)
            return wait_ping(c, now);
        c->last_ping_i = m->i_a;
        c->last_ping_v = m->v_tank;
        if (!c->have_base) {
            /* no stored baseline (first power-up): take this ping as the empty pad. If a band was lying on the pad
               it isn't charged until it is lifted off once (that ping is lower and becomes the baseline). */
            c->have_base = true;
            c->base_i = m->i_a;
            c->base_v = m->v_tank;
            return to_ping(c, now, k->ping_period_ms);
        }
        if (m->i_a < c->base_i * (1.0f - k->presence_frac)) {
            /* the empty pad draws the least: its series tank is tuned for the coupled coil, so a band (or metal)
               always raises the ping current. A ping well under the baseline means the baseline was taken with
               something on the pad: start again from this one. */
            c->base_i = m->i_a;
            c->base_v = m->v_tank;
            c->have_full = false;
            c->charging = false;
            return to_ping(c, now, k->ping_period_ms);
        }
        bool obj = differs(m->i_a, c->base_i, k->presence_frac) || differs(m->v_tank, c->base_v, k->presence_frac);
        if (!obj) {
            c->base_i += 0.1f * (m->i_a - c->base_i);     /* follow slow drift (temperature, USB supply) */
            c->base_v += 0.1f * (m->v_tank - c->base_v);
            c->have_full = false;
            c->charging = false;
            return to_ping(c, now, k->ping_period_ms);
        }
        if (c->have_full && !differs(m->i_a, c->full_i, k->presence_frac / 2) &&
            !differs(m->v_tank, c->full_v, k->presence_frac / 2) && now - c->full_since_ms < k->full_retry_ms)
            return to_ping(c, now, k->ping_period_ms);  /* the same full band: look again later */
        return start_sweep(c);
    }
    case CTL_SWEEP:
        if (m->i_a > c->best_i) {
            c->best_i = m->i_a;
            c->best_f = c->sweep_f;
        }
        c->sweep_f += k->f_step_hz;
        if (c->sweep_f > k->f_max_hz + 1.0f) {
            c->freq = c->best_f;
            return start_ramp(c, k->duty_min);
        }
        return drive(c, c->sweep_f, k->sweep_duty, k->sweep_dwell_ms, LED_BLINK_SLOW);

    case CTL_RAMP: {
        float p_over = k->vbus_v * m->i_a - ctl_empty_power(c, duty);
        if (c->steps > 0) {
            float slope = (p_over - c->ramp_p[c->steps - 1]) / k->duty_step;
            if (slope > c->max_slope)
                c->max_slope = slope;
            if (c->steps >= 2 && p_over > k->band_min_w && slope < k->knee_frac * c->max_slope) {
                c->knee_duty = duty;
                float h = duty + k->hold_margin;
                return start_hold(c, h > k->duty_max ? k->duty_max : h, now);
            }
        }
        if (c->steps < CTL_MAX_STEPS)
            c->ramp_p[c->steps++] = p_over;
        if (p_over > k->metal_power_w)
            return to_fault(c, FAULT_METAL, now);
        if (m->v_tank > k->v_tank_max) {                 /* ceiling: back off one step */
            float d = duty - k->duty_step;
            return ramp_end(c, p_over, d < k->duty_min ? k->duty_min : d, now);
        }
        float next = duty + k->duty_step;
        if (next > k->duty_max + 1e-4f)
            return ramp_end(c, p_over, duty, now);
        return drive(c, c->freq, next, k->ramp_dwell_ms, LED_BLINK_SLOW);
    }
    case CTL_HOLD: {
        float p_over = k->vbus_v * m->i_a - ctl_empty_power(c, duty);
        if (p_over > k->metal_power_w)
            return to_fault(c, FAULT_METAL, now);
        if (p_over < k->noload_w) {
            if (!c->low) {
                c->low = true;
                c->low_since_ms = now;
            } else if (now - c->low_since_ms >= k->done_ms) {
                c->charging = false;                      /* band full or lifted off: ping again */
                return to_ping(c, now, 0);
            }
        } else {
            c->low = false;
        }
        if (now - c->hold_since_ms >= k->recheck_ms)
            return start_ramp(c, c->knee_duty - 0.12f);
        return drive(c, c->freq, duty, k->hold_dwell_ms, LED_ON);
    }
    case CTL_FAULT: {
        uint32_t since = now - c->fault_since_ms;
        bool ok = c->fault == FAULT_HOT ? (m->t_c < k->t_resume_c && since >= k->hot_retry_ms)
                                        : since >= k->fault_retry_ms;
        if (ok) {
            c->fault = FAULT_NONE;
            return to_ping(c, now, 0);
        }
        return c->out;
    }
    }
    return off(c, 100);
}
