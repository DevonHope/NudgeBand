#include "sleeplog_store.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <zephyr/kernel.h>
#include <zephyr/logging/log.h>
#include <zephyr/settings/settings.h>
#include <zephyr/sys/byteorder.h>

LOG_MODULE_REGISTER(sleeplog, LOG_LEVEL_INF);

#define CHUNK      240 /* epochs per flash write (2 h, 480 bytes) */
#define N_CHUNKS   ((SLEEPLOG_MAX_EPOCHS + CHUNK - 1) / CHUNK)
#define HDR_FIXED  7
#define HDR_MAX    (HDR_FIXED + SLEEPLOG_MAX_EVENTS * 6)
#define KEY_LEN    24

static K_MUTEX_DEFINE(store_lock);

static struct sleeplog_night cur; /* the open night */
static bool open;
static uint8_t cur_slot;
static uint8_t next_slot;
static uint16_t slot_n[SLEEPLOG_NIGHTS]; /* epochs per slot, from the headers */
static uint16_t saved_upto;              /* epochs of cur already in flash */

static struct sleeplog_night tmp; /* a night loaded for LOG_READ */

/*
 * Flash writes asked for from other threads run on the system work queue. Events and LOG_CLEAR
 * arrive on the Bluetooth thread (Dismiss, LOG_CLEAR), whose stack is too small for a settings
 * write (fw 0.10 device test: stack overflow in the BT RX work queue after Stop alarm).
 */
static bool hdr_dirty;
static bool clear_pending;
static uint32_t clear_start_utc;
static void flush_fn(struct k_work *w);
static K_WORK_DEFINE(flush_work, flush_fn);

/* ---- flash ---- */

static void key_hdr(char *k, uint8_t slot)
{
	snprintk(k, KEY_LEN, "nblog/%u/h", slot);
}

static void key_chunk(char *k, uint8_t slot, uint8_t c)
{
	snprintk(k, KEY_LEN, "nblog/%u/c%u", slot, c);
}

static void save_header(void)
{
	uint8_t buf[HDR_MAX];
	char k[KEY_LEN];

	sys_put_le32(cur.start_utc, &buf[0]);
	sys_put_le16(cur.n, &buf[4]);
	buf[6] = cur.n_events;
	for (uint8_t i = 0; i < cur.n_events; i++) {
		sys_put_le32(cur.events[i].utc, &buf[HDR_FIXED + 6 * i]);
		buf[HDR_FIXED + 6 * i + 4] = cur.events[i].code;
		buf[HDR_FIXED + 6 * i + 5] = cur.events[i].arg;
	}
	key_hdr(k, cur_slot);
	if (settings_save_one(k, buf, HDR_FIXED + 6u * cur.n_events)) {
		LOG_WRN("night header not saved");
	}
	slot_n[cur_slot] = cur.n;
	hdr_dirty = false;
}

/* Writes the chunks holding epochs saved_upto ... n-1 (the last one may be partial). */
static void save_chunks(void)
{
	char k[KEY_LEN];

	while (saved_upto < cur.n) {
		uint8_t c = saved_upto / CHUNK;
		uint16_t first = (uint16_t)c * CHUNK;
		uint16_t count = MIN(cur.n - first, CHUNK);
		uint8_t buf[CHUNK * 2];

		for (uint16_t i = 0; i < count; i++) {
			sys_put_le16(cur.epochs[first + i], &buf[2 * i]);
		}
		key_chunk(k, cur_slot, c);
		if (settings_save_one(k, buf, 2u * count)) {
			LOG_WRN("night chunk %u not saved", c);
			return;
		}
		saved_upto = first + count;
	}
}

static void delete_slot(uint8_t slot)
{
	char k[KEY_LEN];

	key_hdr(k, slot);
	(void)settings_delete(k);
	for (uint8_t c = 0; c < N_CHUNKS; c++) {
		key_chunk(k, slot, c);
		(void)settings_delete(k);
	}
	slot_n[slot] = 0;
}

/* ---- loading ---- */

