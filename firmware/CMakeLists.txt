# NudgeBand firmware (Zephyr / nRF Connect SDK application)
# SPDX-License-Identifier: MIT
cmake_minimum_required(VERSION 3.20.0)

# The NudgeBand board definition lives in this repo (boards/nudgeband).
list(APPEND BOARD_ROOT ${CMAKE_CURRENT_SOURCE_DIR})
list(APPEND DTS_ROOT ${CMAKE_CURRENT_SOURCE_DIR})

find_package(Zephyr REQUIRED HINTS $ENV{ZEPHYR_BASE})
project(nudgeband)

target_sources(app PRIVATE
	src/main.c
	src/board_io.c
	src/accel.c
	src/haptics.c
	src/led.c
	src/charge_led.c
	src/pmic.c
	src/ble.c
	src/sleeplog_store.c
	src/dfu.c
	# hardware-independent, also built by tests/host
	src/activity.c
	src/smartwake.c
	src/alarm.c
	src/protocol.c
	src/battery.c
	src/motor_check.c
	src/night.c
	src/movestop.c
	src/sleeplog.c
	src/tunelog.c
	src/power.c
	src/dfu_guard.c
)

# src/dfu.c uses MCUmgr's image group headers, which need MCUboot's bootutil headers.
if(CONFIG_MCUBOOT_IMG_MANAGER)
	target_link_libraries(app PRIVATE MCUBOOT_BOOTUTIL)
endif()
