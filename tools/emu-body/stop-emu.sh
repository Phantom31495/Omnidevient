#!/bin/bash
# Stop the omni_emu body gracefully via adb emu kill; fall back to pkill on the AVD name.
~/android/platform-tools/adb -s emulator-5554 emu kill 2>/dev/null
sleep 3
pkill -f 'emulator -avd omni_emu' 2>/dev/null
echo "stopped"