/* Boot: "next" and the headers' epoch counts. */
static int store_settings_set(const char *name, size_t len, settings_read_cb read_cb, void *cb_arg)
{
	const char *rest;
	unsigned long slot;

	if (strcmp(name, "next") == 0) {
		uint8_t v;

		if (len == 1 && read_cb(cb_arg, &v, 1) == 1 && v < SLEEPLOG_NIGHTS) {
			next_slot = v;
		}
		return 0;
	}
	slot = strtoul(name, (char **)&rest, 10);
	if (rest == name || slot >= SLEEPLOG_NIGHTS || strcmp(rest, "/h") != 0) {
		return 0; /* chunks are read only when the app asks */
	}
	if (len >= HDR_FIXED && len <= HDR_MAX) {
		uint8_t buf[HDR_MAX];

		if (read_cb(cb_arg, buf, len) == (ssize_t)len) {
			slot_n[slot] = sys_get_le16(&buf[4]);
		}
	}
	return 0;
}

SETTINGS_STATIC_HANDLER_DEFINE(nb_sleeplog, "nblog", NULL, store_settings_set, NULL, NULL);

static int load_slot_cb(const char *key, size_t len, settings_read_cb read_cb, void *cb_arg,
			void *param)
{
	struct sleeplog_night *n = param;
	uint8_t buf[MAX(HDR_MAX, CHUNK * 2)];

	if (key == NULL || len > sizeof(buf) || read_cb(cb_arg, buf, len) != (ssize_t)len) {
		return 0;
	}
	if (strcmp(key, "h") == 0 && len >= HDR_FIXED) {
		n->start_utc = sys_get_le32(&buf[0]);
		n->n = MIN(sys_get_le16(&buf[4]), SLEEPLOG_MAX_EPOCHS);
		n->n_events = MIN(buf[6], MIN(SLEEPLOG_MAX_EVENTS, (len - HDR_FIXED) / 6));
		for (uint8_t i = 0; i < n->n_events; i++) {
			n->events[i].utc = sys_get_le32(&buf[HDR_FIXED + 6 * i]);
			n->events[i].code = buf[HDR_FIXED + 6 * i + 4];
			n->events[i].arg = buf[HDR_FIXED + 6 * i + 5];
		}
	} else if (key[0] == 'c') {
		unsigned long c = strtoul(key + 1, NULL, 10);

		for (size_t i = 0; i < len / 2 && c * CHUNK + i < SLEEPLOG_MAX_EPOCHS; i++) {
			n->epochs[c * CHUNK + i] = sys_get_le16(&buf[2 * i]);
		}
	}
	return 0;
}

static void load_slot(uint8_t slot, struct sleeplog_night *n)
{
	char sub[KEY_LEN];

	memset(n, 0, sizeof(*n));
	/* Epochs missing from flash (a reset before their chunk was written) read as no data. */
	for (uint16_t i = 0; i < SLEEPLOG_MAX_EPOCHS; i++) {
		n->epochs[i] = 0xFFFF;
	}
	snprintk(sub, sizeof(sub), "nblog/%u", slot);
	(void)settings_load_subtree_direct(sub, load_slot_cb, n);
}

/* ---- API ---- */

void sleeplog_store_begin(uint32_t start_utc)
{
	k_mutex_lock(&store_lock, K_FOREVER);
	if (open) {
		save_chunks();
		save_header();
	}
	cur_slot = next_slot;
	next_slot = (uint8_t)((next_slot + 1) % SLEEPLOG_NIGHTS);
	delete_slot(cur_slot);
	(void)settings_save_one("nblog/next", &next_slot, 1);
	sleeplog_begin(&cur, start_utc);
	saved_upto = 0;
	open = true;
	save_header();
	k_mutex_unlock(&store_lock);
	LOG_INF("night started in slot %u", cur_slot);
}

void sleeplog_store_epoch(uint16_t activity)
{
	k_mutex_lock(&store_lock, K_FOREVER);
	if (open && sleeplog_add_epoch(&cur, activity)) {
		slot_n[cur_slot] = cur.n;
		if (cur.n % CHUNK == 0) {
			save_chunks();
			save_header();
		}
	}
	k_mutex_unlock(&store_lock);
}

