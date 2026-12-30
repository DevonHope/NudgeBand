/* NudgeBand charger rev A firmware (RP2040, Pico SDK 2.x). Board: hardware/charger/rev-a/pcb.
 *
 * GPIO2 / GPIO3  bridge legs (UCC27524 INA / INB): PWM slice 1, phase-correct; A high for d of the period round
 *                the counter's bottom, B (inverted output) for d round its top, so the coil sees a three-level wave.
 * GPIO4          driver enable (R22 holds it low until this runs)
 * GPIO16 / 17    green (charging) / red (fault) LEDs, active high
 * GPIO26 / 27 / 28  ADC0 supply current, ADC1 tank peak voltage, ADC2 pad NTC
 *
 * The control logic is src/control.c (host-tested in tests/). This file only drives the pins, reads the ADC, keeps
 * the empty-pad baseline in the last flash sector, and prints a status line over USB serial once a second.
 * USB serial commands: b = restart into the RPI-RP2 boot drive (or open the port at 1200 baud),
 *                      c = forget the empty-pad baseline (lift the band off first), s = print the settings. */
#include <stddef.h>
#include <stdio.h>
#include <string.h>

#include "control.h"
#include "hardware/adc.h"
#include "hardware/clocks.h"
#include "hardware/flash.h"
#include "hardware/gpio.h"
#include "hardware/pwm.h"
#include "pico/bootrom.h"
#include "pico/flash.h"
#include "pico/stdlib.h"
#include "sense.h"

#define PIN_INA 2
#define PIN_INB 3
#define PIN_EN 4
#define PIN_LED_GREEN 16
#define PIN_LED_RED 17
#define ADC_ISENSE 0
#define ADC_TANK 1
#define ADC_TEMP 2

#define STORE_OFFSET (PICO_FLASH_SIZE_BYTES - FLASH_SECTOR_SIZE)
#define STORE_MAGIC 0x4E424331u   /* "NBC1" */
#define SAVE_MIN_GAP_MS (10u * 60u * 1000u)

typedef struct {
    uint32_t magic;
    float i_a, v_tank;
    uint32_t check;
} store_t;

static uint slice;
static volatile ctl_led_t led_mode[2];

/* ------------------------------------------------------------------ drive */
static void drive_init(void)
{
    gpio_init(PIN_EN);
    gpio_set_dir(PIN_EN, GPIO_OUT);
    gpio_put(PIN_EN, 0);
    gpio_set_function(PIN_INA, GPIO_FUNC_PWM);
    gpio_set_function(PIN_INB, GPIO_FUNC_PWM);
    slice = pwm_gpio_to_slice_num(PIN_INA);
    pwm_config cfg = pwm_get_default_config();
    pwm_config_set_phase_correct(&cfg, true);
    pwm_config_set_clkdiv_int(&cfg, 1);
    pwm_config_set_output_polarity(&cfg, false, true);   /* B inverted: high while counter >= CC_B */
    pwm_config_set_wrap(&cfg, 155);
    pwm_init(slice, &cfg, false);
    pwm_set_both_levels(slice, 0, 156);                  /* both legs low */
    pwm_set_enabled(slice, true);
}

static void drive_apply(const ctl_out_t *o)
{
    uint32_t sys = clock_get_hz(clk_sys);
    uint32_t n = (uint32_t)((float)sys / (2.0f * o->freq_hz) + 0.5f);   /* counts per half period (TOP + 1) */
    if (n < 16)
        n = 16;
    if (n > 65535)
        n = 65535;
    float d = o->en ? o->duty : 0.0f;
    if (d < 0.0f)
        d = 0.0f;
    if (d > 0.5f)
        d = 0.5f;
    uint32_t cc = (uint32_t)(d * (float)n + 0.5f);
    pwm_set_wrap(slice, (uint16_t)(n - 1));
    pwm_set_both_levels(slice, (uint16_t)cc, (uint16_t)(n - cc));
    gpio_put(PIN_EN, o->en && cc > 0);
}

/* ------------------------------------------------------------------ sense */
static float adc_avg_v(uint input, int n)
{
    adc_select_input(input);
    (void)adc_read();
    uint32_t sum = 0;
    for (int i = 0; i < n; i++)
        sum += adc_read();
    return sense_raw_to_v((unsigned)(sum / (uint32_t)n));
}

static ctl_meas_t measure(void)
{
    ctl_meas_t m;
    m.i_a = sense_current_a(adc_avg_v(ADC_ISENSE, 256));
    m.v_tank = sense_tank_v(adc_avg_v(ADC_TANK, 64));
    m.t_c = sense_temp_c(adc_avg_v(ADC_TEMP, 32));
    m.now_ms = to_ms_since_boot(get_absolute_time());
    return m;
}

/* ------------------------------------------------------------------ LEDs */
static bool led_tick(repeating_timer_t *t)
{
    (void)t;
    static uint32_t n;
    n++;
    const uint pins[2] = {PIN_LED_GREEN, PIN_LED_RED};
    for (int i = 0; i < 2; i++) {
        bool on = false;
        switch (led_mode[i]) {
        case LED_OFF: on = false; break;
        case LED_ON: on = true; break;
        case LED_BLINK_SLOW: on = (n % 20) < 10; break;   /* 1 Hz */
        case LED_BLINK_FAST: on = (n % 4) < 2; break;     /* 5 Hz */
        }
        gpio_put(pins[i], on);
    }
    return true;
}

