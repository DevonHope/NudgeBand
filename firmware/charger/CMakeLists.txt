cmake_minimum_required(VERSION 3.13)

# Pico SDK 2.x. Point PICO_SDK_PATH at it (the VS Code Pico extension keeps one in ~/.pico-sdk/sdk/<version>).
include(pico_sdk_import.cmake)

project(nudgeband_charger C CXX ASM)
set(CMAKE_C_STANDARD 11)

# The charger board copies the dock's (and the Pico's) flash setup: W25Q16JV QSPI, 2 MB, 12 MHz crystal.
set(PICO_BOARD pico CACHE STRING "")
pico_sdk_init()

add_executable(nudgeband_charger main.c src/control.c src/sense.c)
target_include_directories(nudgeband_charger PRIVATE src)
target_link_libraries(nudgeband_charger pico_stdlib pico_flash hardware_adc hardware_pwm hardware_flash hardware_clocks)
target_compile_options(nudgeband_charger PRIVATE -Wall -Wextra)

pico_enable_stdio_usb(nudgeband_charger 1)
pico_enable_stdio_uart(nudgeband_charger 0)
target_compile_definitions(nudgeband_charger PRIVATE
    PICO_STDIO_USB_CONNECT_WAIT_TIMEOUT_MS=0
    USBD_PRODUCT="NudgeBand charger")

pico_add_extra_outputs(nudgeband_charger)
