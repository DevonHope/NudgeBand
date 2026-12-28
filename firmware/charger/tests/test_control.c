/* Host tests for the charger controller against a simple pad + band model.
 *   make -C firmware/charger/tests */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>

#include "control.h"
#include "sense.h"

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

static int fails;
#define CHECK(c, ...) do { if (!(c)) { fails++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

typedef enum { PAD_EMPTY, PAD_BAND_CHARGING, PAD_BAND_FULL, PAD_COIN } pad_t;

typedef struct {
    pad_t what;
    float temp_c;
    float f_res;      /* tank resonance with the band on */
    float vrect;      /* last receiver rectified voltage (for checks) */
} plant_t;

static float s1(float d) { return sinf((float)M_PI * d); }

/* supply current for a drive setting */
static float plant_current(plant_t *p, const ctl_out_t *o)
{
    p->vrect = 0;
    if (!o->en)
        return 0.0f;
    float s = s1(o->duty), s2 = s * s;
    const float iq = 0.004f, a = 0.06f;   /* empty pad: 0.3 W of losses at full drive */
    switch (p->what) {
    case PAD_EMPTY:
        return iq + a * s2;
    case PAD_COIN:
        return iq + a * 1.3f * s2 + 0.45f * s2;           /* eddy losses grow with the field, no knee */
    case PAD_BAND_CHARGING:
    case PAD_BAND_FULL: {
        float df = (o->freq_hz - p->f_res) / 8e3f;
        float gain = 1.0f / (1.0f + df * df);
        float voc = 16.0f * s * gain;                      /* receiver open-circuit rectified voltage */
        float prx;
        if (p->what == PAD_BAND_FULL) {
            prx = voc * 0.001f;                            /* LDO + BQ quiescent */
            p->vrect = voc;
        } else if (voc < 5.3f) {
            p->vrect = voc * 0.85f;
            prx = 0.14f * (voc / 5.3f) * (voc / 5.3f);     /* below regulation: like a resistor */
        } else {
            p->vrect = voc * 0.92f;
            prx = p->vrect * 0.03f;                        /* LDO regulating: 30 mA at VRECT */
        }
        return iq + a * 1.5f * s2 + prx / 0.7f / 5.0f;     /* band brings the tank closer to resonance */
    }
    }
    return 0;
}

typedef struct { ctl_t c; plant_t p; ctl_out_t o; uint32_t t; } sim_t;

static void sim_init_stored(sim_t *s, pad_t what, const ctl_baseline_t *stored)
{
    ctl_cfg_t cfg;
    ctl_default_cfg(&cfg);
    s->p = (plant_t){.what = what, .temp_c = 25.0f, .f_res = 396e3f};
    s->t = 0;
    s->o = ctl_init(&s->c, &cfg, stored, 0);
}

static void sim_init(sim_t *s, pad_t what) { sim_init_stored(s, what, NULL); }

/* run until t_end; returns the max duty driven */
static float sim_run(sim_t *s, uint32_t t_end)
{
    float dmax = 0;
    while (s->t < t_end) {
        s->t += s->o.dwell_ms ? s->o.dwell_ms : 1;
        ctl_meas_t m = {.i_a = plant_current(&s->p, &s->o), .v_tank = s->o.en ? 20.0f * s1(s->o.duty) : 0,
                        .t_c = s->p.temp_c, .now_ms = s->t};
        if (s->o.en && s->o.duty > dmax)
            dmax = s->o.duty;
        s->o = ctl_update(&s->c, &m);
    }
    return dmax;
}

static void test_sense(void)
{
    CHECK(fabsf(sense_current_a(1.0f) - 0.1f) < 1e-6f, "1 V = 0.1 A");
    CHECK(fabsf(sense_tank_v(1.0f) - 11.4f) < 1e-4f, "tank 1 V -> 11.4 V");
    CHECK(fabsf(sense_temp_c(1.65f) - 25.0f) < 0.1f, "NTC at half supply = 25 C, got %f", sense_temp_c(1.65f));
    CHECK(sense_temp_c(0.0f) > 100.0f, "shorted NTC reads hot");
    float t40 = sense_temp_c(3.3f * 5810.0f / (10000.0f + 5810.0f));   /* 10k B3380 at 40 C is about 5.81k */
    CHECK(fabsf(t40 - 40.0f) < 1.0f, "NTC 40 C, got %f", t40);
}

static void test_empty_pad(void)
{
    sim_t s;
    sim_init(&s, PAD_EMPTY);
    float dmax = sim_run(&s, 120000);
    CHECK(s.c.state == CTL_PING, "empty pad stays in ping, got %s", ctl_state_name(s.c.state));
    CHECK(dmax <= s.c.cfg.ping_duty + 1e-6f, "empty pad only pings (max duty %f)", dmax);
    CHECK(!s.c.charging && s.o.green == LED_OFF && s.o.red == LED_OFF, "LEDs off on the empty pad");
}

