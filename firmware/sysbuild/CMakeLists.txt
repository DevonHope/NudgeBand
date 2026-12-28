# Sysbuild entry point (Zephyr's template plus the NudgeBand board root and a signing-key check).
# SPDX-License-Identifier: MIT
cmake_minimum_required(VERSION 3.20.0)

# The board lives in this repo; MCUboot is built for it too.
list(APPEND BOARD_ROOT ${CMAKE_CURRENT_LIST_DIR}/..)

find_package(Sysbuild REQUIRED HINTS $ENV{ZEPHYR_BASE})

project(sysbuild LANGUAGES)

# MCUboot ships example keys whose private half is public. A bootloader built with one would boot
# anybody's firmware, so refuse to build with them. CI passes a throwaway key for test builds and
# the project key (a GitHub secret) for releases.
if(SB_CONFIG_BOOTLOADER_MCUBOOT)
  string(REPLACE "\"" "" nb_key "${SB_CONFIG_BOOT_SIGNATURE_KEY_FILE}")
  get_filename_component(nb_key "${nb_key}" ABSOLUTE)
  if(NOT EXISTS "${nb_key}" OR nb_key MATCHES "/mcuboot/root-[^/]*$")
    message(FATAL_ERROR
      "NudgeBand: pass a signing key: -DSB_CONFIG_BOOT_SIGNATURE_KEY_FILE=\\\"/path/key.pem\\\" "
      "(got '${SB_CONFIG_BOOT_SIGNATURE_KEY_FILE}'). See docs/firmware-updates.md.")
  endif()
endif()
