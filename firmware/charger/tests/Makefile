# Host unit tests for the charger controller (no Pico SDK needed).
#   make -C firmware/charger/tests
SRC_DIR := ../src
CFLAGS  ?= -std=c11 -Wall -Wextra -Werror -O1 -g -fsanitize=address,undefined
CFLAGS  += -I$(SRC_DIR)
SRCS    := test_control.c $(SRC_DIR)/control.c $(SRC_DIR)/sense.c
BUILD   := build

.PHONY: test clean
test: $(BUILD)/tests
	./$(BUILD)/tests

$(BUILD)/tests: $(SRCS) $(wildcard $(SRC_DIR)/*.h)
	mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(SRCS) -lm

clean:
	rm -rf $(BUILD)