void sleeplog_store_event(uint32_t utc, uint8_t code, uint8_t arg)
{
	k_mutex_lock(&store_lock, K_FOREVER);
	if (open) {
		sleeplog_add_event(&cur, utc, code, arg);
		hdr_dirty = true; /* written by flush_fn: this may be the Bluetooth thread */
	}
	k_mutex_unlock(&store_lock);
	k_work_submit(&flush_work);
}

void sleeplog_store_end(void)
{
	k_mutex_lock(&store_lock, K_FOREVER);
	if (open) {
		save_chunks();
		save_header();
		open = false;
		LOG_INF("night ended: %u epochs", cur.n);
	}
	k_mutex_unlock(&store_lock);
}

bool sleeplog_store_is_open(void)
{
	return open;
}

uint16_t sleeplog_store_epochs(void)
{
	uint32_t sum = 0;

	k_mutex_lock(&store_lock, K_FOREVER);
	for (int i = 0; i < SLEEPLOG_NIGHTS; i++) {
		sum += slot_n[i];
	}
	k_mutex_unlock(&store_lock);
	return sum > UINT16_MAX ? UINT16_MAX : (uint16_t)sum;
}

void sleeplog_store_clear(uint32_t start_utc)
{
	k_mutex_lock(&store_lock, K_FOREVER);
	clear_pending = true; /* done by flush_fn, off the Bluetooth thread */
	clear_start_utc = start_utc;
	k_mutex_unlock(&store_lock);
	k_work_submit(&flush_work);
}

static void do_clear_locked(uint32_t start_utc)
{
	for (uint8_t s = 0; s < SLEEPLOG_NIGHTS; s++) {
		delete_slot(s);
	}
	if (open) {
		sleeplog_begin(&cur, start_utc);
		saved_upto = 0;
		save_header();
	}
	LOG_INF("sleep log cleared");
}

static void flush_fn(struct k_work *w)
{
	ARG_UNUSED(w);
	k_mutex_lock(&store_lock, K_FOREVER);
	if (clear_pending) {
		clear_pending = false;
		do_clear_locked(clear_start_utc);
	}
	if (open && hdr_dirty) {
		save_header();
	}
	k_mutex_unlock(&store_lock);
}

static bool night_wanted(const struct sleeplog_night *n, uint32_t from_utc)
{
	if (n->start_utc == 0 && n->n == 0 && n->n_events == 0) {
		return false;
	}
	if (from_utc == 0 || sleeplog_epoch_utc(n, n->n) > from_utc) {
		return true;
	}
	for (uint8_t i = 0; i < n->n_events; i++) {
		if (n->events[i].utc >= from_utc) {
			return true;
		}
	}
	return false;
}

int sleeplog_store_for_each(uint32_t from_utc, void (*fn)(const struct sleeplog_night *, void *),
			    void *ctx)
{
	int count = 0;

	for (uint8_t i = 0; i < SLEEPLOG_NIGHTS; i++) {
		/* next_slot is the oldest; the open night (cur_slot) comes last. */
		uint8_t slot;
		bool have;

		k_mutex_lock(&store_lock, K_FOREVER);
		slot = (uint8_t)((next_slot + i) % SLEEPLOG_NIGHTS);
		if (open && slot == cur_slot) {
			save_chunks(); /* so a reset after the download loses nothing either */
			save_header();
			memcpy(&tmp, &cur, sizeof(tmp));
			have = true;
		} else {
			have = slot_n[slot] != 0;
		}
		k_mutex_unlock(&store_lock);

		if (!have) {
			/* A night with events but no epochs is not worth a flash read. */
			continue;
		}
		if (!(open && slot == cur_slot)) {
			load_slot(slot, &tmp);
		}
		if (night_wanted(&tmp, from_utc)) {
			fn(&tmp, ctx);
			count++;
		}
	}
	return count;
}
