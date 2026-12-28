#ifndef NUDGEBAND_TEST_H
#define NUDGEBAND_TEST_H

#include <stdio.h>

extern int failures;
extern int checks;

#define CHECK(cond)                                                                        \
	do {                                                                               \
		checks++;                                                                  \
		if (!(cond)) {                                                             \
			failures++;                                                        \
			printf("  FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);           \
		}                                                                          \
	} while (0)

void test_protocol(void);
void test_battery(void);
void test_motor_check(void);
void test_night(void);
void test_oneoff(void);
void test_power(void);
void test_dfu(void);

#endif
