# Host unit tests for the hardware-independent firmware code (no Zephyr needed).
#   make -C firmware/tests/host
SRC_DIR := ../../src
CFLAGS  ?= -std=c11 -Wall -Wextra -Werror -O1 -g -fsanitize=address,undefined
CFLAGS  += -I$(SRC_DIR)
SRCS    := test_main.c test_protocol.c test_battery.c test_motor_check.c test_night.c test_oneoff.c test_power.c test_dfu.c $(SRC_DIR)/battery.c $(SRC_DIR)/dfu_guard.c $(SRC_DIR)/motor_check.c $(SRC_DIR)/night.c $(SRC_DIR)/movestop.c $(SRC_DIR)/sleeplog.c $(SRC_DIR)/tunelog.c $(SRC_DIR)/activity.c $(SRC_DIR)/smartwake.c \
           $(SRC_DIR)/alarm.c $(SRC_DIR)/protocol.c $(SRC_DIR)/power.c
BUILD   := build

.PHONY: test clean
test: $(BUILD)/tests
	./$(BUILD)/tests

$(BUILD)/tests: $(SRCS) $(wildcard $(SRC_DIR)/*.h) test.h
	mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(SRCS)

clean:
	rm -rf $(BUILD)
