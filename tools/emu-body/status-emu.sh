#!/bin/bash
# Report omni_emu body state: process, adb, boot flag, host cost.
pgrep -af 'emulator -avd omni_emu' || echo "process: not running"
~/android/platform-tools/adb devices 2>/dev/null | grep -E 'emulator|List'
~/android/platform-tools/adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' | sed 's/^/sys.boot_completed=/'
ps -o pid,%cpu,%mem,rss,etime -p "$(pgrep -f 'qemu-system.*omni_emu' | head -1)" 2>/dev/null
free -m | sed -n '2p'