/* ------------------------------------------------------------------ baseline in flash */
static uint32_t store_check(const store_t *s)
{
    const uint8_t *p = (const uint8_t *)s;
    uint32_t h = 2166136261u;
    for (size_t i = 0; i < offsetof(store_t, check); i++)
        h = (h ^ p[i]) * 16777619u;
    return h;
}

static bool store_load(ctl_baseline_t *b)
{
    const store_t *s = (const store_t *)(XIP_BASE + STORE_OFFSET);
    if (s->magic != STORE_MAGIC || s->check != store_check(s))
        return false;
    *b = (ctl_baseline_t){.valid = true, .i_a = s->i_a, .v_tank = s->v_tank};
    return true;
}

static void store_write_cb(void *param)
{
    flash_range_erase(STORE_OFFSET, FLASH_SECTOR_SIZE);
    if (param)
        flash_range_program(STORE_OFFSET, (const uint8_t *)param, FLASH_PAGE_SIZE);
}

static void store_save(const ctl_baseline_t *b)
{
    static uint8_t page[FLASH_PAGE_SIZE];
    memset(page, 0xFF, sizeof page);
    if (b && b->valid) {
        store_t s = {.magic = STORE_MAGIC, .i_a = b->i_a, .v_tank = b->v_tank};
        s.check = store_check(&s);
        memcpy(page, &s, sizeof s);
        flash_safe_execute(store_write_cb, page, 1000);
    } else {
        flash_safe_execute(store_write_cb, NULL, 1000);
    }
}

static bool moved(float a, float b) { return b == 0.0f || (a - b) / b > 0.05f || (b - a) / b > 0.05f; }

/* ------------------------------------------------------------------ main */
int main(void)
{
    stdio_init_all();
    const uint leds[2] = {PIN_LED_GREEN, PIN_LED_RED};
    for (int i = 0; i < 2; i++) {
        gpio_init(leds[i]);
        gpio_set_dir(leds[i], GPIO_OUT);
        gpio_put(leds[i], 0);
    }
    drive_init();
    adc_init();
    adc_gpio_init(26);
    adc_gpio_init(27);
    adc_gpio_init(28);
    static repeating_timer_t led_timer;
    add_repeating_timer_ms(50, led_tick, NULL, &led_timer);

    ctl_cfg_t cfg;
    ctl_default_cfg(&cfg);
    ctl_baseline_t saved = {0};
    bool have_saved = store_load(&saved);
    static ctl_t c;
    ctl_out_t o = ctl_init(&c, &cfg, have_saved ? &saved : NULL, to_ms_since_boot(get_absolute_time()));
    uint32_t last_print = 0, last_save = 0;
    ctl_meas_t m = {0};

    for (;;) {
        drive_apply(&o);
        led_mode[0] = o.green;
        led_mode[1] = o.red;
        sleep_ms(o.dwell_ms ? o.dwell_ms : 1);
        m = measure();
        o = ctl_update(&c, &m);
        if (!o.en)
            drive_apply(&o);   /* switch off at once, before any printing */

        /* keep the empty-pad baseline once it has moved, at most every 10 minutes, only while idle */
        ctl_baseline_t b = ctl_baseline(&c);
        if (b.valid && c.state == CTL_PING && !o.en && m.now_ms - last_save > SAVE_MIN_GAP_MS &&
            (!have_saved || moved(b.i_a, saved.i_a) || moved(b.v_tank, saved.v_tank))) {
            store_save(&b);
            saved = b;
            have_saved = true;
            last_save = m.now_ms;
        }

        if (m.now_ms - last_print >= 1000) {
            last_print = m.now_ms;
            printf("%s%s%s f %.1f kHz d %.2f | %.0f mA %.2f W | tank %.1f V | pad %.1f C | base %.1f mA\n",
                   ctl_state_name(c.state), c.state == CTL_FAULT ? ": " : "",
                   c.state == CTL_FAULT ? ctl_fault_name(c.fault) : "", c.out.freq_hz / 1e3f, c.out.duty,
                   m.i_a * 1e3f, m.i_a * cfg.vbus_v, m.v_tank, m.t_c, c.base_i * 1e3f);
        }
        int ch = getchar_timeout_us(0);
        if (ch == 'b') {
            o.en = false;
            drive_apply(&o);
            reset_usb_boot(0, 0);
        } else if (ch == 'c') {
            store_save(NULL);
            have_saved = false;
            o = ctl_init(&c, &cfg, NULL, to_ms_since_boot(get_absolute_time()));
            printf("baseline forgotten: the next ping (pad empty!) becomes the new one\n");
        } else if (ch == 's') {
            printf("f %.0f-%.0f kHz, ping d %.2f every %lu ms, knee %.2f, band min %.2f W, metal %.2f W, "
                   "I max %.2f A, tank max %.0f V, pad max %.0f C\n", cfg.f_min_hz / 1e3f, cfg.f_max_hz / 1e3f,
                   cfg.ping_duty, (unsigned long)cfg.ping_period_ms, cfg.knee_frac, cfg.band_min_w,
                   cfg.metal_power_w, cfg.i_max_a, cfg.v_tank_max, cfg.t_max_c);
        }
    }
}