static void test_band_charges_then_full(void)
{
    sim_t s;
    sim_init(&s, PAD_EMPTY);
    sim_run(&s, 10000);
    s.p.what = PAD_BAND_CHARGING;
    sim_run(&s, 16000);
    CHECK(s.c.state == CTL_HOLD, "band placed -> hold, got %s", ctl_state_name(s.c.state));
    CHECK(s.o.green == LED_ON, "green on while charging");
    CHECK(fabsf(s.c.freq - 396e3f) <= 2e3f, "sweep found the resonance, got %.0f", s.c.freq);
    CHECK(s.p.vrect > 5.3f && s.p.vrect < 9.0f, "VRECT held just above regulation, got %.2f", s.p.vrect);
    sim_run(&s, 100000);                     /* rechecks every 30 s keep it charging */
    CHECK(s.c.state == CTL_HOLD || s.c.state == CTL_RAMP, "still charging after rechecks, got %s", ctl_state_name(s.c.state));
    s.p.what = PAD_BAND_FULL;
    sim_run(&s, 140000);
    CHECK(s.c.state == CTL_PING && !s.c.charging, "full band -> ping, got %s", ctl_state_name(s.c.state));
    float dmax = sim_run(&s, 200000);
    CHECK(dmax <= s.c.cfg.ping_duty + 1e-6f, "full band is not re-ramped every ping (max duty %f)", dmax);
    sim_run(&s, 500000);                     /* after full_retry_ms it looks again, still full */
    CHECK(s.c.state == CTL_PING, "full band, later look: back to ping, got %s", ctl_state_name(s.c.state));
    s.p.what = PAD_EMPTY;                    /* lifted off */
    sim_run(&s, 520000);
    CHECK(s.c.state == CTL_PING && !s.c.have_full, "band lifted: plain ping, got %s full %d", ctl_state_name(s.c.state), s.c.have_full);
}

static void test_band_at_boot(void)
{
    /* with the empty-pad baseline saved from an earlier run: charged at once */
    sim_t e;
    sim_init(&e, PAD_EMPTY);
    sim_run(&e, 10000);
    ctl_baseline_t saved = ctl_baseline(&e.c);
    CHECK(saved.valid, "baseline learned on the empty pad");
    sim_t s;
    sim_init_stored(&s, PAD_BAND_CHARGING, &saved);
    sim_run(&s, 6000);
    CHECK(s.c.state == CTL_HOLD, "band on the pad at power-up (saved baseline) gets charged, got %s", ctl_state_name(s.c.state));

    /* first power-up ever, band already on the pad: charged after it is lifted off once */
    sim_init(&s, PAD_BAND_CHARGING);
    sim_run(&s, 20000);
    CHECK(s.c.state == CTL_PING, "first power-up with a band: waits, got %s", ctl_state_name(s.c.state));
    s.p.what = PAD_EMPTY;
    sim_run(&s, 30000);
    s.p.what = PAD_BAND_CHARGING;            /* the baseline must have moved to the empty pad */
    sim_run(&s, 38000);
    CHECK(s.c.state == CTL_HOLD, "band put back is seen and charged, got %s", ctl_state_name(s.c.state));
}

static void test_coin(void)
{
    sim_t s;
    sim_init(&s, PAD_EMPTY);
    sim_run(&s, 10000);
    s.p.what = PAD_COIN;
    sim_run(&s, 15000);
    CHECK(s.c.state == CTL_FAULT && s.c.fault == FAULT_METAL, "coin -> metal fault, got %s / %s",
          ctl_state_name(s.c.state), ctl_fault_name(s.c.fault));
    CHECK(!s.o.en && s.o.red == LED_BLINK_FAST, "drive off, red blinks fast");
}

static void test_hot(void)
{
    sim_t s;
    sim_init(&s, PAD_EMPTY);
    sim_run(&s, 10000);
    s.p.what = PAD_BAND_CHARGING;
    sim_run(&s, 16000);
    s.p.temp_c = 45.0f;
    sim_run(&s, 16500);
    CHECK(s.c.state == CTL_FAULT && s.c.fault == FAULT_HOT && !s.o.en, "too hot -> drive off");
    CHECK(s.o.red == LED_BLINK_SLOW, "red blinks slowly when hot");
    sim_run(&s, 100000);
    CHECK(s.c.state == CTL_FAULT, "stays off while hot");
    s.p.temp_c = 30.0f;
    sim_run(&s, 130000);
    CHECK(s.c.state == CTL_HOLD, "cooled down -> charges again, got %s", ctl_state_name(s.c.state));
}

int main(void)
{
    test_sense();
    test_empty_pad();
    test_band_charges_then_full();
    test_band_at_boot();
    test_coin();
    test_hot();
    if (fails) {
        printf("%d check(s) failed\n", fails);
        return 1;
    }
    printf("charger control: all tests passed\n");
    return 0;
}
